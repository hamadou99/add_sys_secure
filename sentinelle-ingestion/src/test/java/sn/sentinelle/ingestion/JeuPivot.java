package sn.sentinelle.ingestion;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import org.apache.jena.rdf.model.Model;
import sn.sentinelle.semantique.MagasinFaits;

/**
 * Ingestion du jeu pivot {@code data/samples/pivot}, fichier par fichier, dans l'ordre de dépôt.
 */
final class JeuPivot {

  static final Path ECHANTILLON = Path.of("..", "data", "samples", "pivot");
  static final String ETAB = "demo";
  static final IriPivot IRI = IriPivot.pour(IriPivot.RACINE_PAR_DEFAUT, ETAB);
  static final byte[] CLE =
      HexFormat.of().parseHex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f");

  private JeuPivot() {}

  static Pseudonymiseur pseudonymiseur() {
    return new Pseudonymiseur(CLE);
  }

  /** Résultat de l'ingestion de tout un jeu. */
  record Ingestion(Model faits, Map<TypeFichier, ResultatIngestion> resultats) {}

  static Ingestion ingerer(Path jeu) {
    IngesteurPivot ingesteur = new IngesteurPivot(pseudonymiseur());
    Map<TypeFichier, ResultatIngestion> resultats = new EnumMap<>(TypeFichier.class);
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      for (TypeFichier type : TypeFichier.values()) {
        Path fichier = jeu.resolve(type.chemin());
        if (!Files.exists(fichier)) {
          continue;
        }
        ContexteIngestion contexte = new ContexteIngestion(IRI, magasin.copier(ETAB));
        ResultatIngestion r;
        try (InputStream flux = Files.newInputStream(fichier)) {
          r = ingesteur.ingerer(type, flux, contexte);
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
        IngesteurPivot.stocker(r, magasin, ETAB);
        resultats.put(type, r);
      }
      return new Ingestion(magasin.copier(ETAB), resultats);
    }
  }

  static InputStream flux(String contenu) {
    return new java.io.ByteArrayInputStream(contenu.getBytes(StandardCharsets.UTF_8));
  }
}
