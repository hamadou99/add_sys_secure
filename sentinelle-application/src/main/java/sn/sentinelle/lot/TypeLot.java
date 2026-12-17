package sn.sentinelle.lot;

import java.util.Optional;
import sn.sentinelle.ingestion.TypeFichier;

/**
 * Types de fichiers acceptés au dépôt ({@code TypeFichier} de l'API) : les douze fichiers pivot,
 * plus {@code FHIR_AUDITEVENT}, converti en {@code ACCES} (EF-ING-02).
 */
public enum TypeLot {
  SERVICES,
  CATEGORIES,
  ROLES,
  ROLES_INCOMPATIBLES,
  POLITIQUES,
  SYSTEMES,
  PERSONNES,
  COMPTES,
  PATIENTS,
  RELATIONS_SOIN,
  ACCES,
  SESSIONS,
  FHIR_AUDITEVENT;

  /** Fichier pivot traité : {@code ACCES} pour un lot FHIR. */
  public TypeFichier pivot() {
    return this == FHIR_AUDITEVENT ? TypeFichier.ACCES : TypeFichier.valueOf(name());
  }

  /**
   * Type déduit du nom d'un fichier du répertoire surveillé : nom pivot ({@code acces.csv}, {@code
   * services.csv}…) ou extension {@code .json} / {@code .ndjson} pour FHIR.
   */
  public static Optional<TypeLot> depuisNomFichier(String nom) {
    String bas = nom.toLowerCase(java.util.Locale.ROOT);
    if (bas.endsWith(".json") || bas.endsWith(".ndjson")) {
      return Optional.of(FHIR_AUDITEVENT);
    }
    for (TypeFichier type : TypeFichier.values()) {
      String chemin = type.chemin();
      if (bas.equals(chemin.substring(chemin.lastIndexOf('/') + 1))) {
        return Optional.of(valueOf(type.name()));
      }
    }
    return Optional.empty();
  }
}
