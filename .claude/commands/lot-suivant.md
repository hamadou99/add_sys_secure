Lis `ETAT.md` et identifie la prochaine tâche non cochée du lot en cours dans `docs/08-plan-implementation.md`.

1. Résume en trois lignes la tâche, son critère d'acceptation et les documents à relire (cite-les).
2. Écris d'abord le test qui matérialise le critère, vérifie qu'il échoue.
3. Implémente le minimum pour le faire passer, en respectant `CLAUDE.md` §3 et §5.
4. Lance `python tools/verifier_reference.py` puis `./mvnw -q verify`.
5. Mets à jour `ETAT.md` (case, décisions, écarts) et propose un message de commit Conventional Commits citant l'identifiant de la tâche.

Arrête-toi après une tâche et attends la validation avant la suivante, sauf si l'utilisateur a demandé d'enchaîner : $ARGUMENTS
