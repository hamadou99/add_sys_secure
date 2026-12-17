# Guide du responsable de la sécurité des systèmes d'information (RSSI)

Vous traitez les alertes du **volet B** (identités et privilèges), plus **A05** (rôle technique
lisant des données de santé) et **A08** (compte partagé ou sans titulaire). Connexion, double
authentification, écrans et circuit de revue sont les mêmes que pour le DPO : lire d'abord le
[guide du DPO](guide-dpo.md), sections « Se connecter » et « Traiter une alerte ».

## Les alertes du volet B

| Code | Ce que cela signifie | Action habituelle |
|---|---|---|
| B01 | Compte encore actif après le départ du titulaire | Désactiver le compte ; vérifier qu'il n'a pas servi (A07) |
| B02 | Compte à privilèges sans propriétaire nominatif | Nommer un responsable ou supprimer le compte |
| B03 | Une personne cumule deux rôles incompatibles (séparation des tâches) | Retirer un des rôles, ou documenter une dérogation |
| B04 | Session à privilèges ouverte sans approbation | Retrouver la demande ; rappel de la procédure |
| B05 | Session approuvée par la personne qui l'utilise (quatre yeux) | Rappel de la règle des quatre yeux |
| B06 | Durée de session à privilèges dépassée | Vérifier les actions faites au-delà de la durée accordée |
| B07 | Compte inactif depuis longtemps (90 jours par défaut) | Désactiver après confirmation du responsable |

Les alertes B portent sur un compte, une personne ou une session, pas sur un dossier patient :
vous ne voyez aucun pseudonyme de patient sauf pour A05 et A08.

**Demander une justification** n'est possible que si l'alerte désigne une personne (pas pour un
compte de service sans titulaire, B02 : le corriger directement).

## Données d'entrée

La qualité des alertes B dépend des exports IAM/PAM déposés par l'administrateur de
l'établissement : `comptes.csv` (actif, privilégié, propriétaire), `personnes.csv` (dates de
départ), `roles_incompatibles.csv` (matrice de séparation des tâches), `sessions_privilegiees.csv`
(bastion). L'adaptateur Keycloak (`ExportKeycloak`) produit `personnes.csv` et `comptes.csv`
depuis un annuaire Keycloak. Un faux positif récurrent signale souvent un export incomplet.

## Rapport de conformité et journal

Le rapport de conformité couvre votre périmètre (volet B, A05, A08). Le journal d'audit de
l'outil (Administration › Journal d'audit, pour les auditeurs et administrateurs) trace toutes
les lectures et décisions ; le bouton « Vérifier » recalcule la chaîne de hachage.
