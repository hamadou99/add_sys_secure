# 05 — Catalogue des règles et des détections

## 1. Chaîne d'exécution

```
TBox (healthaccessonto.ttl + sentinelle-ext.ttl) ∪ faits de l'établissement
   │
   ├─ rules/00-inference.ru      inférences OWL 2 RL utiles : sous-classes, inverses, classes définies
   ├─ rules/10-regles-metier.ru  R1 à R4 du cours (R3 généralisée par la matrice SoD)
   │
   ├─ detections/*.rq            une requête SELECT par code → alertes
   └─ consultations/*.rq         requêtes de lecture exposées par l'API → pas d'alerte
```

Les fichiers `.ru` sont exécutés dans l'ordre alphabétique. Ils sont idempotents.

## 2. Contrat d'une détection

Chaque fichier `detections/{CODE}-{nom}.rq` :

- commence par un commentaire `# {CODE} {Libellé} (références facultatives)` puis, sur une ligne suivante, `# Gravité : {GRAVITÉ}.` Le moteur lit ces lignes pour alimenter `regle_detection` : libellé = texte après le code jusqu'à ` (` ou la fin de ligne ; gravité = `CRITIQUE|ELEVEE|MOYENNE|FAIBLE` ;
- est une requête `SELECT ?sujet ?personne ?horodatage ?details` ;
  - `?sujet` (IRI, obligatoire) : l'entité signalée, clé de dédoublonnage ;
  - `?personne` (IRI, facultatif) : la personne concernée (demandeur, titulaire) ;
  - `?horodatage` (xsd:dateTime, facultatif) : l'instant de l'événement ;
  - `?details` (chaîne, obligatoire) : explication en français ;
- peut utiliser les paramètres liés par le moteur : `?seuil` (xsd:integer), `?dateReference` (xsd:dateTime, défaut : début de l'exécution), `?dateLimite` (xsd:dateTime, calculée en Java : `dateReference − joursInactivite`). Aucun autre paramètre sans mise à jour de ce document.

Le moteur enrichit ensuite l'alerte : nom et service de la personne (`foaf:name`, `hao:membreDe/rdfs:label`), identifiant source du sujet (`hao:identifiantSource`), type du sujet (d'après son `rdf:type`).

## 3. Catalogue

| Code | Libellé | Gravité | Sujet | Source dans le cours | Paramètres |
|---|---|---|---|---|---|
| **A01** | Accès hors relation de soin | ELEVEE | accès | QC8 + requête de synthèse | — |
| **A02** | Accès d'urgence (break-glass) non justifié | ELEVEE | accès | QC4, S5 | — |
| **A03** | Donnée sensible consultée hors du service concerné | ELEVEE | accès | QC5 | — |
| **A04** | Consultation de son propre dossier ou de celui d'un collègue | MOYENNE | accès | (nouveau) | — |
| **A05** | Rôle technique accédant à des données de santé | CRITIQUE | accès | QC2, interdiction admin | — |
| **A06** | Volume anormal de dossiers consultés dans une journée | MOYENNE | personne | QC10 (agrégation) | `seuil` (défaut 50) |
| **A07** | Accès après la date de départ | CRITIQUE | accès | QC11 | — |
| **A08** | Accès avec le compte d'une autre personne ou sans propriétaire | ELEVEE | accès | QC6 (attribuabilité) | — |
| **B01** | Compte actif après le départ du titulaire | ELEVEE | compte | R4, QC11 | `dateReference` |
| **B02** | Compte à privilèges sans propriétaire | ELEVEE | compte | QC6, S1 | — |
| **B03** | Cumul de rôles incompatibles | ELEVEE | personne | R3, QC9 | matrice SoD |
| **B04** | Session à privilèges sans approbation | ELEVEE | session | QC7, S2 | — |
| **B05** | Session auto-approuvée (quatre yeux) | ELEVEE | session | QC7, S3 | — |
| **B06** | Durée de session dépassée | MOYENNE | session | QC7, S4 | — |
| **B07** | Compte inactif depuis longtemps | FAIBLE | compte | (nouveau) | `joursInactivite` (défaut 90) |

## 4. Points de conception à respecter

- **Validité temporelle des relations de soin (A01, A04).** Le cours utilisait le drapeau `estActif`. Une détection a posteriori doit vérifier que la relation était valide **à l'instant de l'accès** : `debut ≤ t` et pas de `fin < t`. `estActif` est conservé uniquement pour la règle R1 et la consultation C01.
- **Relation collective (A01).** Une relation `hao:concerneService` couvre tout membre du service ou d'une unité rattachée (`hao:membreDe/hao:estRattacheA*`). Sans elle, chaque passage aux urgences produirait des fausses alertes.
- **Partage A01 / A04.** A01 exclut les dossiers de membres du personnel et l'auto-consultation, que A04 traite. Un même accès ne doit pas produire deux alertes pour la même cause.
- **Cumuls voulus.** Un accès peut légitimement déclencher plusieurs codes pour des causes différentes : `A-0008` (A01 et A07), `A-0011` (A01 et A05), `A-0007` (A02 et A03). L'interface les regroupe par sujet (`docs/06`, `GET /alertes?regrouperParSujet=true`).
- **Durées de session (B06).** Calculées en Java à l'ingestion (`hao:dureeEffectiveMinutes`). La formule jour/heure/minute de la forme S4 du cours était fausse quand une session change de mois ; le jeu d'exemple contient exactement ce cas (`S-002`, 30/11 → 01/12).
- **Portée des variables SPARQL.** Un `FILTER` dans un sous-groupe `{ }` d'un `UNION` ne voit pas les variables liées à l'extérieur. Le bogue a été rencontré sur A04 pendant la rédaction ; garder les filtres au niveau où les variables sont liées.
- **Monde fermé.** Les détections lisent le graphe tel qu'il est (absence = absence), comme SHACL. C'est voulu pour un audit ; l'ontologie, elle, reste en monde ouvert.

## 5. Résultats attendus (jeux dorés)

| Code | Jeu « cours » (`data/reference`) | Jeu « échantillon » (`data/samples/pivot`, `seuil`=5) |
|---|---|---|
| A01 | da_08 | A-0005, A-0008, A-0011 |
| A02 | da_07 | A-0007 |
| A03 | da_06, da_07 | A-0006, A-0007 |
| A04 | da_09 | A-0009, A-0010 |
| A05 | — | A-0011 |
| A06 | — | P-INF-01 |
| A07 | da_10 | A-0008 |
| A08 | — | A-0023 |
| B01 | cpt_blanc | C-005 |
| B02 | cpt_root_dpi, cpt_svc_backup | C-012, C-013 |
| B03 | adm_weber | P-TEC-02 |
| B04 | ses_03 | S-003 |
| B05 | ses_02 | S-002 |
| B06 | ses_02 | S-002 |
| B07 | — | C-009 |

Paramètres des jeux dorés : `dateReference` = 2026-12-01T00:00:00Z, `dateLimite` = 2026-09-02T00:00:00Z. Les règles R1/R2 produisent 7 `traite` et 7 `peutLire` sur le jeu du cours.

## 6. Ajouter une détection

1. Écrire `ontology/detections/{CODE}-{nom}.rq` selon le contrat (§2).
2. Ajouter au moins un cas positif et un cas négatif dans `data/samples/pivot`.
3. Mettre à jour `tools/verifier_reference.py` (attendus) et ce catalogue (§3, §5).
4. Vérifier : oracle conforme, `GoldenDatasetTest` vert.
