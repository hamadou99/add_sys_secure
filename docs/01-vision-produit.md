# 01 — Vision produit

## Problème

Le Sénégal déploie un dossier patient informatisé (DPI) à l'échelle nationale. Plus il y a de données de santé numérisées et partagées entre services, plus il y a de personnes qui peuvent les consulter. Les risques connus ailleurs apparaissent : consultation par curiosité (dossier d'un collègue, d'une personnalité), accès d'urgence jamais revus, comptes de personnes parties toujours actifs, comptes administrateurs partagés.

Le cadre juridique va se durcir : une loi sur la santé numérique est en préparation dans le cadre du New Deal technologique, en complément de la loi de 2008 sur les données personnelles et du contrôle de la CDP. Les établissements devront démontrer qu'ils maîtrisent qui accède à quoi.

Les outils de gouvernance des identités existants (SailPoint, CyberArk…) sont chers, hébergés hors du pays et ne savent pas relier un accès à une **relation de soin**.

## Proposition de valeur

> Sentinelle prouve que chaque accès à une donnée sensible était justifié, attribuable et vérifiable. Conçu d'abord pour les dossiers patients, applicable à tout système à privilèges. Hébergé au Sénégal.

- **Explicable** : chaque alerte dit pourquoi, en français, avec les faits qui la fondent (pas une boîte noire statistique).
- **Non intrusif** : lit des journaux et des exports ; ne modifie ni le DPI ni l'IAM ; ne bloque aucun soin.
- **Souverain** : déployable dans le cloud souverain ou le centre de données national, technologies ouvertes, équipe locale.
- **Fondé sur des standards** : ontologie OWL, SPARQL, SHACL ; entrées FHIR AuditEvent et CSV ; sortie API REST.

## Utilisateurs

| Persona | Besoin principal | Volet |
|---|---|---|
| **Délégué à la protection des données** (hôpital ou ministère) | Voir les accès suspects aux dossiers, obtenir les justifications, produire un rapport à la CDP | A |
| **RSSI** | Comptes orphelins, cumuls de rôles, sessions administrateur non approuvées | B (+ A05, A08) |
| **Professionnel de santé** | Répondre simplement quand on lui demande de justifier un accès | A |
| **Administrateur de l'établissement** | Charger les fichiers, régler les seuils, activer les détections | A, B |
| **Auditeur externe / inspecteur** | Lire, sans modifier, l'historique et les preuves | A, B |

## Périmètre du MVP

Inclus : ingestion par fichiers (pivot CSV, FHIR AuditEvent), 15 détections, tableau de bord, circuit de revue, consultations (équipe de soin, piste d'audit d'un dossier, politiques, statistiques), multi-établissement, sécurité Keycloak, journal d'audit de l'outil, déploiement Docker Compose.

Exclus du MVP (voir `ETAT.md`, « Idées pour plus tard ») : décision d'accès en temps réel, connecteurs directs aux API d'un DPI particulier, apprentissage automatique, notifications SMS/WhatsApp, rapport PDF signé, application mobile.

## Indicateurs de succès du pilote

- 100 % des accès du lot pilote ingérés sans rejet non expliqué.
- Temps de traitement de 100 000 accès inférieur à 5 minutes sur la machine de référence (`docs/02`, ENF-01).
- Taux de fausses alertes mesuré après revue, objectif < 30 % sur A01 au bout d'un mois de réglage.
- Délai médian de justification d'un accès signalé inférieur à 72 h.
