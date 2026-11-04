-- Existing PostgreSQL installations may retain Hibernate's ANDROID-only enum CHECK.
-- Run against the intended DB before enabling IOS registration. Safe to repeat.
BEGIN;
DO $$
DECLARE
    platform_column smallint;
    constraint_name text;
BEGIN
    IF to_regclass('public.push_devices') IS NULL THEN
        RAISE NOTICE 'push_devices absent; new application will create the table';
        RETURN;
    END IF;

    LOCK TABLE public.push_devices IN SHARE ROW EXCLUSIVE MODE;
    SELECT attnum INTO STRICT platform_column FROM pg_attribute
    WHERE attrelid = 'public.push_devices'::regclass AND attname = 'platform' AND NOT attisdropped;

    -- Only platform-only CHECKs; foreign keys, uniqueness and other checks remain intact.
    FOR constraint_name IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'public.push_devices'::regclass AND contype = 'c'
          AND conkey = ARRAY[platform_column]::smallint[]
    LOOP
        EXECUTE format('ALTER TABLE public.push_devices DROP CONSTRAINT %I', constraint_name);
    END LOOP;

    ALTER TABLE public.push_devices
        ADD CONSTRAINT ck_push_devices_platform CHECK (platform IN ('ANDROID', 'IOS'));
END $$;
COMMIT;
