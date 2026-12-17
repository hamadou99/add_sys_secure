#!/bin/sh
# Première initialisation de PostgreSQL (L8.1, docs/07 §4). Exécuté une seule fois, volume vide.
#   sentinelle_proprietaire : propriétaire de la base sentinelle ; migrations (service migration)
#   sentinelle_application  : compte de l'application ; droits accordés par afterMigrate.sql,
#                             INSERT et SELECT seulement sur journal_audit_outil
#   keycloak                : propriétaire de la base keycloak
# Aucun de ces comptes n'est superutilisateur ; « postgres » sert à l'initialisation et aux
# sauvegardes.
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v mdp_proprietaire="$SENTINELLE_PROPRIETAIRE_MOT_DE_PASSE" \
  -v mdp_application="$SENTINELLE_APPLICATION_MOT_DE_PASSE" \
  -v mdp_keycloak="$KEYCLOAK_DB_MOT_DE_PASSE" <<'SQL'
CREATE ROLE sentinelle_proprietaire LOGIN PASSWORD :'mdp_proprietaire';
CREATE ROLE sentinelle_application LOGIN PASSWORD :'mdp_application';
CREATE ROLE keycloak LOGIN PASSWORD :'mdp_keycloak';
CREATE DATABASE sentinelle OWNER sentinelle_proprietaire;
CREATE DATABASE keycloak OWNER keycloak;
REVOKE ALL ON DATABASE sentinelle FROM PUBLIC;
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;
GRANT CONNECT ON DATABASE sentinelle TO sentinelle_application;
\connect sentinelle
ALTER SCHEMA public OWNER TO sentinelle_proprietaire;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
\connect keycloak
ALTER SCHEMA public OWNER TO keycloak;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
SQL
