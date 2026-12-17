# Modèles juridiques du pilote (L8.4)

> **Statut : modèles à faire relire par un juriste** (droit sénégalais des données personnelles
> et du travail) **avant tout usage**. Ils ne constituent pas un avis juridique. Les références
> de textes sont à vérifier sur leur version en vigueur au moment du pilote (une révision de la
> loi de 2008 et un texte sur la santé numérique sont annoncés).

| Document | Pour qui | Qui le remplit |
|---|---|---|
| [aipd-modele.md](aipd-modele.md) | Analyse d'impact relative à la protection des données (AIPD) du traitement « audit des accès » | Le DPO de l'établissement (responsable du traitement), avec l'éditeur |
| [note-information-personnel.md](note-information-personnel.md) | Note remise à tout le personnel avant la mise en service | La direction et le DPO ; avis des instances représentatives selon les règles de l'établissement |
| [clauses-sous-traitance.md](clauses-sous-traitance.md) | Clauses à intégrer au contrat entre l'établissement et l'éditeur | Les services juridiques des deux parties |

Les passages entre crochets `[…]` sont à compléter. Les choix techniques décrits (pseudonymisation,
hébergement, conservation, journal) sont ceux du logiciel livré : `docs/07-securite-conformite.md`
fait foi.

## Points à trancher avant le pilote

1. **Formalité auprès de la Commission de protection des données personnelles (CDP)** :
   déclaration ou demande d'autorisation pour un traitement portant sur des métadonnées d'accès
   à des données de santé et sur le contrôle de l'activité du personnel. À déterminer avec la CDP.
2. **Base légale** du traitement pour l'établissement (obligation de sécurité des données de
   santé, intérêt légitime, mission de service public…).
3. **Rôle de l'éditeur** : sous-traitant (hébergement ou maintenance avec accès possible aux
   données) ou simple fournisseur de logiciel (installation et exploitation entièrement par
   l'établissement, sans accès de l'éditeur). Les clauses de sous-traitance ne s'appliquent que
   dans le premier cas.
4. **Licence du logiciel** : le `README.md` du dépôt annonce un code propriétaire, alors que le
   fichier `LICENSE` est la GPL-3.0 et que le dépôt est public. Les conditions d'utilisation
   accordées à l'établissement (et la clause « Propriété et licence » des clauses de
   sous-traitance) dépendent de ce choix, qui reste à faire par le porteur du projet.
