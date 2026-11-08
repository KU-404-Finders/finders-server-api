-- Additive, opt-in migration AFTER Hibernate creates the ordinary item tables.
-- Existing posts are deliberately not queued. An explicit request_item_features call is required.
DO $$ BEGIN
    IF to_regclass('lost_items') IS NULL OR to_regclass('found_items') IS NULL THEN
        RAISE EXCEPTION 'Bootstrap the existing application schema before feature migration';
    END IF;
END $$;
CREATE EXTENSION IF NOT EXISTS vector;
CREATE SEQUENCE item_feature_generation_seq;
CREATE TABLE item_search_documents (
    item_type varchar(10) NOT NULL CHECK (item_type IN ('LOST','FOUND')),
    item_id bigint NOT NULL,
    source_generation bigint NOT NULL DEFAULT nextval('item_feature_generation_seq'),
    active boolean NOT NULL,
    match_text text NOT NULL,
    image_url varchar(500),
    text_source_hash varchar(32) NOT NULL,
    image_source_hash varchar(32),
    raw_entities jsonb,
    normalized_tags jsonb,
    image_embedding vector(768),
    text_status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (text_status IN ('PENDING','PROCESSING','READY','RETRY','FAILED')),
    image_status varchar(16) NOT NULL
        CHECK (image_status IN ('ABSENT','PENDING','PROCESSING','READY','RETRY','FAILED')),
    text_attempts integer NOT NULL DEFAULT 0 CHECK (text_attempts >= 0),
    image_attempts integer NOT NULL DEFAULT 0 CHECK (image_attempts >= 0),
    text_next_attempt_at timestamptz NOT NULL DEFAULT now(),
    image_next_attempt_at timestamptz NOT NULL DEFAULT now(),
    text_error varchar(80), image_error varchar(80),
    text_model varchar(200), text_revision varchar(100),
    text_schema_version varchar(100), text_normalization_version varchar(100), text_input_version varchar(100),
    image_model varchar(200), image_revision varchar(100), image_encoding_version varchar(200),
    text_feature_generation bigint, image_feature_generation bigint,
    text_feature_hash varchar(32), image_feature_hash varchar(32),
    text_extracted_at timestamptz, image_embedded_at timestamptz,
    lease_token uuid, lease_until timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (item_type,item_id),
    CHECK ((text_status='READY') = (normalized_tags IS NOT NULL AND raw_entities IS NOT NULL)),
    CHECK (normalized_tags IS NULL OR (jsonb_typeof(normalized_tags)='array'
        AND jsonb_typeof(raw_entities)='array' AND text_model IS NOT NULL AND text_revision IS NOT NULL
        AND text_schema_version IS NOT NULL AND text_normalization_version IS NOT NULL
        AND text_input_version IS NOT NULL AND text_extracted_at IS NOT NULL
        AND text_feature_generation=source_generation AND text_feature_hash=text_source_hash)),
    CHECK ((image_status='READY') = (image_embedding IS NOT NULL)),
    CHECK (image_embedding IS NULL OR (image_model IS NOT NULL AND image_revision IS NOT NULL
        AND image_encoding_version IS NOT NULL AND image_embedded_at IS NOT NULL
        AND image_feature_generation=source_generation AND image_feature_hash=image_source_hash
        AND abs(vector_norm(image_embedding)-1)<=0.001)),
    CHECK ((image_status='ABSENT') = (image_url IS NULL)),
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);
CREATE INDEX item_feature_pending_text ON item_search_documents(text_next_attempt_at,item_type,item_id)
    WHERE active AND text_status IN ('PENDING','RETRY','PROCESSING');
CREATE INDEX item_feature_pending_image ON item_search_documents(image_next_attempt_at,item_type,item_id)
    WHERE active AND image_status IN ('PENDING','RETRY','PROCESSING');

CREATE FUNCTION sync_item_features(p_type text,p_id bigint,p_title text,p_content text,
    p_image text,p_status text,p_force boolean DEFAULT false) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    v_text text := coalesce(p_title,'') || E'\n' || coalesce(p_content,'');
    v_image text := nullif(btrim(p_image),'');
    v_existing item_search_documents%ROWTYPE;
    v_text_changed boolean;
    v_image_changed boolean;
    v_generation bigint;
