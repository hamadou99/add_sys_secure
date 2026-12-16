Ajoute une détection au catalogue en suivant `docs/05-catalogue-detections.md` §6. Description de la détection : $ARGUMENTS

1. Propose le code (prochain libre du volet), le libellé, la gravité, le sujet et les paramètres ; attends la validation.
2. Écris le fichier `.rq` selon le contrat (§2).
3. Ajoute au moins un cas positif et un cas négatif dans `data/samples/pivot`, sans casser les attendus existants.
4. Mets à jour l'oracle, le catalogue (§3 et §5) et les tests Java dorés.
5. Vérifie : oracle conforme, `./mvnw -q verify` vert.
