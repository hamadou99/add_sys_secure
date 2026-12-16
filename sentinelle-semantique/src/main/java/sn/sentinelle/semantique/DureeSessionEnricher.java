package sn.sentinelle.semantique;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;

/**
 * Calcule {@code hao:dureeEffectiveMinutes} = fin − début (minutes entières, arrondi inférieur) des
 * sessions à privilèges (EF-ING-05, détection B06). Le calcul est fait en Java parce que la formule
 * SPARQL jour/heure/minute du cours est fausse quand une session change de mois (docs/05 §4). Une
 * session est un sujet qui porte {@code hao:viaCompte}, {@code prov:startedAtTime} et {@code
 * prov:endedAtTime} ; une valeur déjà présente est remplacée (propriété fonctionnelle).
 */
public final class DureeSessionEnricher {

  static final String HAO = "https://example.org/healthaccessonto#";
  static final String PROV = "http://www.w3.org/ns/prov#";

  public static final Property VIA_COMPTE = ResourceFactory.createProperty(HAO, "viaCompte");
  public static final Property DUREE_EFFECTIVE_MINUTES =
      ResourceFactory.createProperty(HAO, "dureeEffectiveMinutes");
  public static final Property STARTED_AT_TIME =
      ResourceFactory.createProperty(PROV, "startedAtTime");
  public static final Property ENDED_AT_TIME = ResourceFactory.createProperty(PROV, "endedAtTime");

  private DureeSessionEnricher() {}

  /**
   * Ajoute la durée effective de chaque session terminée du modèle, modifié en place.
   *
   * @return le nombre de sessions enrichies
   */
  public static int enrichir(Model modele) {
    List<Resource> sessions =
        modele
            .listResourcesWithProperty(ENDED_AT_TIME)
            .filterKeep(s -> s.hasProperty(VIA_COMPTE))
            .toList();
    int enrichies = 0;
    for (Resource session : sessions) {
      Statement debut = session.getProperty(STARTED_AT_TIME);
      if (debut == null) {
        continue;
      }
      Instant t0 = MoteurDetection.instant("Session " + session, debut.getObject());
      Instant t1 =
          MoteurDetection.instant(
              "Session " + session, session.getProperty(ENDED_AT_TIME).getObject());
      long minutes = Math.floorDiv(Duration.between(t0, t1).toSeconds(), 60);
      session.removeAll(DUREE_EFFECTIVE_MINUTES);
      session.addProperty(
          DUREE_EFFECTIVE_MINUTES,
          modele.createTypedLiteral(Long.toString(minutes), XSDDatatype.XSDinteger));
      enrichies++;
    }
    return enrichies;
  }
}
