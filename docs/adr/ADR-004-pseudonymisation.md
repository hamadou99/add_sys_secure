# ADR-004 — Pseudonymisation des patients, aucune donnée clinique

**Statut** : accepté.

**Décision.** Sentinelle ne connaît les patients que par un pseudonyme `HX-` + 16 caractères hexadécimaux = HMAC-SHA256(identifiant, clé de l'établissement). Le calcul se fait de préférence chez l'établissement (script fourni) ; l'ingestion sait le faire en secours. Seule la catégorie des données consultées est connue, jamais leur contenu.

**Conséquences.** Une fuite de la base Sentinelle ne révèle pas l'identité des patients sans la clé. Pour retrouver un patient à partir d'une alerte, le DPO utilise le DPI de l'établissement. Le lien agent ↔ dossier personnel (A04) exige que l'établissement fournisse le pseudonyme de chaque agent ayant un dossier.
