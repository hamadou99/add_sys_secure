-- L3.1 : schéma initial, copie de docs/04 §6 (qui fait foi), plus le trigger append-only du journal
-- d'audit de l'outil (docs/07 §4).
CREATE TABLE etablissement (
  id            UUID PRIMARY KEY,
  code          VARCHAR(40) UNIQUE NOT NULL,          -- utilisé dans les IRI et les URL
  nom           VARCHAR(200) NOT NULL,
  fuseau        VARCHAR(40) NOT NULL DEFAULT 'Africa/Dakar',
  cle_pseudo_chiffree BYTEA NOT NULL,                  -- chiffrée par la clé maître (docs/07)
  conservation_mois INT NOT NULL DEFAULT 24,
  cree_le       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE lot_ingestion (
  id            UUID PRIMARY KEY,
  etablissement_id UUID NOT NULL REFERENCES etablissement(id),
  type_fichier  VARCHAR(40) NOT NULL,                 -- SERVICES, CATEGORIES, ROLES, ROLES_INCOMPATIBLES, POLITIQUES, SYSTEMES,
                                                       -- PERSONNES, COMPTES, PATIENTS, RELATIONS_SOIN, ACCES, SESSIONS, FHIR_AUDITEVENT
  nom_fichier   VARCHAR(255) NOT NULL,
  empreinte_sha256 CHAR(64) NOT NULL,
  statut        VARCHAR(30) NOT NULL,                 -- RECU, EN_COURS, IMPORTE, IMPORTE_AVEC_REJETS, REFUSE, ECHEC
  nb_lignes     INT, nb_rejets INT, nb_triplets INT,
  rapport_qualite JSONB,                              -- résultats SHACL
  rejets        JSONB,                                -- [{ligne, motif}] (max 1000, puis compteur)
  depose_par    VARCHAR(120) NOT NULL,
  recu_le       TIMESTAMPTZ NOT NULL DEFAULT now(),
  termine_le    TIMESTAMPTZ,
  UNIQUE (etablissement_id, empreinte_sha256, type_fichier)
);

CREATE TABLE regle_detection (                          -- catalogue, alimenté au démarrage depuis ontology/detections
  code          VARCHAR(3) PRIMARY KEY,                -- A01…B07
  volet         CHAR(1) NOT NULL,                      -- A ou B
  libelle       VARCHAR(200) NOT NULL,
  gravite_defaut VARCHAR(10) NOT NULL,                 -- CRITIQUE, ELEVEE, MOYENNE, FAIBLE
  version_requete CHAR(64) NOT NULL                    -- SHA-256 du fichier .rq
);

CREATE TABLE parametre_detection (
  etablissement_id UUID NOT NULL REFERENCES etablissement(id),
  code          VARCHAR(3) NOT NULL REFERENCES regle_detection(code),
  actif         BOOLEAN NOT NULL DEFAULT true,
  gravite       VARCHAR(10),                           -- surcharge facultative
  parametres    JSONB NOT NULL DEFAULT '{}',          -- ex. {"seuil": 50} ; {"joursInactivite": 90}
  PRIMARY KEY (etablissement_id, code)
);

CREATE TABLE execution_detection (
  id            UUID PRIMARY KEY,
  etablissement_id UUID NOT NULL REFERENCES etablissement(id),
  declenchee_par VARCHAR(120) NOT NULL,               -- utilisateur ou 'planificateur'
  statut        VARCHAR(20) NOT NULL,                 -- EN_COURS, TERMINEE, ECHEC
  debut         TIMESTAMPTZ NOT NULL, fin TIMESTAMPTZ,
  rapport       JSONB                                 -- durées par étape, triplets, alertes par code
);

CREATE TABLE alerte (
  id            UUID PRIMARY KEY,
  etablissement_id UUID NOT NULL REFERENCES etablissement(id),
  code          VARCHAR(3) NOT NULL REFERENCES regle_detection(code),
  sujet_iri     VARCHAR(500) NOT NULL,
  sujet_type    VARCHAR(20) NOT NULL,                 -- ACCES, COMPTE, PERSONNE, SESSION
  sujet_id_source VARCHAR(120),
  personne_iri  VARCHAR(500), personne_nom VARCHAR(200), personne_service VARCHAR(200),
  horodatage_evenement TIMESTAMPTZ,
  details       TEXT NOT NULL,                        -- explication en français
  preuve        JSONB NOT NULL,                       -- variables, libellés, code + version de requête
  gravite       VARCHAR(10) NOT NULL,
  statut        VARCHAR(30) NOT NULL DEFAULT 'NOUVELLE',
  qualification VARCHAR(30),
  assignee_a    VARCHAR(120),
  premiere_detection_le TIMESTAMPTZ NOT NULL, derniere_detection_le TIMESTAMPTZ NOT NULL,
  execution_id  UUID REFERENCES execution_detection(id),
  version       BIGINT NOT NULL DEFAULT 0,            -- verrou optimiste
  UNIQUE (etablissement_id, code, sujet_iri)
);
CREATE INDEX ix_alerte_filtre ON alerte (etablissement_id, statut, gravite, code, horodatage_evenement DESC);
CREATE INDEX ix_alerte_personne ON alerte (etablissement_id, personne_iri);

CREATE TABLE evenement_alerte (
  id            BIGSERIAL PRIMARY KEY,
  alerte_id     UUID NOT NULL REFERENCES alerte(id),
  type          VARCHAR(30) NOT NULL,                 -- CREATION, REDETECTION, PRISE_EN_CHARGE, ASSIGNATION, DEMANDE_JUSTIFICATION,
                                                       -- JUSTIFICATION, RELANCE, CLOTURE, REOUVERTURE, COMMENTAIRE
  acteur        VARCHAR(120) NOT NULL,
  horodatage    TIMESTAMPTZ NOT NULL DEFAULT now(),
  contenu       TEXT,
  statut_avant  VARCHAR(30), statut_apres VARCHAR(30)
);

CREATE TABLE journal_audit_outil (                      -- append-only : pas d'UPDATE ni de DELETE (trigger)
  id            BIGSERIAL PRIMARY KEY,
  horodatage    TIMESTAMPTZ NOT NULL DEFAULT now(),
  utilisateur   VARCHAR(120) NOT NULL,
  etablissement_code VARCHAR(40),
  action        VARCHAR(60) NOT NULL,                 -- LECTURE_ALERTE, TRANSITION_ALERTE, EXPORT, IMPORT_LOT, PARAMETRE_MODIFIE, CONSULTATION…
  ressource     VARCHAR(300),
  adresse_ip    VARCHAR(64),
  resultat      VARCHAR(20) NOT NULL,                 -- SUCCES, REFUS, ERREUR
  hachage_precedent CHAR(64) NOT NULL,
  hachage       CHAR(64) NOT NULL                     -- SHA-256(hachage_precedent || champs canoniques)
);

-- Le journal d'audit de l'outil est en ajout seul : toute modification ou suppression est refusée.
CREATE FUNCTION journal_audit_outil_ajout_seul() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'journal_audit_outil est en ajout seul : % interdit', TG_OP
    USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER journal_audit_outil_ajout_seul
  BEFORE UPDATE OR DELETE ON journal_audit_outil
  FOR EACH ROW EXECUTE FUNCTION journal_audit_outil_ajout_seul();

CREATE TRIGGER journal_audit_outil_pas_de_troncature
  BEFORE TRUNCATE ON journal_audit_outil
  FOR EACH STATEMENT EXECUTE FUNCTION journal_audit_outil_ajout_seul();
