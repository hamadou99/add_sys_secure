# 02 — Exigences

Chaque exigence a un identifiant cité par le plan (`docs/08`) et par les tests (`@DisplayName("EF-ING-03 …")`).
Priorité : **M** = MVP obligatoire, **S** = souhaitable dans le MVP, **P** = plus tard.

## Exigences fonctionnelles

### Ingestion (EF-ING)

| Id | Exigence | Prio |
|---|---|---|
| EF-ING-01 | Importer un fichier du format pivot (`docs/04`, §2) pour un établissement, par l'API (multipart) ou par dépôt dans un répertoire surveillé. | M |
| EF-ING-02 | Importer un `Bundle` FHIR R4 de ressources `AuditEvent` ou un fichier NDJSON d'`AuditEvent`, converti vers `acces.csv` (mapping `docs/04`, §5). | M |
| EF-ING-03 | Valider chaque ligne (colonnes obligatoires, formats, références connues). Une ligne invalide est rejetée avec un motif ; le lot est importé si le taux de rejet est ≤ 5 % (paramétrable), sinon il est refusé en bloc. | M |
| EF-ING-04 | Convertir les lignes valides en RDF selon le mapping de référence et les stocker dans le graphe de faits de l'établissement. Réimporter la même ligne ne crée pas de doublon (IRI déterministes). | M |
| EF-ING-05 | Calculer `hao:dureeEffectiveMinutes` des sessions en Java (fin − début). | M |
| EF-ING-06 | Valider le graphe du lot avec `ontology/shapes/sentinelle-shapes.ttl` et attacher le rapport de qualité au lot. | M |
| EF-ING-07 | Pseudonymiser à l'ingestion tout identifiant patient qui n'est pas déjà au format `HX-…` (HMAC-SHA256, clé propre à l'établissement), et refuser toute colonne de nom de patient. | M |
| EF-ING-08 | Historiser chaque lot : source, type, nom de fichier, empreinte SHA-256, dates, nombre de lignes, de rejets, statut. | M |
| EF-ING-09 | Adaptateur d'export Keycloak (utilisateurs, groupes, rôles) vers `personnes.csv` et `comptes.csv`. | S |

### Détection (EF-DET)

| Id | Exigence | Prio |
|---|---|---|
| EF-DET-01 | Lancer une exécution de détection pour un établissement : à la demande (API) et selon une planification (cron, défaut toutes les heures). | M |
| EF-DET-02 | Une exécution charge TBox + extension + faits de l'établissement, applique `ontology/rules/*.ru` dans l'ordre alphabétique, puis chaque détection active. | M |
| EF-DET-03 | Chaque ligne de résultat devient une alerte, identifiée par `(établissement, code, sujet)` : une exécution répétée ne duplique pas les alertes ; une alerte close réapparue n'est pas recréée sauf si l'horodatage de l'événement est plus récent que la clôture. | M |
| EF-DET-04 | Chaque alerte stocke une **preuve** : variables de la ligne de résultat, libellés résolus, et la requête (code + version) qui l'a produite. | M |
| EF-DET-05 | Les détections sont activables et paramétrables par établissement (seuil A06, délai B07, gravité). | M |
| EF-DET-06 | Les 15 détections du catalogue (`docs/05`) sont livrées ; les jeux dorés passent. | M |
| EF-DET-07 | Une exécution produit un rapport : durée par étape, nombre de triplets, nombre d'alertes nouvelles / existantes par code. | M |

### Alertes et circuit de revue (EF-REV)

| Id | Exigence | Prio |
|---|---|---|
| EF-REV-01 | Lister, filtrer (code, volet, gravité, statut, période, personne, service), trier et paginer les alertes. | M |
| EF-REV-02 | Afficher une alerte : explication en français, preuve, éléments liés (personne, compte, dossier pseudonymisé), historique des événements. | M |
| EF-REV-03 | Faire évoluer une alerte selon le cycle de vie (`docs/03`, §5) ; chaque transition est horodatée, attribuée, commentée. | M |
| EF-REV-04 | Demander une justification à la personne concernée ; celle-ci la voit dans « Mes alertes » et répond par un texte (2 000 caractères max). | M |
| EF-REV-05 | Clore avec une qualification obligatoire : `LEGITIME`, `FAUX_POSITIF`, `INCIDENT_CONFIRME`. | M |
| EF-REV-06 | Assigner une alerte à un utilisateur ; affecter automatiquement les alertes A au DPO et les B au RSSI de l'établissement. | S |
| EF-REV-07 | Notifier par courriel une demande de justification et les alertes CRITIQUES. | S |
| EF-REV-08 | Exporter la liste filtrée en CSV. | S |

### Consultations et tableau de bord (EF-CON)

| Id | Exigence | Prio |
|---|---|---|
| EF-CON-01 | Tableau de bord : alertes ouvertes par gravité et par volet, tendance sur 30 jours, délai médian de traitement, taux de faux positifs par code. | M |
| EF-CON-02 | Équipe de soin d'un patient (C01) à partir de son pseudonyme. | M |
| EF-CON-03 | Piste d'audit d'un dossier (C05) : qui, quand, quelle action, quel contexte, quelle décision. | M |
| EF-CON-04 | Explorateur de politiques (C02) : catégories lisibles par rôle, interdictions. | M |
| EF-CON-05 | Statistiques d'accès par service et catégorie (C04), accès refusés (C03). | M |
| EF-CON-06 | Rapport de conformité périodique (HTML imprimable) : volumes, alertes, délais, incidents confirmés. | S |

### Administration (EF-ADM)

| Id | Exigence | Prio |
|---|---|---|
| EF-ADM-01 | Créer un établissement (code, nom, fuseau, clé de pseudonymisation générée et stockée chiffrée). | M |
| EF-ADM-02 | Gérer les paramètres des détections par établissement. | M |
| EF-ADM-03 | Consulter le journal d'audit de l'outil, vérifier l'intégrité de la chaîne de hachage. | M |
| EF-ADM-04 | Purger les faits et alertes au-delà de la durée de conservation paramétrée (défaut 24 mois). | S |

## Exigences non fonctionnelles

| Id | Exigence | Prio |
|---|---|---|
| ENF-01 | **Performance** : 100 000 accès + référentiels d'un hôpital de 1 500 agents traités (ingestion + exécution complète) en moins de 5 minutes sur la machine de référence : 4 vCPU, 16 Go RAM, SSD. Mesure reproductible (`tools/` + lot 4). | M |
| ENF-02 | **Volume** : 3 millions d'accès conservés par établissement sans dégradation de la consultation des alertes (< 1 s pour la première page). | S |
| ENF-03 | **Sécurité** : OIDC Keycloak, rôles et cloisonnement par établissement (`docs/07`). Aucune route non authentifiée hors `/actuator/health`. | M |
| ENF-04 | **Traçabilité** : 100 % des lectures d'alerte, transitions, exports et changements de paramètres journalisés, chaîne de hachage vérifiable. | M |
| ENF-05 | **Explicabilité** : toute alerte porte un texte compréhensible par un non-informaticien et la preuve technique. | M |
| ENF-06 | **Souveraineté** : déploiement complet sans accès Internet à l'exécution (images et dépendances embarquées). | M |
| ENF-07 | **Langue** : interface et messages en français ; dates au format `jj/mm/aaaa hh:mm`. | M |
| ENF-08 | **Disponibilité** : redémarrage sans perte (TDB2 et PostgreSQL persistants, exécution interrompue reprise ou marquée en échec). | M |
| ENF-09 | **Maintenabilité** : couverture de tests ≥ 80 % sur `sentinelle-semantique` et `sentinelle-ingestion`. | S |
| ENF-10 | **Accessibilité** : interface conforme WCAG 2.1 AA sur les écrans principaux. | S |
