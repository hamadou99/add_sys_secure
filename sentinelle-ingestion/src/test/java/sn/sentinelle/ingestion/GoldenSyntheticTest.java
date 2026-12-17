package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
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
 * L4.4 en CI : jeu synthétique réduit {@code data/synthetique/mini} ({@code
 * tools/generer_jeu_synthetique.py}, commande dans {@code generation.txt}), ingéré en Java fichier
 * par fichier, règles puis détections avec les paramètres par défaut. Les alertes sont exactement
 * la vérité terrain {@code attendu.csv} : rappel 100 %, aucune alerte hors vérité terrain. L'oracle
 * Python vérifie le même jeu et qu'il est à jour.
 */
class GoldenSyntheticTest {

  static final Path JEU = Path.of("..", "data", "synthetique", "mini");

  /** Paramètres par défaut (seuil 50, joursInactivite 90) à la date de référence du générateur. */
  static final Map<String, RDFNode> PARAMETRES =
      Map.of(
          "seuil", ResourceFactory.createTypedLiteral("50", XSDDatatype.XSDinteger),
          "dateReference",
              ResourceFactory.createTypedLiteral("2026-12-01T00:00:00Z", XSDDatatype.XSDdateTime),
          "dateLimite",
              ResourceFactory.createTypedLiteral("2026-09-02T00:00:00Z", XSDDatatype.XSDdateTime));

  private static ActifsSemantiques actifs;
  private static Model modele;
  private static JeuPivot.Ingestion ingestion;

  @BeforeAll
  static void preparer() {
    actifs = ActifsSemantiques.charger();
    ingestion = JeuPivot.ingerer(JEU);
    modele = actifs.modeleExecution(ingestion.faits());
    new MoteurRegles(actifs).appliquer(modele);
  }

  static Map<String, Set<String>> attendu() throws IOException {
    Map<String, Set<String>> attendu = new TreeMap<>();
    for (String ligne : Files.readAllLines(JEU.resolve("attendu.csv"), StandardCharsets.UTF_8)) {
      String[] champs = ligne.split(";");
      if (!champs[0].equals("code")) {
        attendu.computeIfAbsent(champs[0], c -> new TreeSet<>()).add(champs[1]);
      }
    }
    return attendu;
  }

  @Test
  @DisplayName("Jeu synthétique réduit : tous les fichiers sont importés sans rejet")
  void importeSansRejet() {
    assertThat(ingestion.resultats()).hasSize(TypeFichier.values().length);
    ingestion
        .resultats()
        .forEach(
            (type, r) -> {
              assertThat(r.statut()).as(type.name()).isEqualTo(StatutIngestion.IMPORTE);
              assertThat(r.nbRejets()).as(type.name()).isZero();
            });
  }

  @Test
  @DisplayName("L4.4 chaque anomalie injectée est détectée, et rien d'autre (15 codes)")
  void alertesEgalesALaVeriteTerrain() throws IOException {
    Map<String, Set<String>> attendu = attendu();
    assertThat(attendu.keySet()).isEqualTo(actifs.detections().keySet());
    MoteurDetection moteur = new MoteurDetection();
    for (DefinitionDetection detection : actifs.detections().values()) {
      Set<String> sujets = new TreeSet<>();
      moteur
          .executer(detection, modele, PARAMETRES)
          .forEach(r -> sujets.add(r.sujet().substring(r.sujet().lastIndexOf('/') + 1)));
      assertThat(sujets)
          .as("sujets de %s", detection.code())
          .isEqualTo(attendu.get(detection.code()));
    }
  }

  @Test
  @DisplayName("EF-ING-06 le jeu synthétique réduit est conforme aux formes SHACL de qualité")
  void qualiteConforme() {
    assertThat(new ValidateurQualite(actifs).valider(modele)).isEmpty();
  }
}
