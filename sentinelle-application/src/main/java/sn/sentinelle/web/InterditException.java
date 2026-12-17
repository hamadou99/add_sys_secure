package sn.sentinelle.web;

/** Rôle insuffisant pour l'action demandée : {@code 403} (docs/06). */
public class InterditException extends RuntimeException {

  public InterditException(String message) {
    super(message);
  }
}
