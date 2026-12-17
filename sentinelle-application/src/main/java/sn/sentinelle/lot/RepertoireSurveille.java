package sn.sentinelle.lot;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.IntrouvableException;

/**
 * Répertoire surveillé facultatif (L3.4, EF-ING-01), actif si {@code sentinelle.ingestion.depot}
 * est défini. Un fichier déposé dans {@code {depot}/{etab}/} est importé comme par l'API ; son type
 * vient de son nom ({@link TypeLot#depuisNomFichier}). Les fichiers d'un même passage sont importés
 * dans l'ordre de dépôt imposé par les références, puis déplacés dans {@code traites/} (ou {@code
 * ignores/} si le type est inconnu, l'établissement absent ou le fichier déjà importé).
 */
@Component
@ConditionalOnProperty(prefix = "sentinelle.ingestion", name = "depot")
public class RepertoireSurveille {

  static final String TRAITES = "traites";
  static final String IGNORES = "ignores";
  static final String DEPOSE_PAR = "repertoire-surveille";

  private static final Logger LOG = LoggerFactory.getLogger(RepertoireSurveille.class);

  private final IngestionService ingestion;
  private final Path depot;

  public RepertoireSurveille(IngestionService ingestion, SentinelleProperties proprietes) {
    this.ingestion = ingestion;
    this.depot = proprietes.ingestion().depot();
  }

  @Scheduled(fixedDelayString = "${sentinelle.ingestion.intervalle-depot-ms:30000}")
  public void examiner() {
    if (!Files.isDirectory(depot)) {
      return;
    }
    try (Stream<Path> etabs = Files.list(depot)) {
      for (Path repertoire : etabs.filter(Files::isDirectory).sorted().toList()) {
        examiner(repertoire);
      }
    } catch (IOException e) {
      LOG.warn("Cannot scan drop directory {}", depot, e);
    }
  }

  private void examiner(Path repertoire) throws IOException {
    String etab = repertoire.getFileName().toString();
    List<Path> fichiers;
    try (Stream<Path> contenu = Files.list(repertoire)) {
      fichiers =
          contenu
              .filter(Files::isRegularFile)
              .filter(f -> !f.getFileName().toString().startsWith("."))
              .sorted(Comparator.comparing(RepertoireSurveille::rang).thenComparing(Path::toString))
              .toList();
    }
    for (Path fichier : fichiers) {
      String nom = fichier.getFileName().toString();
      Optional<TypeLot> type = TypeLot.depuisNomFichier(nom);
      if (type.isEmpty()) {
        LOG.warn("Drop directory: unknown file type {}", nom);
        ranger(fichier, IGNORES);
        continue;
      }
      try (InputStream flux = Files.newInputStream(fichier)) {
        ingestion.deposer(etab, type.get(), nom, flux, DEPOSE_PAR);
      } catch (IntrouvableException | ConflitException e) {
        LOG.warn("Drop directory: {} ignored ({})", nom, e.getMessage());
        ranger(fichier, IGNORES);
        continue;
      }
      ranger(fichier, TRAITES);
    }
  }

  private static int rang(Path fichier) {
    return TypeLot.depuisNomFichier(fichier.getFileName().toString())
        .map(t -> t.pivot().ordinal())
        .orElse(Integer.MAX_VALUE);
  }

  private static void ranger(Path fichier, String sousRepertoire) throws IOException {
    Path cible = fichier.resolveSibling(sousRepertoire);
    Files.createDirectories(cible);
    Files.move(fichier, cible.resolve(fichier.getFileName()), StandardCopyOption.REPLACE_EXISTING);
  }
}
