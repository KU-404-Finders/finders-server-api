-- Pre-existing feature jobs and explicit operator reindexing refresh search only.
ALTER TABLE item_search_documents ADD COLUMN notify_matches boolean NOT NULL DEFAULT false;

CREATE OR REPLACE FUNCTION item_feature_source_trigger() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    v_type text := CASE TG_TABLE_NAME WHEN 'lost_items' THEN 'LOST' ELSE 'FOUND' END;
    v_previous_generation bigint;
BEGIN
    IF TG_OP='DELETE' THEN
        DELETE FROM item_search_documents WHERE item_type=v_type AND item_id=OLD.id;
        RETURN OLD;
    END IF;

    SELECT source_generation INTO v_previous_generation
    FROM item_search_documents WHERE item_type=v_type AND item_id=NEW.id;
    PERFORM sync_item_features(v_type,NEW.id,NEW.title,NEW.content,NEW.image_url,NEW.item_status);

    IF TG_OP='INSERT' OR ROW(OLD.title,OLD.content,OLD.image_url)
                            IS DISTINCT FROM ROW(NEW.title,NEW.content,NEW.image_url) THEN
        UPDATE item_search_documents SET notify_matches=active
        WHERE item_type=v_type AND item_id=NEW.id
          AND source_generation IS DISTINCT FROM v_previous_generation;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION request_item_features(p_type text,p_id bigint) RETURNS boolean LANGUAGE plpgsql AS $$
DECLARE v_source record;
BEGIN
    IF p_type='LOST' THEN SELECT * INTO v_source FROM lost_items WHERE id=p_id FOR UPDATE;
    ELSIF p_type='FOUND' THEN SELECT * INTO v_source FROM found_items WHERE id=p_id FOR UPDATE;
    ELSE RAISE EXCEPTION 'Unknown item type: %',p_type;
    END IF;
    IF NOT FOUND THEN RETURN false; END IF;
    PERFORM sync_item_features(p_type,v_source.id,v_source.title,v_source.content,v_source.image_url,v_source.item_status,true);
    UPDATE item_search_documents SET notify_matches=false WHERE item_type=p_type AND item_id=p_id;
    RETURN true;
END $$;
