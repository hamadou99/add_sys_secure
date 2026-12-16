# ADR-008 — Détection par lots planifiés, pas en temps réel

**Statut** : accepté.

**Décision.** Les détections s'exécutent par lots (défaut : toutes les heures, et à la demande), sur l'ensemble des faits de l'établissement. Pas de traitement en flux au MVP.

**Raisons.** L'audit a posteriori tolère un délai d'une heure ; le recalcul complet est simple et sans incohérence ; il n'y a aucun risque de bloquer un soin. Le décideur d'accès en temps réel est explicitement hors périmètre (`docs/01`).

**Conséquences.** Si le volume l'exige, passage à un calcul incrémental (lot 4, L4.5), sans changer le contrat des détections.
