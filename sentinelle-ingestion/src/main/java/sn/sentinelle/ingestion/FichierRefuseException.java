package sn.sentinelle.ingestion;

/** Le fichier entier est refusé (en-têtes, encodage, colonne de nom de patient…). */
public class FichierRefuseException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public FichierRefuseException(String motif) {
    super(motif);
  }

  public FichierRefuseException(String motif, Throwable cause) {
    super(motif, cause);
  }

  /** Motif en français, destiné au rapport du lot. */
  public String motif() {
    return getMessage();
  }
}
