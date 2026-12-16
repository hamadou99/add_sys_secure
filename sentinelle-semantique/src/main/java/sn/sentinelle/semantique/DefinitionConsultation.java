package sn.sentinelle.semantique;

import java.util.Set;

/**
 * Une consultation chargée depuis {@code ontology/consultations/} (lecture seule, pas d'alerte).
 *
 * @param code code de la consultation (ex. {@code C01})
 * @param libelle texte de la première ligne après le code
 * @param fichier nom du fichier {@code .rq}
 * @param requete texte SPARQL
 * @param parametres variables que la requête attend du moteur ({@code patient}, {@code dossier})
 */
public record DefinitionConsultation(
    String code, String libelle, String fichier, String requete, Set<String> parametres) {

  public DefinitionConsultation {
    parametres = Set.copyOf(parametres);
  }
}
