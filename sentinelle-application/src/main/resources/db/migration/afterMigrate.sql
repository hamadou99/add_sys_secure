-- Rappel Flyway exécuté après chaque migration (L8.1, docs/07 §4).
-- Si role_application est défini (production : service « migration »), le compte de l'application
-- reçoit les droits de lecture et d'écriture sur les tables, mais seulement INSERT et SELECT sur
-- journal_audit_outil, et SELECT sur l'historique Flyway. Vide (développement, tests) : rien.
-- Idempotent : rejoué à chaque migration, il couvre aussi les tables ajoutées plus tard.
DO $$
DECLARE
  r text := '${role_application}';
BEGIN
  IF r = '' THEN
    RETURN;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
    RAISE EXCEPTION 'Rôle % absent : le créer avant la migration (deploy/production/postgres)', r;
  END IF;
  EXECUTE format('GRANT USAGE ON SCHEMA public TO %I', r);
  EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO %I', r);
  EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO %I', r);
  EXECUTE format('REVOKE ALL ON journal_audit_outil FROM %I', r);
  EXECUTE format('GRANT SELECT, INSERT ON journal_audit_outil TO %I', r);
  EXECUTE format('REVOKE ALL ON flyway_schema_history FROM %I', r);
  EXECUTE format('GRANT SELECT ON flyway_schema_history TO %I', r);
END
$$;
