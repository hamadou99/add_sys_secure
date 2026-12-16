package sn.sentinelle.semantique;

/** Erreur du moteur sémantique : actif illisible ou invalide, résultat hors contrat. */
public class SemantiqueException extends RuntimeException {

  public SemantiqueException(String message) {
    super(message);
  }

  public SemantiqueException(String message, Throwable cause) {
    super(message, cause);
  }
}
