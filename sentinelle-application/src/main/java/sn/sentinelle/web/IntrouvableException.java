package sn.sentinelle.web;

/** Ressource absente ou non visible : {@code 404} (docs/06, ne pas révéler l'existence). */
public class IntrouvableException extends RuntimeException {

  public IntrouvableException(String message) {
    super(message);
  }
}
