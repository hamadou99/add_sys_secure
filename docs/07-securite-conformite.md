# 07 — Sécurité et conformité

Sentinelle traite des **métadonnées d'accès à des données de santé** : qui a consulté quel dossier, quand. Ces métadonnées sont elles-mêmes sensibles (savoir qu'une personne a un dossier en psychiatrie ou en infectiologie est une donnée de santé). L'outil doit donc être au moins aussi protégé que les systèmes qu'il audite.

## 1. Minimisation des données (ADR-004)

- Patients : pseudonyme `HX-…` uniquement. HMAC-SHA256(identifiant patient, clé de l'établissement), tronqué à 16 caractères hexadécimaux, préfixe `HX-`. Le calcul est fait **chez l'établissement** de préférence (script fourni, lot 2) ; Sentinelle sait aussi le faire à l'ingestion (EF-ING-07).
- Aucun nom de patient, aucune date de naissance, aucun contenu clinique : seule la **catégorie** de données consultée est connue.
- Personnel : nom, service, rôles, dates d'arrivée et de départ. Nécessaire à l'attribuabilité.
- Conservation paramétrable (défaut 24 mois), purge planifiée (EF-ADM-04). La purge (L7.4) tourne chaque nuit (`SENTINELLE_PURGE_CRON`, défaut 2 h 30 UTC) ou à la demande de l'administrateur de l'établissement (`POST /etablissements/{etab}/purges`). Limite = maintenant − `conservation_mois`. Elle supprime les faits d'accès antérieurs à la limite, les sessions à privilèges et relations de soin terminées avant la limite, les alertes **clôturées** dont l'événement, la dernière détection et le dernier geste de revue sont antérieurs à la limite (avec leur historique), et les lots d'ingestion terminés reçus avant la limite (ligne, rejets, fichier déposé). Une alerte encore en revue n'est jamais purgée ; les référentiels (personnes, comptes, rôles) sont un dernier état connu et restent. Le journal d'audit de l'outil n'est **jamais** purgé ; chaque purge y est inscrite (`PURGE`, bilan chiffré, sans identifiant).
- Courriels (EF-REV-07, L7.1) : ni pseudonyme de patient, ni catégorie de données, ni nom de personne, ni commentaire de l'analyste ; seulement l'établissement, le code de détection, la date de l'événement et un lien vers Sentinelle, où l'accès est authentifié et journalisé. Un courriel par destinataire (aucune adresse n'est montrée aux autres). Les adresses sont lues dans Keycloak au moment de l'envoi (compte de service `sentinelle-annuaire`, lecture seule : `view-users`, `view-realm`) ; Sentinelle ne les stocke pas. Chaque envoi est journalisé (`NOTIFICATION`, nombre de destinataires, sans adresse).

## 2. Authentification et rôles

OIDC via Keycloak, realm `sentinelle`, client `sentinelle-api` (bearer-only) et `sentinelle-web` (public, PKCE). Jetons JWT signés, durée 5 min, rafraîchissement 30 min. Double authentification (TOTP) obligatoire pour `DPO`, `RSSI`, `ADMIN_ETABLISSEMENT`, `ADMIN_PLATEFORME`.

Le jeton porte un attribut `etablissements` (liste de codes) : un utilisateur ne voit que les établissements listés. Le contrôle est fait côté serveur sur **chaque** requête (`EtablissementAccessGuard`), pas seulement dans l'interface.

| Rôle | Peut |
|---|---|
| `ADMIN_PLATEFORME` | Créer des établissements, gérer les comptes de service. **Ne lit pas les alertes.** |
| `ADMIN_ETABLISSEMENT` | Déposer des lots, lancer une exécution, paramétrer les détections, lire les rapports de lot, lancer une purge. Lit les alertes B. |
| `DPO` | Lire et traiter les alertes du volet A et A08 ; consultations C01–C05 ; rapport de conformité. |
| `RSSI` | Lire et traiter les alertes du volet B, A05 et A08 ; consultations C02–C04 ; rapport de conformité de son périmètre. |
| `AUDITEUR` | Lecture seule de tout l'établissement (alertes, preuves, historique, journal d'audit, rapport de conformité). Aucune transition. |
| `PROFESSIONNEL` | Voir uniquement « Mes alertes » à l'état `JUSTIFICATION_DEMANDEE` ou `JUSTIFICATION_RECUE` dont il est la personne concernée ; répondre. Ne voit ni la preuve technique, ni les autres alertes. |

Le lien entre l'utilisateur Keycloak d'un professionnel et son `personne_id` passe par l'attribut utilisateur `personne_id`.

## 3. Transitions autorisées

| Depuis | Action | Vers | Rôles |
|---|---|---|---|
| NOUVELLE | prendre en charge | EN_ANALYSE | DPO / RSSI selon le volet |
| NOUVELLE, EN_ANALYSE, JUSTIFICATION_RECUE | clore (qualification obligatoire, commentaire obligatoire si `INCIDENT_CONFIRME`) | CLOTUREE | DPO / RSSI |
| EN_ANALYSE, JUSTIFICATION_RECUE | demander une justification | JUSTIFICATION_DEMANDEE | DPO / RSSI ; impossible si l'alerte n'a pas de personne |
| JUSTIFICATION_DEMANDEE | répondre | JUSTIFICATION_RECUE | PROFESSIONNEL concerné uniquement |
| JUSTIFICATION_DEMANDEE | relancer | JUSTIFICATION_DEMANDEE | DPO / RSSI |
| CLOTUREE | rouvrir (motif obligatoire) | EN_ANALYSE | DPO / RSSI |
| tout état | commenter, assigner | inchangé | DPO / RSSI |

Toute autre combinaison renvoie `409` (transition invalide) ou `403` (rôle insuffisant). Les tests couvrent la matrice complète.

## 4. Auditer l'auditeur

- Chaque lecture d'alerte (détail), consultation, export, transition, dépôt de lot, changement de paramètre et refus d'accès est écrit dans `journal_audit_outil`, par un `HandlerInterceptor` + des appels explicites dans les services.
- Le journal est chaîné : `hachage = SHA-256(hachage_precedent ‖ horodatage ‖ utilisateur ‖ etablissement_code ‖ action ‖ ressource ‖ adresse_ip ‖ resultat)`, champs séparés par un saut de ligne (valeur absente = chaîne vide), horodatage ISO 8601 UTC à la microseconde ; la première entrée a pour précédent 64 zéros. Les écritures sont sérialisées par un verrou consultatif PostgreSQL. Un trigger PostgreSQL interdit `UPDATE`, `DELETE` et `TRUNCATE`. `GET /api/v1/journal-audit/verification` recalcule la chaîne.
- Le compte applicatif PostgreSQL n'a que `INSERT, SELECT` sur cette table.

## 5. Protection technique

- TLS 1.2+ partout (reverse proxy nginx), HSTS, en-têtes de sécurité (CSP stricte, `X-Content-Type-Options`, `frame-ancestors 'none'`).
- Chiffrement au repos : volume chiffré (LUKS) pour TDB2, PostgreSQL et les lots ; clés de pseudonymisation chiffrées par une clé maître (variable d'environnement ou fichier monté, jamais en base en clair).
- Dépôt de fichiers : taille max 500 Mo, types acceptés `text/csv`, `application/json`, `application/fhir+json`, `application/x-ndjson` ; analyse en flux, pas de chargement entier en mémoire.
- Requêtes SPARQL : uniquement les fichiers du catalogue, paramètres liés via `ParameterizedSparqlString` (jamais de concaténation de chaîne avec une entrée utilisateur). Aucun point d'accès SPARQL exposé.
- Dépendances : analyse OWASP Dependency-Check et `npm audit` en CI ; images Docker non root, système de fichiers en lecture seule sauf volumes de données.
- Limitation de débit sur l'API (100 req/min/utilisateur par défaut).

## 6. Cadre juridique (à valider par un juriste avant tout pilote)

- **Sénégal** : loi n° 2008-12 sur la protection des données à caractère personnel ; formalités auprès de la CDP (déclaration ou demande d'autorisation, à déterminer pour un traitement de données de santé) ; suivre le projet de loi sur la santé numérique et la révision de la loi de 2008.
- **Rôles** : l'établissement est responsable du traitement ; l'éditeur de Sentinelle est sous-traitant. Contrat de sous-traitance, registre des traitements, analyse d'impact (AIPD) fournie en modèle (livrable du lot 8).
- **Hébergement** : en priorité sur l'infrastructure souveraine (cloud souverain, centre de données national) ou dans l'établissement ; aucune donnée hors du territoire.
- **Transparence** : le personnel doit être informé que ses accès sont audités (charte informatique). Modèle de note d'information fourni au lot 8.
