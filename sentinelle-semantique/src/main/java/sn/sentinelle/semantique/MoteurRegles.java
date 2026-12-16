package sn.sentinelle.semantique;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.update.UpdateAction;

/**
 * Applique les règles {@code ontology/rules/*.ru} (SPARQL Update, profil OWL 2 RL) sur un modèle,
 * dans l'ordre alphabétique des fichiers (L1.3). Pas de raisonneur OWL DL (ADR-001).
 */
public final class MoteurRegles {

  private final List<RegleInference> regles;

  public MoteurRegles(ActifsSemantiques actifs) {
    this.regles = actifs.regles();
  }

  /**
   * Applique chaque fichier de règles sur le modèle, qui est modifié en place.
   *
   * @param modele modèle d'exécution (TBox ∪ faits, voir {@link ActifsSemantiques#modeleExecution})
   * @return un bilan par fichier, dans l'ordre d'exécution
   */
  public List<ResultatRegle> appliquer(Model modele) {
    List<ResultatRegle> bilan = new ArrayList<>(regles.size());
    for (RegleInference regle : regles) {
      long avant = modele.size();
      long debut = System.nanoTime();
      try {
        UpdateAction.parseExecute(regle.texte(), modele);
      } catch (RuntimeException e) {
        throw new SemantiqueException("Échec des règles " + regle.fichier(), e);
      }
      Duration duree = Duration.ofNanos(System.nanoTime() - debut);
      bilan.add(new ResultatRegle(regle.fichier(), duree, modele.size() - avant));
    }
    return List.copyOf(bilan);
  }
}
