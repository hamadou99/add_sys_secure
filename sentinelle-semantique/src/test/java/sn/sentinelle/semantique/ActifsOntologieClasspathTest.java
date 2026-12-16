package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** L0.2 : les actifs de {@code ontology/} sont copiés tels quels dans le classpath. */
class ActifsOntologieClasspathTest {

  private static final String RACINE = "sentinelle/ontology/";

  @Test
  void laTBoxEstDansLeClasspath() {
    assertThat(ressource("healthaccessonto.ttl")).isNotNull();
    assertThat(ressource("sentinelle-ext.ttl")).isNotNull();
  }

  @Test
  void chaqueFichierDOntologyEstCopieALIdentique() throws IOException, URISyntaxException {
    Path source = Path.of("..", "ontology").toAbsolutePath().normalize();
    URL racineClasspath = getClass().getClassLoader().getResource(RACINE);
    assertThat(racineClasspath).as("répertoire %s dans le classpath", RACINE).isNotNull();
    Path copie = Path.of(racineClasspath.toURI());

    List<Path> fichiersSource;
    try (Stream<Path> flux = Files.walk(source)) {
      fichiersSource = flux.filter(Files::isRegularFile).map(source::relativize).toList();
    }
    assertThat(fichiersSource).isNotEmpty();

    for (Path relatif : fichiersSource) {
      Path cible = copie.resolve(relatif);
      assertThat(cible).as("copie de ontology/%s", relatif).exists();
      assertThat(Files.mismatch(source.resolve(relatif), cible))
          .as("contenu de ontology/%s", relatif)
          .isEqualTo(-1L);
    }
  }

  @Test
  void lesQuinzeDetectionsSontPresentes() throws IOException, URISyntaxException {
    Path detections = Path.of(ressource("detections").toURI());
    try (Stream<Path> flux = Files.list(detections)) {
      assertThat(flux.filter(p -> p.toString().endsWith(".rq"))).hasSize(15);
    }
  }

  @Test
  void lesActifsNeSontPasDupliquesDansLesSourcesDuModule() {
    assertThat(Path.of("src", "main", "resources", "sentinelle", "ontology")).doesNotExist();
  }

  private URL ressource(String chemin) {
    return getClass().getClassLoader().getResource(RACINE + chemin);
  }
}
