# ADR-003 — Faits en RDF (TDB2), cycle de vie en PostgreSQL

**Statut** : accepté.

**Décision.** Les faits observés (personnes, comptes, accès, relations, sessions) sont en RDF dans TDB2, un graphe nommé par établissement. Les objets à cycle de vie transactionnel (établissements, lots, exécutions, alertes, événements, journal d'audit) sont en PostgreSQL.

**Raisons.** Le circuit de revue a besoin de transactions, de verrous optimistes, d'index de filtrage et de pagination, ce que PostgreSQL fait mieux. Le raisonnement et les détections ont besoin du graphe.

**Conséquences.** Une alerte copie les informations utiles à sa lecture (nom, service, détails, preuve) : elle reste lisible même si les faits sont purgés.
