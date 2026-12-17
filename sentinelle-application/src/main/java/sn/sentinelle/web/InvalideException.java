package sn.sentinelle.web;

/** Données refusées par une règle métier ({@code 422}). */
public class InvalideException extends RuntimeException {

  public InvalideException(String message) {
    super(message);
  }
}
