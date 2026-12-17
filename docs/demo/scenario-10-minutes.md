# Démonstration de 10 minutes

Public : direction d'un établissement, DPO, RSSI, DSI. But : montrer qu'avec Sentinelle chaque
accès à une donnée de santé est **justifié, attribuable et vérifiable**, sans bloquer les soins.
Le jeu est un hôpital fictif (300 agents, 6 000 patients pseudonymisés, 10 000 accès sur
30 jours) avec des anomalies injectées : aucune donnée réelle.

## Préparer (la veille, 5 minutes)

Sur une machine de démonstration installée selon `docs/exploitation/installation.md`, avec dans
`.env` : `SENTINELLE_REALM=./keycloak-demo` et `SENTINELLE_DEMO_SECRET=$(openssl rand -hex 24)`
(realm avec les comptes fictifs `admin.plateforme`, `admin.demo`, `dpo.demo`, `rssi.demo`,
`auditeur.demo`, `professionnel.demo`, mot de passe temporaire `demo-a-changer`).

```bash
cd deploy/production
docker compose up -d --wait
SENTINELLE_DEMO_SECRET=$(sed -n 's/^SENTINELLE_DEMO_SECRET=//p' .env) \
  python3 ../../tools/charger_demo.py --url https://<hôte> \
    --keycloak-admin https://localhost:9443/auth [--cacert certificats/fullchain.pem]
```

Une seule commande : génération du jeu, création de l'établissement `demo`, dépôt des 12
fichiers, exécution des 15 détections, contrôle des 212 alertes attendues, et rattachement de
`professionnel.demo` à l'auteur d'un accès hors relation de soin (le nom s'affiche : le noter).
Environ 30 secondes.

Se connecter une fois avec chaque compte (changement du mot de passe, enrôlement TOTP pour le
DPO et le RSSI) ; ouvrir trois onglets privés : DPO, professionnel, RSSI.

## Le déroulé

| Minute | Écran | À dire |
|---|---|---|
| 0–1 | **Tableau de bord** (DPO) | « Sentinelle relit chaque heure les journaux du dossier patient et des comptes à privilèges. Il ne bloque rien : il contrôle après coup. Voici les alertes ouvertes par gravité et par volet : accès aux dossiers (A) et identités et privilèges (B). » |
| 1–3 | **Alertes**, détection A01, personne = l'identifiant affiché par le chargement | « Un accès à un dossier sans relation de soin. » Ouvrir l'alerte : l'explication en français en tête, puis les faits, le dossier sous pseudonyme `HX-…`, la preuve technique repliable. « Sentinelle ne connaît aucun nom de patient. » |
| 3–4 | Même alerte : **Prendre en charge**, **Demander une justification** | « Le DPO ne conclut pas seul : il demande une explication. La personne reçoit un courriel sans aucun détail. » |
| 4–5 | Onglet professionnel : **Mes alertes** | « Le professionnel voit la demande et répond. Il ne voit ni la preuve ni les autres alertes. » Répondre : « Remplacement d'un collègue pendant la garde. » |
| 5–6 | Onglet DPO : **Clore** › Accès légitime | « Procédure contradictoire, décision tracée, qualification utile pour mesurer les faux positifs. » Montrer l'**historique** de l'alerte. |
| 6–7 | **Alertes**, A05 ou A07 (Critique) | « Un informaticien qui lit des données de santé ; un accès après la date de départ. » |
| 7–8 | Onglet RSSI : **Alertes**, Volet B | « Compte resté actif après un départ (B01), cumul de rôles incompatibles (B03), sessions à privilèges sans approbation ou auto-approuvées (B04, B05). » |
| 8–9 | DPO : **Rapport de conformité** › Mois en cours › Établir | « Un document imprimable pour le comité ou la CDP, sans aucun nom. » |
| 9–10 | **Journal d'audit** (compte `auditeur.demo`) › Vérifier | « L'outil s'audite lui-même : chaque lecture, export ou décision est chaîné par hachage. Si quelqu'un modifie une ligne en base, la vérification le montre. Tout tourne sur un serveur de l'établissement, sans Internet. » |

## Questions fréquentes

- **Et en cas d'urgence ?** Rien n'est bloqué ; l'accès d'urgence non justifié (A02) est revu
  après coup.
- **Quelles données faut-il fournir ?** Douze fichiers CSV (format pivot, `docs/04`), exportés
  du DPI, de l'annuaire, des RH et du bastion ; les patients pseudonymisés chez vous avec l'outil
  fourni.
- **Combien de temps pour analyser ?** 100 000 accès en moins de 2 minutes sur un serveur de 4
  cœurs (mesure du lot 4, à refaire sur votre machine).
- **Où sont les données ?** Sur votre serveur ou au centre de données national ; l'outil
  fonctionne sans Internet.

## Remettre à zéro

`docker compose down -v` efface tout (volumes compris) ; puis `docker compose up -d --wait` et
de nouveau `charger_demo.py`.

Ce scénario est joué automatiquement par `frontend/e2e/demo.spec.ts` (voir l'en-tête du fichier).
