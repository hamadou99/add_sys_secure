# 04 — Modèle de données

## 1. Principes

- Toute source est convertie dans le **format pivot** (CSV), puis en RDF. Un seul mapping pivot → RDF à maintenir ; un adaptateur par source vers le pivot (ADR-002).
- Le mapping de référence est **exécutable** : `tools/pivot_vers_rdf.py`. Ce document le décrit ; en cas d'écart, le script fait foi.
- Aucun nom de patient, aucun contenu clinique. Les patients sont désignés par un pseudonyme `HX-…` (ADR-004).

## 2. Format pivot CSV

Encodage UTF-8 sans BOM, séparateur `;`, première ligne = en-têtes exacts ci-dessous, champ vide = valeur absente. Horodatages ISO 8601 **en UTC avec suffixe `Z`** (`2026-11-20T03:30:00Z`) ; toute autre forme est rejetée. Booléens `true` / `false`. Listes séparées par `|`.

Exemple complet et cohérent : `data/samples/pivot/`.

### 2.1 Référentiels (`referentiel/`)

| Fichier | Colonnes (obligatoires en gras) | Remarques |
|---|---|---|
| `services.csv` | **service_id**, **libelle**, rattache_a | La ligne sans `rattache_a` est l'établissement (`hao:Hopital`). `rattache_a` permet les unités rattachées (unité de crise → psychiatrie). |
| `categories.csv` | **categorie_id**, **libelle**, **niveau_sensibilite** (1–3), service_id | `service_id` = service compétent pour une catégorie sensible (A03). Les identifiants `donnees_administratives`, `donnees_cliniques`, `donnees_psychiatriques`, `donnees_genetiques`, `donnees_vih` sont ceux de l'ontologie. |
| `roles.csv` | **role_id**, **libelle**, **type** (`CLINIQUE`/`TECHNIQUE`) | `role_medecin`, `role_infirmier`, `role_admin_systeme`, `role_auditeur` sont ceux de l'ontologie. |
| `roles_incompatibles.csv` | **role_a**, **role_b** | Matrice SoD, symétrique. |
| `politiques.csv` | **politique_id**, **type** (`PERMISSION`/`INTERDICTION`), **role_id**, **categorie_id**, **action**, **libelle** | Pour l'explorateur de politiques (C02). |
| `systemes.csv` | **systeme_id**, **libelle** | Systèmes cibles des comptes à privilèges. |

### 2.2 Identités, comptes, patients

