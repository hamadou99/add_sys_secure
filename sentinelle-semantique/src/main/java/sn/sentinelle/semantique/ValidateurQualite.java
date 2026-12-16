package sn.sentinelle.semantique;

import java.util.ArrayList;
import java.util.List;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.shacl.ShaclValidator;
import org.apache.jena.shacl.Shapes;
import org.apache.jena.shacl.ValidationReport;
import org.apache.jena.shacl.validation.ReportEntry;
import org.apache.jena.shacl.vocabulary.SHACL;

/**
 * Validation SHACL de qualité des données (L1.6). Une violation signale une donnée source
 * incomplète ou incohérente, pas un comportement suspect (voir {@code
 * shapes/sentinelle-shapes.ttl}).
 */
public final class ValidateurQualite {

  private final Shapes formes;

  /**
   * Validateur sur les formes de qualité des actifs ({@value ActifsSemantiques#FORMES_QUALITE}).
   */
  public ValidateurQualite(ActifsSemantiques actifs) {
    this(actifs.formesQualite());
  }

  /** Validateur sur des formes données. */
  public ValidateurQualite(Model formes) {
    this.formes = Shapes.parse(formes.getGraph());
  }

  /**
   * Valide les données.
   *
   * @param donnees données à valider ; pour {@code sh:class}, les types inférés doivent être
   *     présents (TBox ∪ faits après règles)
   * @return les entrées du rapport ; vide si les données sont conformes
   */
  public List<ViolationQualite> valider(Model donnees) {
    ValidationReport rapport = ShaclValidator.get().validate(formes, donnees.getGraph());
    List<ViolationQualite> violations = new ArrayList<>();
    for (ReportEntry entree : rapport.getEntries()) {
      violations.add(
          new ViolationQualite(
              texte(entree.focusNode()),
              entree.resultPath() == null ? null : entree.resultPath().toString(),
              entree.message(),
              severite(entree.severity().level())));
    }
    return List.copyOf(violations);
  }

  private static String texte(Node noeud) {
    return noeud.isURI() ? noeud.getURI() : noeud.toString();
  }

  static ViolationQualite.Severite severite(Node niveau) {
    if (SHACL.Warning.equals(niveau)) {
      return ViolationQualite.Severite.AVERTISSEMENT;
    }
    if (SHACL.Info.equals(niveau)) {
      return ViolationQualite.Severite.INFO;
    }
    return ViolationQualite.Severite.VIOLATION;
  }
}
