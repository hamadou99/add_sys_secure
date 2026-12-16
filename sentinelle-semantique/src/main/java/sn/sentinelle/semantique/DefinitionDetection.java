package sn.sentinelle.semantique;

import java.util.Set;

/**
 * Une détection chargée depuis {@code ontology/detections/}.
 *
 * @param code code de la détection (ex. {@code A01}), clé unique
 * @param libelle texte de la première ligne après le code, jusqu'à {@code " ("}
 * @param gravite gravité déclarée dans l'en-tête
 * @param fichier nom du fichier {@code .rq}
 * @param requete texte SPARQL, tel que dans le fichier
 * @param sha256 empreinte SHA-256 (hexadécimal) du fichier, pour tracer la version exécutée
 * @param parametres paramètres liés par le moteur que la requête utilise ({@code seuil}, …)
 */
public record DefinitionDetection(
    String code,
    String libelle,
    Gravite gravite,
    String fichier,
    String requete,
    String sha256,
    Set<String> parametres) {

  public DefinitionDetection {
    parametres = Set.copyOf(parametres);
  }
}