| Fichier | Colonnes | Remarques |
|---|---|---|
| `personnes.csv` | **personne_id**, **nom**, **service_id**, **roles**, date_arrivee, date_depart, patient_pseudo | `nom` = membre du personnel (pas un patient). `patient_pseudo` relie un agent à son propre dossier (A04) : l'établissement le calcule avec la même clé que les patients. |
| `comptes.csv` | **compte_id**, **login**, **systeme_id**, proprietaire_id, **privilegie**, **actif**, derniere_connexion | Compte sans propriétaire = compte de service ou partagé (B02 s'il est privilégié). |
| `patients.csv` | **patient_pseudo**, **dossier_id** | Uniquement le lien pseudonyme ↔ dossier. |

### 2.3 Événements

| Fichier | Colonnes | Remarques |
|---|---|---|
| `relations_soin.csv` | **relation_id**, **patient_pseudo**, professionnel_id, service_id, **debut**, fin | Exactement un de `professionnel_id` / `service_id`. Relation collective : tout membre du service ou d'une unité rattachée est en relation de soin pendant la période. |
| `acces.csv` | **acces_id**, **horodatage**, **personne_id**, compte_id, **patient_pseudo**, **categorie_id**, **action** (`read`/`modify`/`export`/`admin`), **contexte** (`NORMAL`/`URGENCE`), **decision** (`ACCORDE`/`REFUSE`), justification, poste | Une ligne = un accès à une catégorie de données d'un dossier. |
| `sessions_privilegiees.csv` | **session_id**, **compte_id**, **debut**, fin, **duree_max_min**, approbateur_id | Exports de l'outil PAM ou du registre des interventions. |

### 2.4 Règles de validation ligne à ligne (EF-ING-03)

Colonne obligatoire vide ; horodatage non UTC ; valeur hors liste ; référence inconnue (personne, compte, service, catégorie, patient) dans le lot **et** dans le graphe existant ; `fin < debut` ; relation avec professionnel ET service (ou aucun) ; colonne inconnue (rejet du fichier entier, pas de la ligne) ; colonne évoquant un nom de patient (`nom_patient`, `patient_nom`, `prenom_patient`…) : rejet du fichier entier.

## 3. Identifiants (IRI)

Base par établissement : `https://sentinelle.example/id/{etab}/` (la base réelle se configure : `sentinelle.iri-base`).

| Entité | IRI |
|---|---|
| service, catégorie hors ontologie, rôle hors ontologie, système, politique | `{base}service/{id}`, `{base}categorie/{id}`, `{base}role/{id}`, `{base}systeme/{id}`, `{base}politique/{id}` |
| personne, compte | `{base}personne/{id}`, `{base}compte/{id}` |
| patient | `{base}patient/{pseudo}` ; **sauf** si une personne déclare ce pseudo : l'IRI de la personne est alors utilisée comme patient |
| dossier, élément | `{base}dossier/{id}`, `{base}element/{dossier_id}-{categorie_id}` |
| accès, relation, session | `{base}acces/{id}`, `{base}relation/{id}`, `{base}session/{id}` |

Les IRI sont déterministes : réimporter une ligne réécrit les mêmes triplets (EF-ING-04). Les identifiants sont encodés pour IRI (RFC 3987) : normalisation NFC, lettres et chiffres ASCII, `- . _ ~` et caractères non ASCII autorisés (accents) gardés tels quels, tout le reste encodé en `%XX` UTF-8 majuscule (`Unité de crise` → `Unité%20de%20crise`). Même règle dans `encoder()` (`tools/pivot_vers_rdf.py`) et `IriPivot` (Java) ; les tests couvrent les caractères accentués et les espaces.

## 4. Mapping pivot → RDF (résumé)

| Pivot | RDF |
|---|---|
| service | `hao:ServiceHospitalier` (ou `hao:Hopital`), `rdfs:label@fr`, `hao:estRattacheA` |
| catégorie | `hao:CategorieDonnees`, `hao:niveauSensibilite` (xsd:integer), `hao:relevantDuService` |
| rôle | `hao:RoleClinique` / `hao:RoleTechnique` ; `hao:incompatibleAvec` |
| politique | `hao:Permission` / `hao:Interdiction`, `hao:assigneA`, `hao:porteSur`, `hao:autoriseAction` |
| personne | `hao:Personne`, `foaf:name`, `hao:membreDe`, `hao:occupeRole`, `hao:dateArrivee`, `hao:dateDepart`, `hao:identifiantSource` ; si `patient_pseudo` est renseigné : `a hao:Patient` et `hao:identifiantPatient` (lien A04 disponible dès `personnes.csv`) |
| patient / dossier | `hao:Patient`, `hao:identifiantPatient` (= pseudo) ; `hao:DossierPatient`, `hao:dossierDe` |
| relation de soin | `hao:RelationDeSoin`, `hao:concernePatient`, `hao:concerneProfessionnel` **ou** `hao:concerneService`, `prov:startedAtTime`, `prov:endedAtTime`, `hao:estActif` (= pas de fin, pour la règle R1 du cours) |
| compte | `hao:Compte` / `hao:ComptePrivilegie`, `rdfs:label` (login), `hao:estActif`, `hao:proprietaire`, `hao:donneAccesA`, `hao:derniereConnexion` |
| session | `hao:SessionPrivilegiee`, `hao:viaCompte`, `prov:startedAtTime`, `prov:endedAtTime`, `hao:dureeMaxMinutes`, `hao:dureeEffectiveMinutes` (calculée), `hao:approuvePar` |
| accès | `hao:DemandeAcces`, `prov:startedAtTime`, `hao:demandeur`, `hao:compteUtilise`, `hao:cible` → élément `(dossier, catégorie)` typé `hao:ElementDeDonnees` avec `hao:aPourCategorie`, relié par `hao:contientElement` ; `hao:actionDemandee` (`odrl:read`, `odrl:modify`, `hao:exporter`, `hao:administrer`) ; `hao:dansContexte` (`hao:soinNormal`, `hao:urgence`) ; `hao:aPourDecision` (`hao:accorde`, `hao:refuse`) ; `hao:justification` ; `hao:posteTravail` |

Les horodatages sont écrits en `xsd:dateTime` avec le texte exact du pivot (`…Z`). Les fichiers d'un référentiel remplacent l'état de leurs sujets ; `roles_incompatibles.csv`, `patients.csv` et les événements sont ajoutés (`TypeFichier.mode()`), car leurs triplets portent sur des sujets décrits par d'autres fichiers (rôle, personne-patient, dossier).

## 5. Adaptateur FHIR `AuditEvent` (R4) → `acces.csv`

Exemple : `data/samples/fhir/auditevent-A-0006.json` (correspond à la ligne `A-0006` du pivot).

| Colonne pivot | Source FHIR | Règle |
|---|---|---|
| acces_id | `AuditEvent.id` | |
| horodatage | `recorded` | Converti en UTC `Z`. |
| personne_id | `agent[requestor=true].who.identifier.value` | Sinon dernier segment de `who.reference`. |
| compte_id | `agent[requestor=true].altId` | Facultatif. |
| patient_pseudo | `entity[type.code="1"].what.identifier.value` (Person) ou `entity.what.reference` `Patient/…` | Pseudonymisé si non `HX-…` (EF-ING-07). |
| categorie_id | `entity[...].securityLabel[system=…/sentinelle/categorie].code` | Défaut `donnees_cliniques` si absent, avec avertissement dans le rapport du lot. |
| action | `action` : `R`→`read`, `U`/`C`→`modify`, `E`→`export` ; `subtype` `export` prioritaire | |
| contexte | `purposeOfEvent` : `ETREAT` ou `BTG` (v3-ActReason) → `URGENCE`, sinon `NORMAL` | |
| decision | `outcome` : `0` → `ACCORDE`, autre → `REFUSE` | |
| justification | `agent[requestor=true].purposeOfUse.text` ou `entity.detail[type="justification"].valueString` | |
| poste | `agent[requestor=true].network.address` | |

## 5 bis. Adaptateur Keycloak → `personnes.csv` et `comptes.csv` (EF-ING-09, L7.3)

Source : le Keycloak de l'établissement (son annuaire d'identités, pas celui de Sentinelle), soit par un export (`kc.sh export --realm R --users realm_file`, ou `different_files` : passer tous les fichiers), soit en direct par l'API d'administration avec un client confidentiel à compte de service (rôle `view-users` de `realm-management`, lecture seule ; secret dans `KEYCLOAK_CLIENT_SECRET`). Les deux sources donnent les mêmes fichiers (`ExportKeycloakTest`). Classe `sn.sentinelle.ingestion.keycloak.AdaptateurKeycloak` ; règles détaillées dans sa Javadoc.

