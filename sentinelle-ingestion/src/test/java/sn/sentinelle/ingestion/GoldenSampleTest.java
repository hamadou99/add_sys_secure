package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.ResourceFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.MoteurDetection;
import sn.sentinelle.semantique.MoteurRegles;
import sn.sentinelle.semantique.ValidateurQualite;

/**
 * L2.7 : jeu doré « échantillon » de bout en bout, pivot → RDF (ingestion Java fichier par fichier)
 * → règles → détections. Sujets attendus : {@code docs/05} §5 et {@code JEUX["echantillon"]} de
 * l'oracle {@code tools/verifier_reference.py}, qui fait foi.
 */
class GoldenSampleTest {

  /** Copie exacte de {@code JEUX["echantillon"]["attendu"]} dans l'oracle Python. */
  static final Map<String, Set<String>> ATTENDU =
      Map.ofEntries(
          Map.entry("A01", Set.of("acces/A-0005", "acces/A-0008", "acces/A-0011")),
          Map.entry("A02", Set.of("acces/A-0007")),
          Map.entry("A03", Set.of("acces/A-0006", "acces/A-0007")),
          Map.entry("A04", Set.of("acces/A-0009", "acces/A-0010")),
          Map.entry("A05", Set.of("acces/A-0011")),
          Map.entry("A06", Set.of("personne/P-INF-01")),
          Map.entry("A07", Set.of("acces/A-0008")),
          Map.entry("A08", Set.of("acces/A-0023")),
          Map.entry("B01", Set.of("compte/C-005")),
          Map.entry("B02", Set.of("compte/C-012", "compte/C-013")),
          Map.entry("B03", Set.of("personne/P-TEC-02")),
          Map.entry("B04", Set.of("session/S-003")),
          Map.entry("B05", Set.of("session/S-002")),
          Map.entry("B06", Set.of("session/S-002")),
          Map.entry("B07", Set.of("compte/C-009")));

  static final Map<String, RDFNode> PARAMETRES =
      Map.of(
          "seuil", ResourceFactory.createTypedLiteral("5", XSDDatatype.XSDinteger),
          "dateReference",
              ResourceFactory.createTypedLiteral("2026-12-01T00:00:00Z", XSDDatatype.XSDdateTime),
          "dateLimite",
              ResourceFactory.createTypedLiteral("2026-09-02T00:00:00Z", XSDDatatype.XSDdateTime));

  private static ActifsSemantiques actifs;
  private static Model modele;

  @BeforeAll
  static void preparer() {
    actifs = ActifsSemantiques.charger();
    Model faits = JeuPivot.ingerer(JeuPivot.ECHANTILLON).faits();
    modele = actifs.modeleExecution(faits);
    new MoteurRegles(actifs).appliquer(modele);
  }

  @Test
  @DisplayName("Jeu « échantillon » : chaque détection produit exactement les sujets de l'oracle")
  void sujetsIdentiquesALOracle() {
    assertThat(actifs.detections().keySet()).isEqualTo(ATTENDU.keySet());
    MoteurDetection moteur = new MoteurDetection();
    for (DefinitionDetection detection : actifs.detections().values()) {
      Set<String> sujets =
          moteur.executer(detection, modele, PARAMETRES).stream()
              .map(r -> r.sujet().replace(JeuPivot.IRI.base(), ""))
              .collect(Collectors.toSet());
      assertThat(sujets)
          .as("sujets de %s", detection.code())
          .isEqualTo(ATTENDU.get(detection.code()));
    }
  }

  @Test
  @DisplayName("EF-ING-06 le jeu « échantillon » est conforme aux formes SHACL de qualité")
  void qualiteConforme() {
    assertThat(new ValidateurQualite(actifs).valider(modele)).isEmpty();
  }

  @Test
  @DisplayName("EF-ING-05 la session à cheval sur deux mois dure 330 minutes")
  void dureeSessionCalculeeEnJava() {
    assertThat(
            modele
                .getResource(JeuPivot.IRI.iri("session", "S-002"))
                .getProperty(
                    ResourceFactory.createProperty(
                        "https://example.org/healthaccessonto#dureeEffectiveMinutes"))
                .getInt())
        .isEqualTo(330);
  }
}
