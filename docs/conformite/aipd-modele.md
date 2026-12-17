# Analyse d'impact relative à la protection des données — modèle

> Modèle à faire relire par un juriste. Voir [README.md](README.md).

**Traitement** : audit a posteriori des accès aux données sensibles (« Sentinelle »)
**Responsable du traitement** : [établissement, adresse, représentant légal]
**DPO** : [nom, coordonnées]
**Sous-traitant éventuel** : [éditeur, ou « aucun : exploitation par l'établissement »]
**Version / date** : [1.0 — jj/mm/aaaa] · **Revue prévue** : [annuelle, et à toute modification]

## 1. Description du traitement

**Finalité.** Vérifier après coup que chaque accès au dossier patient informatisé et chaque
usage d'un compte à privilèges était justifié, attribuable et vérifiable ; détecter les accès
anormaux ; permettre au DPO et au RSSI de les instruire et d'en rendre compte. Le traitement ne
décide jamais en temps réel d'autoriser ou de refuser un accès.

**Finalités exclues** : évaluation de la performance ou de la productivité du personnel,
surveillance générale de l'activité, toute décision automatique à l'égard d'une personne. Une
alerte n'est qu'un signal soumis à un examen humain et contradictoire (demande de justification).

**Personnes concernées.** (a) Personnel et prestataires disposant d'un compte sur les systèmes
audités ; (b) patients, uniquement sous forme pseudonymisée.

**Données traitées.**

| Catégorie | Données | Source |
|---|---|---|
| Personnel | identifiant, nom, service, rôles, dates d'arrivée et de départ, comptes, sessions à privilèges | RH, annuaire (IAM), bastion (PAM) |
| Accès | horodatage, compte, dossier pseudonymisé `HX-…`, catégorie de données consultée (pas son contenu), action, décision, justification d'urgence | journaux du DPI |
| Patients | pseudonyme `HX-…` (HMAC-SHA256 avec une clé propre à l'établissement) ; relations de soin pseudonymisées | DPI |
| Revue | alertes, qualifications, commentaires du DPO / RSSI, justifications du personnel | Sentinelle |
| Journal de l'outil | qui a lu, exporté ou décidé quoi dans Sentinelle | Sentinelle |

Aucun nom de patient, aucune date de naissance, aucun contenu clinique. La seule connaissance
de la **catégorie** consultée (ex. psychiatrie) pour un pseudonyme reste une donnée sensible.

**Destinataires.** DPO (volet A), RSSI (volet B), auditeur interne (lecture), administrateur de
l'établissement (dépôt des fichiers, alertes du volet B) ; le professionnel concerné voit
uniquement la demande qui le vise. Aucun transfert hors du territoire.

**Durées de conservation.** Faits d'accès et alertes clôturées : [24] mois (purge automatique
quotidienne) ; journal de l'outil : [durée à fixer — il n'est jamais purgé automatiquement] ;
sauvegardes : [14] jours.

## 2. Nécessité et proportionnalité

| Question | Réponse proposée |
|---|---|
| Base légale | [à déterminer par le juriste : obligation de sécurité, intérêt légitime, mission de service public] |
| Minimisation | pseudonymisation des patients à la source (script fourni) ou à l'ingestion ; aucune donnée clinique ; courriels sans aucun détail |
| Exactitude | rapport de qualité à chaque dépôt (rejets, contrôles SHACL) ; possibilité de qualifier une alerte en « faux positif » |
| Information des personnes | note d'information au personnel ([modèle](note-information-personnel.md)) ; information des patients par [livret d'accueil / affichage] |
| Droits des personnes | accès et rectification par le DPO ; un professionnel répond à chaque demande avant toute conclusion |
| Sous-traitance | [clauses de sous-traitance](clauses-sous-traitance.md) si l'éditeur a accès aux données |
| Hébergement | dans l'établissement ou sur une infrastructure souveraine ; fonctionnement sans Internet |

## 3. Risques et mesures

| Risque | Gravité / vraisemblance (avant) | Mesures du logiciel | Mesures de l'établissement | Résiduel |
|---|---|---|---|---|
| Accès illégitime aux alertes (curiosité, fuite) | [ ] | OIDC, double authentification obligatoire DPO/RSSI/administrateurs ; cloisonnement par rôle et par établissement contrôlé à chaque requête ; journal chaîné de toute lecture | attribution nominative des comptes, revue trimestrielle des habilitations | [ ] |
| Modification ou effacement de traces | [ ] | journal chaîné SHA-256 vérifiable ; trigger interdisant modification et suppression ; compte de l'application limité à l'ajout | conservation hors machine des sauvegardes ; vérification hebdomadaire | [ ] |
| Ré-identification des patients | [ ] | pseudonyme HMAC avec clé chiffrée par une clé maître hors base | clé maître sous la garde du RSSI ; clé de pseudonymisation jamais communiquée | [ ] |
| Usage détourné (surveillance du personnel) | [ ] | aucun indicateur individuel de productivité ; tableau de bord agrégé | charte d'usage ; finalités exclues écrites ; avis des instances représentatives | [ ] |
| Conclusion injuste contre un agent (faux positif) | [ ] | explication de chaque alerte ; demande de justification avant clôture ; qualification « faux positif » ; historique complet | procédure contradictoire avant toute suite disciplinaire | [ ] |
| Indisponibilité ou perte | [ ] | sauvegardes quotidiennes vérifiées ; restauration testée | copie hors site ; exercice semestriel | [ ] |
| Interception | [ ] | TLS 1.2+ et HSTS ; réseau interne sans sortie | chiffrement des disques (LUKS) | [ ] |

## 4. Avis et validation

- Avis du DPO : [ ]
- Avis du RSSI : [ ]
- Avis des instances représentatives du personnel (si requis) : [ ]
- Formalité CDP : [déclaration / autorisation n° … du …]
- Décision du responsable du traitement : [ ] — date, signature
