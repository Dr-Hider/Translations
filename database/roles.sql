BEGIN;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_admin') THEN
        CREATE ROLE translations_admin LOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_reader') THEN
        CREATE ROLE translations_reader LOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'translations_employee') THEN
        CREATE ROLE translations_employee LOGIN;
    END IF;

    EXECUTE format('GRANT CONNECT ON DATABASE %I TO translations_admin, translations_employee, translations_reader',
        current_database());
END;
$$;

GRANT USAGE ON SCHEMA public TO translations_admin, translations_employee, translations_reader;
GRANT CREATE ON SCHEMA public TO translations_admin;

REVOKE ALL PRIVILEGES ON
    public.clients, public.project_leads, public.translators, public.notaries, public.languages,
    public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants
FROM translations_employee, translations_reader;

GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON
    public.clients, public.project_leads, public.translators, public.notaries, public.languages,
    public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants
TO translations_admin;

GRANT SELECT ON
    public.clients, public.project_leads, public.translators, public.notaries, public.languages,
    public.translation_types, public.file_formats, public.translation_orders,
    public.order_target_languages, public.order_participants
TO translations_employee, translations_reader;

GRANT INSERT (is_legal_entity, company_name, last_name, first_name, middle_name, email, address, is_vip, bank_name)
ON public.clients TO translations_employee;
GRANT INSERT (language_name) ON public.languages TO translations_employee;
GRANT INSERT (type_name) ON public.translation_types TO translations_employee;
GRANT INSERT (format_name) ON public.file_formats TO translations_employee;

GRANT INSERT (client_id, lead_id, notary_id, translation_type_id, original_language_id,
    input_format_id, output_format_id, words_count, request_date, planned_end_date,
    real_end_date, is_difficult, price, notes),
UPDATE (client_id, lead_id, notary_id, translation_type_id, original_language_id,
    input_format_id, output_format_id, words_count, request_date, planned_end_date,
    real_end_date, is_difficult, price, notes) ON public.translation_orders TO translations_employee;
GRANT INSERT (order_id, language_id), UPDATE (order_id, language_id)
ON public.order_target_languages TO translations_employee;
GRANT INSERT (order_id, translator_id), UPDATE (order_id, translator_id)
ON public.order_participants TO translations_employee;
GRANT DELETE ON public.order_target_languages, public.order_participants TO translations_employee;

GRANT SELECT ON public.order_details, public.order_statuses, public.overdue_orders,
    public.translator_workload, public.order_target_languages_view
TO translations_admin, translations_employee, translations_reader;

GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO translations_admin;
GRANT USAGE ON SEQUENCE public.clients_client_id_seq, public.languages_language_id_seq,
    public.translation_types_translation_type_id_seq, public.file_formats_format_id_seq,
    public.translation_orders_order_id_seq, public.order_target_languages_order_target_lang_id_seq,
    public.order_participants_participant_id_seq TO translations_employee;

REVOKE EXECUTE ON PROCEDURE public.add_translator_to_order(bigint, bigint),
    public.add_target_language(bigint, bigint), public.complete_translation_order(bigint),
    public.assign_translators_to_order(bigint, bigint[])
FROM PUBLIC, translations_reader;

GRANT EXECUTE ON PROCEDURE public.add_translator_to_order(bigint, bigint),
    public.add_target_language(bigint, bigint), public.complete_translation_order(bigint),
    public.assign_translators_to_order(bigint, bigint[])
TO translations_admin, translations_employee;

GRANT USAGE ON SCHEMA audit TO translations_admin;
GRANT SELECT ON audit.ddl_log, audit.dml_log TO translations_admin;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA audit TO translations_admin;
GRANT pg_monitor TO translations_admin;
COMMIT;
