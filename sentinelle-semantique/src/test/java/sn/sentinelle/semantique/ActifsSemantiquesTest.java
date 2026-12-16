package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import org.apache.jena.rdf.model.ResourceFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** L1.1 : chargement des actifs depuis le classpath, échec si un actif est invalide. */
class ActifsSemantiquesTest {

  private static final Path SOURCE = Path.of("..", "ontology");

  @TempDir Path temp;

  @Test
  void chargeLaTBoxLesReglesLesDetectionsLesConsultationsEtLesFormes() {
    ActifsSemantiques actifs = JeuCours.actifs();

    assertThat(actifs.tbox().size()).isGreaterThan(100);
    assertThat(actifs.regles())
        .extracting(RegleInference::fichier)
        .containsExactly("00-inference.ru", "10-regles-metier.ru");
    assertThat(actifs.detections()).hasSize(15);
    assertThat(actifs.detections().keySet()).startsWith("A01").endsWith("B07");
    assertThat(actifs.consultations().keySet()).containsExactly("C01", "C02", "C03", "C04", "C05");
    assertThat(actifs.formes().keySet())
        .containsExactly("healthaccessonto-shapes.ttl", "sentinelle-shapes.ttl");
    assertThat(actifs.formesQualite().size()).isPositive();
  }

  @Test
  void litLesMetadonneesDeLEnTeteDesDetections() throws IOException {
    ActifsSemantiques actifs = JeuCours.actifs();

    DefinitionDetection a01 = actifs.detection("A01");
    assertThat(a01.libelle()).isEqualTo("Accès hors relation de soin");
    assertThat(a01.gravite()).isEqualTo(Gravite.ELEVEE);
    assertThat(a01.fichier()).isEqualTo("A01-acces-hors-relation-soin.rq");
    assertThat(a01.parametres()).isEmpty();
    byte[] octets = Files.readAllBytes(SOURCE.resolve("detections").resolve(a01.fichier()));
    assertThat(a01.sha256()).isEqualTo(ActifsSemantiques.sha256(octets)).hasSize(64);
    assertThat(a01.requete()).isEqualTo(new String(octets, StandardCharsets.UTF_8));

    assertThat(actifs.detection("A05").gravite()).isEqualTo(Gravite.CRITIQUE);
    assertThat(actifs.detection("A06").parametres()).containsExactly("seuil");
    assertThat(actifs.detection("B01").parametres()).containsExactly("dateReference");
    assertThat(actifs.detection("B07").gravite()).isEqualTo(Gravite.FAIBLE);
    assertThat(actifs.detection("B07").parametres()).containsExactly("dateLimite");
    assertThat(actifs.detection("B02").libelle())
        .isEqualTo("Compte à privilèges actif sans propriétaire humain");

    assertThat(actifs.consultation("C01").parametres()).containsExactly("patient");
    assertThat(actifs.consultation("C05").parametres()).containsExactly("dossier");
    assertThat(actifs.consultation("C02").parametres()).isEmpty();
  }

  @Test
  void laTBoxEstEnLectureSeuleEtLeModeleDExecutionEnEstUneCopie() {
    ActifsSemantiques actifs = JeuCours.actifs();
    long taille = actifs.tbox().size();
    var triplet =
        ResourceFactory.createStatement(
            ResourceFactory.createResource("urn:x"),
            ResourceFactory.createProperty("urn:p"),
            ResourceFactory.createResource("urn:y"));

    assertThatThrownBy(() -> actifs.tbox().add(triplet)).isInstanceOf(RuntimeException.class);

    var modele = actifs.modeleExecution(JeuCours.faits());
    modele.add(triplet);
    assertThat(actifs.tbox().size()).isEqualTo(taille);
    assertThat(modele.size()).isGreaterThan(taille);
  }

  @Test
  void codeInconnu() {
    assertThatThrownBy(() -> JeuCours.actifs().detection("Z99"))
        .isInstanceOf(SemantiqueException.class);
    assertThatThrownBy(() -> JeuCours.actifs().consultation("Z99"))
        .isInstanceOf(SemantiqueException.class);
  }

