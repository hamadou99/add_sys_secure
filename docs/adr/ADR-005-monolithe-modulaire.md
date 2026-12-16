# ADR-005 — Monolithe modulaire pour le MVP

**Statut** : accepté.

**Décision.** Un seul déployable Spring Boot, découpé en modules Maven (`semantique`, `ingestion`, `application`) aux dépendances à sens unique. Pas de microservices, pas de file de messages.

**Raisons.** Équipe réduite, exploitation simple chez des clients aux équipes informatiques limitées, transactions locales. Le module `semantique` reste une bibliothèque pure, extractible plus tard si nécessaire.
