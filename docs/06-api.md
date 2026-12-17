# 06 — API REST

Le contrat qui fait foi est `api/openapi.yaml` (OpenAPI 3.1, validé). Ce document donne les règles transverses.

## Règles transverses

- Préfixe `/api/v1`. JSON en `camelCase`. Dates ISO 8601 UTC.
- Implémentation **contrat d'abord** : générer les interfaces et DTO avec `openapi-generator-maven-plugin` (`interfaceOnly=true`, `useSpringBoot3=true`, paquet `sn.sentinelle.api`), les contrôleurs implémentent ces interfaces. Le client TypeScript du frontend est généré depuis le même fichier (`openapi-typescript`).
- Erreurs : `application/problem+json`. `403` pour un établissement ou un rôle non autorisé, `404` si la ressource n'existe pas **ou** n'est pas visible (ne pas révéler l'existence), `409` pour transition invalide, version périmée ou exécution déjà en cours, `422` pour validation.
- Verrou optimiste : toute transition envoie `version` ; si elle ne correspond pas, `409`.
- Pagination : `page` (0..), `taille` (≤ 200), réponse `{contenu, total, page}`.
- Journalisation : `GET /alertes/{id}`, toutes les consultations, l'export, toute écriture → `journal_audit_outil`.
- Le rapport de conformité (`GET /etablissements/{etab}/rapport-conformite`, L7.2) est la seule route qui renvoie du HTML : un document autonome (styles intégrés, aucun script ni ressource externe, en-tête `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'`), `Cache-Control: no-store`, journalisé (`RAPPORT_CONFORMITE`). L'interface l'affiche dans un cadre `sandbox` sans `allow-scripts` et propose de l'imprimer ou de l'enregistrer.
- La purge (`POST /etablissements/{etab}/purges`, L7.4, `ADMIN_ETABLISSEMENT`) est synchrone et renvoie le bilan (`BilanPurge`) ; `409` si une exécution de détection de l'établissement est en cours. Elle est journalisée deux fois : la demande (`PURGE_DEMANDEE`) et le bilan (`PURGE`).
- `actionsPossibles` dans `AlerteDetail` est calculé par `AlerteWorkflow` pour l'utilisateur courant : l'interface n'affiche que ces boutons.

## Correspondance avec le projet du cours

| Route | Question de compétence |
|---|---|
| `consultations/equipe-soin` | QC1 |
| `consultations/politiques` | QC2 |
| `consultations/acces-refuses` | QC3 |
| `alertes?code=A02` | QC4 |
| `alertes?code=A03` | QC5 |
| `alertes?code=B02` | QC6 |
| `alertes?code=B04,B05,B06` | QC7 |
| `alertes?code=A01` | QC8 et requête de synthèse |
| `alertes?code=B03` | QC9 |
| `consultations/statistiques` | QC10 |
| `alertes?code=A07,B01` | QC11 |
| `consultations/piste-audit` | QC12 |
