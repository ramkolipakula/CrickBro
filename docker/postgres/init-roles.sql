-- Local Docker / dev bootstrap only (never used in production or Flyway migrations).
-- Creates least-privilege crickbro_app runtime role if absent.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        CREATE ROLE crickbro_app
            LOGIN
            PASSWORD 'crickbro_app_local_dev'
            NOSUPERUSER
            NOCREATEDB
            NOCREATEROLE
            NOREPLICATION
            NOBYPASSRLS;
    END IF;
END
$$;
