-- Completion and its cache-refresh marker commit in the same UPDATE.
-- No inference/backfill is queued by this migration.
ALTER TABLE item_search_documents
    ADD COLUMN feature_refresh_token uuid,
    ADD COLUMN feature_refresh_attempts integer NOT NULL DEFAULT 0 CHECK (feature_refresh_attempts >= 0),
    ADD COLUMN feature_refresh_next_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN feature_refresh_error varchar(80);
CREATE INDEX item_feature_refresh_pending ON item_search_documents(feature_refresh_next_at,item_type,item_id)
    WHERE active AND feature_refresh_token IS NOT NULL;