| Colonne pivot | Source Keycloak |
|---|---|
| personne_id | attribut `personne_id`, sinon nom de connexion |
| nom | prénom et nom, sinon nom de connexion |
| service_id | attribut `service_id` de l'utilisateur, sinon celui du premier groupe (ordre des chemins) qui en porte un, sinon le nom de ce groupe ; sans service : utilisateur écarté (avertissement) |
| roles | rôles de realm effectifs (directs, des groupes et groupes parents, des rôles composites) qui commencent par `--prefixe-role` (`role_`) |
| date_arrivee, date_depart, patient_pseudo | attributs du même nom (dates en UTC `Z`, pseudonyme `HX-…`, sinon ignorés avec avertissement) |
| compte_id, login, systeme_id | `{systeme}-{login}`, nom de connexion, `--systeme` (doit exister dans `systemes.csv`) |
| proprietaire_id, privilegie, actif, derniere_connexion | la personne ; un des `--roles-privilegies` ; compte activé ; attribut `derniere_connexion` |

Les comptes de service de Keycloak sont ignorés (l'API ne les liste pas). Lignes triées : deux exports identiques donnent des fichiers identiques. Les fichiers produits se déposent comme les autres, après les référentiels.

```bash
# avec le jar de l'application ; dans l'image : docker run --rm --entrypoint java -v "$PWD:/travail" -w /travail IMAGE -cp /opt/sentinelle/app.jar …
java -cp sentinelle-application.jar -Dloader.main=sn.sentinelle.ingestion.keycloak.ExportKeycloak \
  org.springframework.boot.loader.launch.PropertiesLauncher \
  --fichier hopital-realm.json --systeme annuaire --roles-privilegies role_admin_systeme --sortie ./pivot
# en direct
KEYCLOAK_CLIENT_SECRET=… java … ExportKeycloak --url https://iam.hopital.sn/auth --realm hopital \
  --client sentinelle-export --systeme annuaire --sortie ./pivot
```

## 6. Schéma PostgreSQL (géré par Flyway)

```sql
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
```

Les noms des personnes et services dans `alerte` sont copiés au moment de la détection (dénormalisation assumée : l'alerte doit rester lisible même si le référentiel change).
