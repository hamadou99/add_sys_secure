Vérifie l'état du dépôt sans rien modifier :

1. `python tools/verifier_reference.py` : rapporte chaque ligne ERR.
2. `./mvnw -q verify` si `pom.xml` existe : rapporte les tests en échec avec leur cause probable.
3. Compare `ETAT.md` au code : une tâche cochée sans test correspondant est un écart.
4. Résume en une liste courte : ce qui est conforme, ce qui ne l'est pas, la prochaine action recommandée.
