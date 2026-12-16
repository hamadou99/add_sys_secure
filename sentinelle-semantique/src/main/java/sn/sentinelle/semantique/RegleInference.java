package sn.sentinelle.semantique;

/**
 * Un fichier de règles SPARQL Update de {@code ontology/rules/}.
 *
 * @param fichier nom du fichier {@code .ru}
 * @param texte contenu, tel que dans le fichier (vérifié syntaxiquement au chargement)
 */
public record RegleInference(String fichier, String texte) {}
