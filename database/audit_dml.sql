\set ON_ERROR_STOP on
BEGIN;
CREATE SCHEMA IF NOT EXISTS audit;
REVOKE ALL ON SCHEMA audit FROM PUBLIC;
CREATE TABLE IF NOT EXISTS audit.dml_log (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    happened_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    txid bigint NOT NULL DEFAULT txid_current(),
    username text NOT NULL DEFAULT session_user,
    actor_role text NOT NULL DEFAULT coalesce(nullif(current_setting('role'), 'none'), session_user::text),
    application_name text DEFAULT current_setting('application_name'),
    client_address inet DEFAULT inet_client_addr(),
    schema_name text NOT NULL,
    table_name text NOT NULL,
    operation text NOT NULL CHECK (operation IN ('INSERT','UPDATE','DELETE','TRUNCATE')),
    old_row jsonb,
    new_row jsonb
);
CREATE INDEX IF NOT EXISTS dml_log_table_time_idx ON audit.dml_log(schema_name, table_name, happened_at);
REVOKE ALL ON audit.dml_log FROM PUBLIC;
CREATE OR REPLACE FUNCTION audit.log_dml()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
BEGIN
    INSERT INTO audit.dml_log(schema_name, table_name, operation, old_row, new_row)
    VALUES (TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP,
            CASE WHEN TG_OP IN ('UPDATE','DELETE') THEN to_jsonb(OLD) END,
            CASE WHEN TG_OP IN ('INSERT','UPDATE') THEN to_jsonb(NEW) END);
    RETURN NULL; -- AFTER trigger; statement-level TRUNCATE has no OLD/NEW.
END;
$$;
REVOKE ALL ON FUNCTION audit.log_dml() FROM PUBLIC;
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['clients','project_leads','translators','notaries',
        'languages','translation_types','file_formats','translation_orders',
        'order_target_languages','order_participants']
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_audit_dml ON public.%I', t);
        EXECUTE format('CREATE TRIGGER trg_audit_dml AFTER INSERT OR UPDATE OR DELETE ON public.%I FOR EACH ROW EXECUTE FUNCTION audit.log_dml()', t);
        EXECUTE format('DROP TRIGGER IF EXISTS trg_audit_truncate ON public.%I', t);
        EXECUTE format('CREATE TRIGGER trg_audit_truncate AFTER TRUNCATE ON public.%I FOR EACH STATEMENT EXECUTE FUNCTION audit.log_dml()', t);
    END LOOP;
END;
$$;
COMMIT;
