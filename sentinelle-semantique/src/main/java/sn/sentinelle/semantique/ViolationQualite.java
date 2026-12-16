package sn.sentinelle.semantique;

/**
 * Une entrée du rapport de validation SHACL de qualité des données.
 *
 * @param noeud nœud en défaut (IRI ou identifiant de nœud anonyme)
 * @param chemin chemin SHACL concerné, ou {@code null} pour une contrainte de nœud
 * @param message message de la forme
 * @param severite sévérité déclarée par la forme
 */
public record ViolationQualite(String noeud, String chemin, String message, Severite severite) {

  /** Sévérités SHACL ({@code sh:Violation}, {@code sh:Warning}, {@code sh:Info}). */
  public enum Severite {
    VIOLATION,
    AVERTISSEMENT,
    INFO
  }
}
