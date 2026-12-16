package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** L1.3 : application des règles, durée et triplets ajoutés par fichier. */
class MoteurReglesTest {

  @Test
  void appliqueLesReglesDansLOrdreEtCompteLesTripletsAjoutes() {
    ActifsSemantiques actifs = JeuCours.actifs();
    Model faits = JeuCours.faits();
    DureeSessionEnricher.enrichir(faits);
    Model modele = actifs.modeleExecution(faits);
    long avant = modele.size();

    List<ResultatRegle> bilan = new MoteurRegles(actifs).appliquer(modele);

    assertThat(bilan)
        .extracting(ResultatRegle::fichier)
        .containsExactly("00-inference.ru", "10-regles-metier.ru");
    assertThat(bilan).allSatisfy(r -> assertThat(r.triplesAjoutes()).isPositive());
    assertThat(bilan).allSatisfy(r -> assertThat(r.duree()).isPositive());
    assertThat(modele.size())
        .isEqualTo(avant + bilan.stream().mapToLong(ResultatRegle::triplesAjoutes).sum());
  }

  @Test
  void lesReglesSontIdempotentes() {
    Model modele = JeuCours.prepare();
    List<ResultatRegle> secondPassage = new MoteurRegles(JeuCours.actifs()).appliquer(modele);
    assertThat(secondPassage).allSatisfy(r -> assertThat(r.triplesAjoutes()).isZero());
  }

  @Test
  void uneRegleQuiEchoueALExecutionEstSignalee(@TempDir Path temp) throws Exception {
    Path racine = temp.resolve("sentinelle/ontology");
    for (String dossier : List.of("rules", "detections", "consultations", "shapes")) {
      Files.createDirectories(racine.resolve(dossier));
    }
    for (String f : ActifsSemantiques.FICHIERS_TBOX) {
      Files.copy(Path.of("..", "ontology", f), racine.resolve(f));
    }
    Files.copy(
        Path.of("..", "ontology", "shapes", ActifsSemantiques.FORMES_QUALITE),
        racine.resolve("shapes").resolve(ActifsSemantiques.FORMES_QUALITE));
    // Syntaxe valide, mais LOAD d'une ressource inexistante : échec à l'exécution.
    Files.writeString(racine.resolve("rules/00-charge.ru"), "LOAD <file:///inexistant.ttl>");

    try (URLClassLoader chargeur = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
      ActifsSemantiques actifs = ActifsSemantiques.charger(chargeur, "sentinelle/ontology/");
      MoteurRegles moteur = new MoteurRegles(actifs);
      assertThatThrownBy(() -> moteur.appliquer(ModelFactory.createDefaultModel()))
          .isInstanceOf(SemantiqueException.class)
          .hasMessageContaining("00-charge.ru");
    }
  }
}
