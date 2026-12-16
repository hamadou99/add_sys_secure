package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * L1.8 : jeu doré « cours » sur le moteur seul. Résultats identiques à l'oracle {@code
 * tools/verifier_reference.py} (qui fait foi) et à {@code docs/05-catalogue-detections.md} §5.
 */
class GoldenDatasetTest {

  /** Copie exacte de {@code JEUX["cours"]["attendu"]} dans l'oracle Python. */
  static final Map<String, Set<String>> ATTENDU =
      Map.ofEntries(
          Map.entry("A01", Set.of("da_08")),
          Map.entry("A02", Set.of("da_07")),
          Map.entry("A03", Set.of("da_06", "da_07")),
          Map.entry("A04", Set.of("da_09")),
          Map.entry("A05", Set.of()),
          Map.entry("A06", Set.of()),
          Map.entry("A07", Set.of("da_10")),
          Map.entry("A08", Set.of()),
          Map.entry("B01", Set.of("cpt_blanc")),
          Map.entry("B02", Set.of("cpt_root_dpi", "cpt_svc_backup")),
          Map.entry("B03", Set.of("adm_weber")),
          Map.entry("B04", Set.of("ses_03")),
          Map.entry("B05", Set.of("ses_02")),
          Map.entry("B06", Set.of("ses_02")),
          Map.entry("B07", Set.of()));

  private static Model modele;

  @BeforeAll
  static void preparer() {
    modele = JeuCours.prepare();
  }

  @Test
  void lesReglesR1EtR2ProduisentSeptTraiteEtSeptPeutLire() {
    assertThat(paires("traite")).isEqualTo(7);
    assertThat(paires("peutLire")).isEqualTo(7);
  }

  @Test
  void chaqueDetectionProduitExactementLesSujetsDeLOracle() {
    ActifsSemantiques actifs = JeuCours.actifs();
    assertThat(actifs.detections().keySet()).isEqualTo(ATTENDU.keySet());
    MoteurDetection moteur = new MoteurDetection();
    for (DefinitionDetection detection : actifs.detections().values()) {
      Set<String> sujets =
          moteur.executer(detection, modele, JeuCours.PARAMETRES).stream()
              .map(r -> r.sujet().replace(JeuCours.PREFIXE, ""))
              .collect(Collectors.toSet());
      assertThat(sujets)
          .as("sujets de %s", detection.code())
          .isEqualTo(ATTENDU.get(detection.code()));
    }
  }

  @Test
  void laSessionAutoApprouveeDureTroisCentTrenteMinutes() {
    Statement duree =
        modele
            .getResource(JeuCours.PREFIXE + "ses_02")
            .getProperty(DureeSessionEnricher.DUREE_EFFECTIVE_MINUTES);
    assertThat(duree.getInt()).isEqualTo(330);
  }

  private static long paires(String propriete) {
    return modele
        .listStatements(
            null,
            ResourceFactory.createProperty(JeuCours.HAO, propriete),
            (org.apache.jena.rdf.model.RDFNode) null)
        .toList()
        .stream()
        .map(s -> s.getSubject() + " " + s.getObject())
        .distinct()
        .count();
  }
}