BEGIN
    SELECT * INTO v_existing FROM item_search_documents WHERE item_type=p_type AND item_id=p_id FOR UPDATE;
    IF NOT FOUND THEN
        INSERT INTO item_search_documents(item_type,item_id,active,match_text,image_url,
            text_source_hash,image_source_hash,image_status)
        VALUES(p_type,p_id,p_status='SEARCHING',v_text,v_image,md5(v_text),md5(v_image),
            CASE WHEN v_image IS NULL THEN 'ABSENT' ELSE 'PENDING' END);
        RETURN;
    END IF;
    v_text_changed := p_force OR v_existing.match_text IS DISTINCT FROM v_text;
    v_image_changed := p_force OR v_existing.image_url IS DISTINCT FROM v_image;
    IF NOT v_text_changed AND NOT v_image_changed AND v_existing.active=(p_status='SEARCHING') THEN RETURN; END IF;
    v_generation := nextval('item_feature_generation_seq');
    -- An unchanged successful modality remains valid for the new source generation.
    -- Every in-flight lease is invalidated; its old worker cannot complete or retry this source.
    UPDATE item_search_documents SET
        source_generation=v_generation, active=(p_status='SEARCHING'),match_text=v_text,image_url=v_image,
        text_source_hash=md5(v_text),image_source_hash=md5(v_image),lease_token=NULL,lease_until=NULL,updated_at=now(),
        raw_entities=CASE WHEN v_text_changed THEN NULL ELSE raw_entities END,
        normalized_tags=CASE WHEN v_text_changed THEN NULL ELSE normalized_tags END,
        image_embedding=CASE WHEN v_image_changed THEN NULL ELSE image_embedding END,
        text_status=CASE WHEN v_text_changed OR text_status='PROCESSING' THEN 'PENDING' ELSE text_status END,
        image_status=CASE WHEN v_image IS NULL THEN 'ABSENT'
            WHEN v_image_changed OR image_status='PROCESSING' THEN 'PENDING' ELSE image_status END,
        text_attempts=CASE WHEN v_text_changed OR text_status='PROCESSING' THEN 0 ELSE text_attempts END,
        image_attempts=CASE WHEN v_image_changed OR image_status='PROCESSING' THEN 0 ELSE image_attempts END,
        text_next_attempt_at=CASE WHEN v_text_changed OR text_status='PROCESSING' THEN now() ELSE text_next_attempt_at END,
        image_next_attempt_at=CASE WHEN v_image_changed OR image_status='PROCESSING' THEN now() ELSE image_next_attempt_at END,
        text_error=CASE WHEN v_text_changed OR text_status='PROCESSING' THEN NULL ELSE text_error END,
        image_error=CASE WHEN v_image_changed OR image_status='PROCESSING' THEN NULL ELSE image_error END,
        text_model=CASE WHEN v_text_changed THEN NULL ELSE text_model END,
        text_revision=CASE WHEN v_text_changed THEN NULL ELSE text_revision END,
        text_schema_version=CASE WHEN v_text_changed THEN NULL ELSE text_schema_version END,
        text_normalization_version=CASE WHEN v_text_changed THEN NULL ELSE text_normalization_version END,
        text_input_version=CASE WHEN v_text_changed THEN NULL ELSE text_input_version END,
        text_feature_generation=CASE WHEN v_text_changed THEN NULL
            WHEN text_status='READY' THEN v_generation ELSE text_feature_generation END,
        text_feature_hash=CASE WHEN v_text_changed THEN NULL ELSE text_feature_hash END,
        text_extracted_at=CASE WHEN v_text_changed THEN NULL ELSE text_extracted_at END,
        image_model=CASE WHEN v_image_changed THEN NULL ELSE image_model END,
        image_revision=CASE WHEN v_image_changed THEN NULL ELSE image_revision END,
        image_encoding_version=CASE WHEN v_image_changed THEN NULL ELSE image_encoding_version END,
        image_feature_generation=CASE WHEN v_image_changed THEN NULL
            WHEN image_status='READY' THEN v_generation ELSE image_feature_generation END,
        image_feature_hash=CASE WHEN v_image_changed THEN NULL ELSE image_feature_hash END,
        image_embedded_at=CASE WHEN v_image_changed THEN NULL ELSE image_embedded_at END
    WHERE item_type=p_type AND item_id=p_id;
END $$;
CREATE FUNCTION item_feature_source_trigger() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_type text := CASE TG_TABLE_NAME WHEN 'lost_items' THEN 'LOST' ELSE 'FOUND' END;
BEGIN
    IF TG_OP='DELETE' THEN
        DELETE FROM item_search_documents WHERE item_type=v_type AND item_id=OLD.id;
        RETURN OLD;
    END IF;
    PERFORM sync_item_features(v_type,NEW.id,NEW.title,NEW.content,NEW.image_url,NEW.item_status);
    RETURN NEW;
END $$;
CREATE TRIGGER lost_item_feature_changes AFTER INSERT OR DELETE OR UPDATE OF title,content,image_url,item_status
    ON lost_items FOR EACH ROW EXECUTE FUNCTION item_feature_source_trigger();
CREATE TRIGGER found_item_feature_changes AFTER INSERT OR DELETE OR UPDATE OF title,content,image_url,item_status
    ON found_items FOR EACH ROW EXECUTE FUNCTION item_feature_source_trigger();

-- Explicit selected-ID operation only. Lock source first to prevent deletion/requeue resurrection.
CREATE FUNCTION request_item_features(p_type text,p_id bigint) RETURNS boolean LANGUAGE plpgsql AS $$
DECLARE v_source record;
BEGIN
    IF p_type='LOST' THEN SELECT * INTO v_source FROM lost_items WHERE id=p_id FOR UPDATE;
    ELSIF p_type='FOUND' THEN SELECT * INTO v_source FROM found_items WHERE id=p_id FOR UPDATE;
    ELSE RAISE EXCEPTION 'Unknown item type: %',p_type;
    END IF;
    IF NOT FOUND THEN RETURN false; END IF;
    PERFORM sync_item_features(p_type,v_source.id,v_source.title,v_source.content,v_source.image_url,v_source.item_status,true);
    RETURN true;
END $$;
