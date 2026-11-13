BEGIN;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_admin') THEN
        CREATE ROLE translations_admin LOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_reader') THEN
        CREATE ROLE translations_reader LOGIN;
    END IF;

    EXECUTE format('GRANT CONNECT ON DATABASE %I TO translations_admin, translations_reader', current_database());
END;
$$;

GRANT USAGE ON SCHEMA public TO translations_admin, translations_reader;
GRANT CREATE ON SCHEMA public TO translations_admin;

GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON
    public.clients, public.project_leads, public.translators, public.notaries, public.languages,
    public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants
TO translations_admin;

GRANT SELECT ON
    public.clients, public.project_leads, public.translators, public.notaries, public.languages,
    public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants
TO translations_reader;

GRANT SELECT ON public.order_details, public.order_statuses, public.overdue_orders,
    public.translator_workload, public.order_target_languages_view
TO translations_admin, translations_reader;

GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO translations_admin;

REVOKE EXECUTE ON PROCEDURE public.add_translator_to_order(bigint, bigint),
    public.add_target_language(bigint, bigint), public.complete_translation_order(bigint),
    public.assign_translators_to_order(bigint, bigint[])
FROM PUBLIC, translations_reader;

GRANT EXECUTE ON PROCEDURE public.add_translator_to_order(bigint, bigint),
    public.add_target_language(bigint, bigint), public.complete_translation_order(bigint),
    public.assign_translators_to_order(bigint, bigint[])
TO translations_admin;

GRANT USAGE ON SCHEMA audit TO translations_admin;
GRANT SELECT ON audit.ddl_log, audit.dml_log TO translations_admin;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA audit TO translations_admin;
GRANT pg_monitor TO translations_admin;
COMMIT;
