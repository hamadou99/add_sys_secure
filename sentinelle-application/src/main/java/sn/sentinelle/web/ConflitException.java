package sn.sentinelle.web;

/** Conflit d'état : doublon, exécution déjà en cours, version périmée ({@code 409}). */
public class ConflitException extends RuntimeException {

  public ConflitException(String message) {
    super(message);
  }
}
