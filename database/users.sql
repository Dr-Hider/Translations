\set ON_ERROR_STOP on
BEGIN;
CREATE SCHEMA IF NOT EXISTS app_security;
REVOKE ALL ON SCHEMA app_security FROM PUBLIC;
GRANT USAGE ON SCHEMA app_security TO translations_admin, translations_employee, translations_reader;

CREATE TABLE IF NOT EXISTS app_security.users (
    username text PRIMARY KEY,
    profile text NOT NULL CHECK (profile IN ('ADMIN', 'EMPLOYEE', 'TRANSLATOR')),
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);
REVOKE ALL ON app_security.users FROM PUBLIC;
GRANT SELECT ON app_security.users TO translations_admin;
INSERT INTO app_security.users(username, profile) VALUES
    ('translations_admin', 'ADMIN'), ('translations_employee', 'EMPLOYEE'), ('translations_reader', 'TRANSLATOR')
ON CONFLICT (username) DO NOTHING;

CREATE OR REPLACE FUNCTION app_security.current_profile()
RETURNS text LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog AS $$
    SELECT profile FROM app_security.users WHERE username = session_user
$$;
REVOKE ALL ON FUNCTION app_security.current_profile() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.current_profile()
TO translations_admin, translations_employee, translations_reader;

CREATE OR REPLACE FUNCTION app_security.check_user_management()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(741125, 1);
    IF NOT pg_has_role(session_user, 'translations_admin', 'USAGE')
       OR app_security.current_profile() IS DISTINCT FROM 'ADMIN' THEN
        RAISE insufficient_privilege;
    END IF;
END;
$$;
REVOKE ALL ON FUNCTION app_security.check_user_management() FROM PUBLIC;

CREATE OR REPLACE FUNCTION app_security.managed_user_profile(p_username text)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
DECLARE
    saved_profile text;
BEGIN
    PERFORM app_security.check_user_management();

    IF p_username IN ('translations_admin', 'translations_employee', 'translations_reader')
       OR p_username = session_user THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Protected user';
    END IF;

    SELECT u.profile INTO saved_profile
    FROM app_security.users u
    JOIN pg_roles r ON r.rolname = u.username
    WHERE u.username = p_username AND r.rolcanlogin
        AND NOT (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls)
    FOR UPDATE OF u;

    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'P0002', MESSAGE = 'Managed user not found';
    END IF;
    RETURN saved_profile;
END;
$$;
REVOKE ALL ON FUNCTION app_security.managed_user_profile(text) FROM PUBLIC;

CREATE OR REPLACE FUNCTION app_security.update_user(
    p_current_username text, p_username text, p_profile text, p_verifier text
)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
DECLARE
    saved_profile text;
    group_role text;
BEGIN
    saved_profile := app_security.managed_user_profile(p_current_username);
    IF p_username IS NULL OR p_username !~ '^[a-z][a-z0-9_]{2,31}$'
       OR left(p_username, 3) = 'pg_' OR left(p_username, 13) = 'translations_' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid username';
    END IF;

    group_role := CASE p_profile
        WHEN 'ADMIN' THEN 'translations_admin'
        WHEN 'EMPLOYEE' THEN 'translations_employee'
        WHEN 'TRANSLATOR' THEN 'translations_reader' END;
    IF group_role IS NULL OR (p_verifier IS NOT NULL
       AND p_verifier !~ '^SCRAM-SHA-256\$[0-9]+:[A-Za-z0-9+/=]+\$[A-Za-z0-9+/=]+:[A-Za-z0-9+/=]+$') THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid credentials';
    END IF;

    IF p_username <> p_current_username THEN
        EXECUTE format('ALTER ROLE %I RENAME TO %I', p_current_username, p_username);
    END IF;
    IF p_profile <> saved_profile THEN
        EXECUTE format('REVOKE translations_admin, translations_employee, translations_reader FROM %I', p_username);
        EXECUTE format('GRANT %I TO %I WITH INHERIT TRUE, SET FALSE', group_role, p_username);
    END IF;
    IF p_verifier IS NOT NULL THEN
        EXECUTE format('ALTER ROLE %I PASSWORD %L', p_username, p_verifier);
    END IF;
    UPDATE app_security.users SET username = p_username, profile = p_profile WHERE username = p_current_username;
END;
$$;
REVOKE ALL ON FUNCTION app_security.update_user(text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.update_user(text, text, text, text) TO translations_admin;

CREATE OR REPLACE FUNCTION app_security.delete_user(p_username text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
BEGIN
    PERFORM app_security.managed_user_profile(p_username);

    EXECUTE format('REVOKE CONNECT ON DATABASE %I FROM %I', current_database(), p_username);
    EXECUTE format('DROP ROLE %I', p_username);
    DELETE FROM app_security.users WHERE username = p_username;
END;
$$;
REVOKE ALL ON FUNCTION app_security.delete_user(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.delete_user(text) TO translations_admin;


CREATE OR REPLACE FUNCTION app_security.register_user(p_username text, p_profile text, p_verifier text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog AS $$
DECLARE
    group_role text;
BEGIN
    PERFORM app_security.check_user_management();
    IF p_username IS NULL OR p_username !~ '^[a-z][a-z0-9_]{2,31}$'
       OR p_username LIKE 'pg\_%' ESCAPE '\' OR p_username LIKE 'translations\_%' ESCAPE '\' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid username';
    END IF;
    group_role := CASE p_profile
        WHEN 'ADMIN' THEN 'translations_admin'
        WHEN 'EMPLOYEE' THEN 'translations_employee'
        WHEN 'TRANSLATOR' THEN 'translations_reader' END;
    IF group_role IS NULL OR p_verifier IS NULL OR p_verifier !~ '^SCRAM-SHA-256\$[0-9]+:[A-Za-z0-9+/=]+\$[A-Za-z0-9+/=]+:[A-Za-z0-9+/=]+$' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid credentials';
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = p_username) THEN
        RAISE EXCEPTION USING ERRCODE = '42710', MESSAGE = 'Username already exists';
    END IF;
    EXECUTE format('CREATE ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD %L',
        p_username, p_verifier);
    EXECUTE format('GRANT %I TO %I WITH INHERIT TRUE, SET FALSE', group_role, p_username);
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), p_username);
    INSERT INTO app_security.users(username, profile) VALUES (p_username, p_profile);
END;
$$;
REVOKE ALL ON FUNCTION app_security.register_user(text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.register_user(text, text, text) TO translations_admin;
COMMIT;
