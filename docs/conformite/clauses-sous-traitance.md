# Clauses de sous-traitance des données — modèle

> Modèle à faire relire par les services juridiques des deux parties. À utiliser seulement si
> l'éditeur héberge Sentinelle ou peut accéder aux données (maintenance, assistance). Si
> l'établissement installe et exploite seul le logiciel, sans accès de l'éditeur, ces clauses
> sont remplacées par un contrat de licence et de support. Voir [README.md](README.md).

Entre **[établissement]**, responsable du traitement (« l'Établissement »), et **[éditeur]**,
sous-traitant (« le Prestataire »), en complément du contrat [référence].

**1. Objet.** Le Prestataire traite, pour le compte de l'Établissement et sur ses seules
instructions écrites, les données décrites à l'annexe 1 (reprise de l'AIPD, section 1), pour
[hébergement / maintenance / assistance] du logiciel Sentinelle. Il s'interdit tout traitement
pour son propre compte, notamment l'entraînement de modèles, les statistiques commerciales ou la
revente.

**2. Localisation.** Les données et leurs sauvegardes restent au Sénégal, sur [l'infrastructure
de l'Établissement / le centre de données désigné]. Aucun accès depuis l'étranger, y compris pour
l'assistance, sans accord écrit préalable de l'Établissement et formalités auprès de la CDP.

**3. Confidentialité.** Les personnes du Prestataire autorisées à accéder aux données sont
nommément désignées à l'annexe 2, soumises à une obligation de confidentialité et formées. Toute
intervention se fait par un compte nominatif, avec l'accord préalable de l'Établissement pour
chaque intervention, et est tracée (journal de l'outil, bastion de l'Établissement).

**4. Sécurité.** Le Prestataire maintient au minimum les mesures décrites dans
`docs/07-securite-conformite.md` de la version livrée : authentification forte, cloisonnement par
rôle et par établissement, journal chaîné, chiffrement des flux et des disques, pseudonymisation
des patients, sauvegardes quotidiennes et restauration testée. Il informe l'Établissement de
toute vulnérabilité affectant le logiciel et livre les correctifs sous [délai].

**5. Violation de données.** Le Prestataire notifie à l'Établissement toute violation de données
dans un délai maximal de [24] heures après en avoir pris connaissance, avec les informations
utiles à la notification éventuelle à la CDP et aux personnes concernées.

**6. Sous-traitants ultérieurs.** Interdits sans autorisation écrite préalable de l'Établissement ;
le cas échéant, mêmes obligations par contrat.

**7. Assistance.** Le Prestataire aide l'Établissement à répondre aux demandes d'exercice des
droits, à réaliser et mettre à jour l'AIPD, et lors des contrôles de la CDP.

**8. Audit.** L'Établissement peut auditer le respect de ces clauses, sur pièces ou sur place,
[une fois par an et après tout incident], avec un préavis de [15] jours.

**9. Fin du contrat.** Au choix de l'Établissement, le Prestataire restitue les données (format
pivot CSV, sauvegardes PostgreSQL et N-Quads) puis détruit toutes les copies, y compris les
sauvegardes, dans un délai de [30] jours, et en remet une attestation. Les clés (clé maître,
clés de pseudonymisation) restent la propriété exclusive de l'Établissement.

**10. Propriété et licence.** [À rédiger avec le juriste. Le logiciel est propriétaire, tous
droits réservés (fichier `LICENSE` du dépôt) : préciser le droit d'utilisation concédé à
l'Établissement — voir le README de ce répertoire, point 4.]

**11. Droit applicable.** Droit sénégalais, notamment la loi n° 2008-12 du 25 janvier 2008 sur la
protection des données à caractère personnel et ses textes d'application [références à vérifier].

Annexe 1 : description du traitement. Annexe 2 : personnes habilitées du Prestataire.
Annexe 3 : mesures de sécurité (version du logiciel, date).
