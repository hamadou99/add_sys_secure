# Guide du délégué à la protection des données (DPO)

Sentinelle relit chaque heure les journaux d'accès au dossier patient et signale les accès qui
méritent une explication. Vous traitez les alertes du **volet A** (accès aux dossiers) et
l'alerte **A08** (compte d'une autre personne). Sentinelle **ne bloque jamais** un accès : il
vous aide à prouver après coup que chaque accès était justifié, attribuable et vérifiable.

## Se connecter

Adresse : celle communiquée par la DSI (ex. `https://sentinelle.hopital.sn`). À la première
connexion : changer le mot de passe temporaire, puis configurer la double authentification
(application FreeOTP, Aegis, Google Authenticator… : scanner le QR code). Le code à six chiffres
est demandé à chaque connexion. La session se ferme après 30 minutes d'inactivité.

Chacune de vos actions (lecture d'une alerte, export, décision) est inscrite dans le journal
d'audit de l'outil, chaîné et infalsifiable : vous êtes vous-même audité.

## Tableau de bord

Alertes ouvertes par gravité et par volet, tendance sur 30 jours (nouvelles et clôturées),
délai médian de traitement, taux de faux positifs par détection, dernière exécution. Un taux de
faux positifs élevé sur une détection signale un référentiel à corriger (relations de soin
incomplètes, départs non déclarés), à remonter à l'administrateur de l'établissement.

## Les alertes du volet A

| Code | Ce que cela signifie | Question à poser |
|---|---|---|
| A01 | Accès à un dossier sans relation de soin enregistrée | La personne soignait-elle ce patient ? La relation manque-t-elle dans l'export ? |
| A02 | Accès d'urgence (« bris de glace ») sans justification | Quelle était l'urgence ? |
| A03 | Donnée sensible consultée hors du service concerné (psychiatrie, VIH…) | Pourquoi ce service avait-il besoin de cette catégorie ? |
| A04 | Consultation de son propre dossier ou de celui d'un collègue | Accès personnel interdit : rappel de la règle |
| A05 | Rôle technique (informaticien, administrateur) lisant des données de santé | Maintenance demandée ? Ticket ? |
| A06 | Nombre anormal de dossiers consultés dans une journée | Activité exceptionnelle ou extraction ? |
| A07 | Accès après la date de départ de la personne | Compte non désactivé : incident probable |
| A08 | Accès avec le compte d'une autre personne, ou d'un compte sans titulaire | Partage de compte ? |

Gravité : **Critique** (A05, A07), **Élevée**, **Moyenne**, **Faible** — toujours indiquée par
une couleur, un symbole et un mot.

## Traiter une alerte

**Alertes** : filtrer par code, gravité, statut, période, personne ou service (les filtres restent
dans l'adresse : on peut la partager avec un collègue habilité). « Regrouper par sujet » réunit
les alertes d'un même accès.

Ouvrir une alerte : l'explication en français vient en tête, puis les faits (qui, quand, quel
dossier pseudonymisé `HX-…`, quelle catégorie), les autres alertes du même sujet, la preuve
technique (repliable) et l'historique. Seuls les boutons permis dans l'état de l'alerte
apparaissent.

| État | Vous pouvez |
|---|---|
| Nouvelle | **Prendre en charge**, **Clore** |
| En analyse | **Demander une justification**, **Clore** |
| Justification demandée | **Relancer** |
| Justification reçue | lire la réponse, **Demander une justification** à nouveau, **Clore** |
| Clôturée | **Rouvrir** (motif obligatoire) |
| Tous | **Commenter**, **Assigner** à un collègue |

**Demander une justification** : écrire un message neutre (« Merci de préciser le motif de
votre consultation du 12/12 à 14 h 30 »). La personne le voit dans « Mes alertes » et, si les
courriels sont activés, reçoit un avis sans aucun détail (ni patient, ni catégorie). Elle ne voit
ni la preuve, ni les autres alertes.

**Clore** : choisir une qualification.

- **Accès légitime** : la détection était juste, mais l'accès était justifié (ex. remplacement
  d'un collègue non déclaré dans les relations de soin).
- **Faux positif** : la détection s'est trompée (données ou règle à revoir).
- **Incident confirmé** : accès injustifié avéré ; un commentaire est obligatoire. Suivre ensuite
  la procédure de l'établissement (direction, ressources humaines, notification à la CDP si une
  violation de données est caractérisée).

Une alerte close peut réapparaître si un nouvel accès du même type survient après la clôture
(événement « Détectée à nouveau »).

Si deux personnes modifient la même alerte en même temps, la seconde reçoit un message
« l'alerte a changé » : la vue se recharge, refaire l'action.

## Consultations

- **Équipe de soin** d'un patient : qui a une relation de soin active avec un dossier.
- **Piste d'audit d'un dossier** : tous les accès à un dossier pseudonymisé, avec la décision.
- **Politiques**, **Accès refusés**, **Statistiques** par service et catégorie.

Pour répondre à une personne qui demande qui a consulté son dossier (droit d'accès), la DSI
calcule son pseudonyme avec l'outil de pseudonymisation de l'établissement ; vous consultez
ensuite la piste d'audit de ce pseudonyme. Sentinelle ne connaît pas les noms des patients.

## Rapport de conformité

**Rapport de conformité** : choisir la période (mois précédent par défaut), prévisualiser,
enregistrer en HTML ou imprimer en PDF. Il présente les volumes analysés, les alertes par
gravité et par code, les qualifications, les délais de traitement, les incidents confirmés et
l'intégrité du journal d'audit. Il ne contient aucun nom ni pseudonyme : il peut être joint au
registre des traitements ou présenté en comité.

## Bonnes pratiques

- Traiter les alertes Critiques sous 48 h, les autres sous 15 jours.
- Ne jamais copier un pseudonyme ou une preuve dans un courriel : envoyer le lien de l'alerte.
- Documenter chaque clôture d'un commentaire bref : il sert de preuve lors d'un contrôle.
