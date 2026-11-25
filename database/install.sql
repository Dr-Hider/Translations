\set ON_ERROR_STOP on
SELECT to_regclass('public.translation_orders') IS NULL AS new_schema \gset
\if :new_schema
BEGIN;
\ir tables.sql
COMMIT;
\endif
\ir views.sql
\ir triggers.sql
\ir procedures.sql
\ir order_transactions.sql
\ir audit_ddl.sql
\ir audit_dml.sql
\ir roles.sql
\ir users.sql
\ir replicas.sql
\if :{?demo}
\ir demo.sql
\endif
