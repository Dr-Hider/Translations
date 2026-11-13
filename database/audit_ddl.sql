\set ON_ERROR_STOP on
BEGIN;
DROP EVENT TRIGGER IF EXISTS chamber_ddl_end;
DROP EVENT TRIGGER IF EXISTS chamber_sql_drop;
CREATE SCHEMA IF NOT EXISTS audit;
REVOKE ALL ON SCHEMA audit FROM PUBLIC;
CREATE TABLE IF NOT EXISTS audit.ddl_log (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    happened_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    txid bigint NOT NULL DEFAULT txid_current(),
    username text NOT NULL DEFAULT session_user,
    actor_role text NOT NULL DEFAULT coalesce(nullif(current_setting('role'), 'none'), session_user::text),
    command_tag text NOT NULL,
    object_type text,
    object_identity text,
    event_kind text NOT NULL CHECK (event_kind IN ('ddl_command_end','sql_drop')),
    query_text text NOT NULL DEFAULT current_query()
);
REVOKE ALL ON audit.ddl_log FROM PUBLIC;
CREATE OR REPLACE FUNCTION audit.log_ddl()
RETURNS event_trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
BEGIN
    INSERT INTO audit.ddl_log(command_tag, object_type, object_identity, event_kind)
    SELECT command_tag, object_type, object_identity, 'ddl_command_end'
    FROM pg_event_trigger_ddl_commands()
    WHERE schema_name = 'public' AND NOT in_extension;
END;
$$;
CREATE OR REPLACE FUNCTION audit.log_drop()
RETURNS event_trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
BEGIN
    INSERT INTO audit.ddl_log(command_tag, object_type, object_identity, event_kind)
    SELECT TG_TAG, object_type, object_identity, 'sql_drop'
    FROM pg_event_trigger_dropped_objects()
    WHERE schema_name = 'public' AND NOT is_temporary;
END;
$$;
REVOKE ALL ON FUNCTION audit.log_ddl(), audit.log_drop() FROM PUBLIC;
CREATE EVENT TRIGGER chamber_ddl_end ON ddl_command_end EXECUTE FUNCTION audit.log_ddl();
CREATE EVENT TRIGGER chamber_sql_drop ON sql_drop EXECUTE FUNCTION audit.log_drop();
COMMIT;