  @Test
  void chargeDepuisUneArchiveJar() throws IOException {
    Path jar = temp.resolve("actifs.jar");
    try (JarOutputStream sortie = new JarOutputStream(Files.newOutputStream(jar));
        Stream<Path> fichiers = Files.walk(SOURCE)) {
      for (Path f : fichiers.sorted().toList()) {
        String relatif = SOURCE.relativize(f).toString().replace('\\', '/');
        String nom = "jar/ontology/" + relatif + (Files.isDirectory(f) ? "/" : "");
        if (relatif.isEmpty()) {
          continue;
        }
        sortie.putNextEntry(new JarEntry(nom));
        if (Files.isRegularFile(f)) {
          Files.copy(f, sortie);
        }
        sortie.closeEntry();
      }
    }
    try (URLClassLoader chargeur = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null)) {
      ActifsSemantiques actifs = ActifsSemantiques.charger(chargeur, "jar/ontology/");
      assertThat(actifs.detections()).hasSize(15);
      assertThat(actifs.regles()).hasSize(2);
    }
  }

  @Test
  void echoueSiUnCodeDeDetectionEstDuplique() throws IOException {
    Path racine = copie();
    Files.copy(
        racine.resolve("detections/A01-acces-hors-relation-soin.rq"),
        racine.resolve("detections/A01-doublon.rq"));
    assertEchec(racine, "dupliqué");
  }

  @Test
  void echoueSiLaGraviteEstAbsenteOuInconnue() throws IOException {
    Path racine = copie();
    remplacer(racine, "detections/A02-break-glass-non-justifie.rq", "# Gravité : ELEVEE.", "#");
    assertEchec(racine, "Ligne « # Gravité");

    racine = copie();
    remplacer(racine, "detections/B07-compte-inactif.rq", "FAIBLE", "BENIGNE");
    assertEchec(racine, "BENIGNE");
  }

  @Test
  void echoueSiLEnTeteNeCorrespondPasAuNomDeFichier() throws IOException {
    Path racine = copie();
    remplacer(racine, "detections/B07-compte-inactif.rq", "# B07 ", "# B08 ");
    assertEchec(racine, "différent du nom de fichier");

    racine = copie();
    remplacer(racine, "detections/B07-compte-inactif.rq", "# B07 ", "#B07");
    assertEchec(racine, "Première ligne");

    racine = copie();
    Files.move(
        racine.resolve("detections/B07-compte-inactif.rq"), racine.resolve("detections/b07.rq"));
    assertEchec(racine, "convention");
  }

  @Test
  void echoueSiUneRequeteEstInvalideOuHorsContrat() throws IOException {
    Path racine = copie();
    remplacer(racine, "detections/B07-compte-inactif.rq", "WHERE", "WHER");
    assertEchec(racine, "SPARQL invalide");

    racine = copie();
    remplacer(racine, "detections/B07-compte-inactif.rq", "?horodatage ?details", "?horodatage");
    assertEchec(racine, "?sujet et ?details");

    racine = copie();
    remplacer(racine, "consultations/C02-categories-lisibles-par-role.rq", "SELECT", "SELEC");
    assertEchec(racine, "consultations/C02");

    racine = copie();
    Files.copy(
        racine.resolve("consultations/C01-equipe-de-soin-patient.rq"),
        racine.resolve("consultations/C01-doublon.rq"));
    assertEchec(racine, "Code de consultation dupliqué");
  }

  @Test
  void echoueSiUneRegleOuUnFichierTurtleEstInvalide() throws IOException {
    Path racine = copie();
    Files.writeString(racine.resolve("rules/20-casse.ru"), "INSERT { ?s ?p } WHERE {");
    assertEchec(racine, "rules/20-casse.ru");

    racine = copie();
    Files.writeString(racine.resolve("sentinelle-ext.ttl"), "@prefix : <x> . : :");
    assertEchec(racine, "Turtle invalide");
  }

  @Test
  void echoueSiUnActifManque() throws IOException {
    Path racine = copie();
    Files.delete(racine.resolve("healthaccessonto.ttl"));
    assertEchec(racine, "introuvable");

    racine = copie();
    Files.delete(racine.resolve("shapes/sentinelle-shapes.ttl"));
    assertEchec(racine, "Formes de qualité absentes");

    racine = copie();
    vider(racine.resolve("rules"));
    assertEchec(racine, "Aucun fichier de règles");

    racine = copie();
    vider(racine.resolve("consultations"));
    Files.delete(racine.resolve("consultations"));
    assertEchec(racine, "Dossier introuvable");
  }

  private Path copie() throws IOException {
    Path racine = Files.createTempDirectory(temp, "actifs").resolve("sentinelle/ontology");
    try (Stream<Path> fichiers = Files.walk(SOURCE)) {
      for (Path f : fichiers.toList()) {
        Path cible = racine.resolve(SOURCE.relativize(f).toString());
        if (Files.isDirectory(f)) {
          Files.createDirectories(cible);
        } else {
          Files.copy(f, cible);
        }
      }
    }
    return racine;
  }

  private static void remplacer(Path racine, String fichier, String avant, String apres)
      throws IOException {
    Path f = racine.resolve(fichier);
    String texte = Files.readString(f);
    assertThat(texte).contains(avant);
    Files.writeString(f, texte.replace(avant, apres));
  }

  private static void vider(Path dossier) throws IOException {
    try (Stream<Path> fichiers = Files.list(dossier)) {
      for (Path f : fichiers.toList()) {
        Files.delete(f);
      }
    }
  }

  private static void assertEchec(Path racine, String message) throws IOException {
    Path classpath = racine.getParent().getParent();
    try (URLClassLoader chargeur =
        new URLClassLoader(new URL[] {classpath.toUri().toURL()}, null)) {
      assertThatThrownBy(() -> ActifsSemantiques.charger(chargeur, "sentinelle/ontology/"))
          .isInstanceOf(SemantiqueException.class)
          .hasMessageContaining(message);
    }
  }
}
