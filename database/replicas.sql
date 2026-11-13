\set ON_ERROR_STOP on
BEGIN;
CREATE SCHEMA IF NOT EXISTS replication_management;
REVOKE ALL ON SCHEMA replication_management FROM PUBLIC;
CREATE TABLE IF NOT EXISTS replication_management.replicas (
    name text PRIMARY KEY,
    host text NOT NULL,
    port integer NOT NULL CHECK (port BETWEEN 1 AND 65535),
    database_name text NOT NULL,
    username text NOT NULL,
    subscription_name text NOT NULL UNIQUE
);
GRANT USAGE ON SCHEMA replication_management TO translations_admin;
GRANT SELECT, INSERT, UPDATE, DELETE ON replication_management.replicas TO translations_admin;

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_publication WHERE pubname = 'chamber_pub') THEN
        CREATE PUBLICATION chamber_pub FOR TABLE public.clients, public.project_leads, public.translators,
            public.notaries, public.languages, public.translation_types, public.file_formats,
            public.translation_orders, public.order_target_languages, public.order_participants;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_replication') THEN
        CREATE ROLE translations_replication LOGIN REPLICATION;
    END IF;
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO translations_replication', current_database());
END;
$$;
GRANT USAGE ON SCHEMA public TO translations_replication;
GRANT EXECUTE ON FUNCTION pg_catalog.pg_control_system() TO translations_replication;
GRANT SELECT ON public.clients, public.project_leads, public.translators, public.notaries,
    public.languages, public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants TO translations_replication;
COMMIT;
