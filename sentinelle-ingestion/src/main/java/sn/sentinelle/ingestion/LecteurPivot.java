package sn.sentinelle.ingestion;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;

/**
 * Lecteur en flux d'un fichier pivot (L2.1) : UTF-8, séparateur « ; », première ligne = en-têtes
 * exacts du type de fichier, dans n'importe quel ordre. Le fichier entier est refusé ({@link
 * FichierRefuseException}) si une colonne évoque un nom de patient (EF-ING-07), si une colonne est
 * inconnue, manquante ou en double, ou si le contenu n'est pas de l'UTF-8 valide.
 */
public final class LecteurPivot {

  private static final CSVFormat FORMAT =
      CSVFormat.DEFAULT
          .builder()
          .setDelimiter(';')
          .setHeader()
          .setSkipHeaderRecord(true)
          .setDuplicateHeaderMode(DuplicateHeaderMode.ALLOW_ALL)
          .setAllowMissingColumnNames(true)
          .setIgnoreEmptyLines(true)
          .get();

  private LecteurPivot() {}

  /**
   * Ouvre le flux et vérifie l'en-tête. Le flux rendu doit être fermé (il ferme {@code entree}).
   *
   * @throws FichierRefuseException si l'en-tête est refusé ou si le contenu n'est pas lisible
   */
  public static Stream<LigneBrute> lire(TypeFichier type, InputStream entree) {
    CSVParser parseur;
    try {
      parseur = CSVParser.builder().setReader(lecteurUtf8(entree)).setFormat(FORMAT).get();
    } catch (IOException | UncheckedIOException e) {
      fermer(entree);
      throw illisible(e);
    }
    try {
      verifierEntetes(type, parseur.getHeaderNames());
    } catch (FichierRefuseException e) {
      fermer(parseur);
      throw e;
    }
    List<String> entetes = parseur.getHeaderNames();
    Iterator<CSVRecord> enregistrements = parseur.iterator();
    Iterator<LigneBrute> lignes =
        new Iterator<>() {
          @Override
          public boolean hasNext() {
            try {
              return enregistrements.hasNext();
            } catch (UncheckedIOException e) {
              throw illisible(e);
            }
          }

          @Override
          public LigneBrute next() {
            CSVRecord r;
            try {
              r = enregistrements.next();
            } catch (UncheckedIOException e) {
              throw illisible(e);
            }
            Map<String, String> valeurs = new LinkedHashMap<>();
            for (int i = 0; i < Math.min(entetes.size(), r.size()); i++) {
              valeurs.put(entetes.get(i), r.get(i));
            }
            return new LigneBrute(r.getRecordNumber() + 1, valeurs, r.size());
          }
        };
    return StreamSupport.stream(
            Spliterators.spliteratorUnknownSize(lignes, Spliterator.ORDERED | Spliterator.NONNULL),
            false)
        .onClose(() -> fermer(parseur));
  }

  /** Contrôle de l'en-tête seul (également utilisé par les tests). */
  static void verifierEntetes(TypeFichier type, List<String> entetes) {
    if (entetes.isEmpty() || entetes.stream().allMatch(String::isBlank)) {
      throw new FichierRefuseException("Fichier vide : la ligne d'en-têtes est absente.");
    }
    for (String colonne : entetes) {
      if (Pseudonymiseur.estColonneNomPatient(colonne)) {
        throw new FichierRefuseException(
            "Colonne interdite « "
                + colonne
                + " » : aucun nom de patient ne doit être transmis. Retirez la colonne et"
                + " déposez à nouveau le fichier.");
      }
    }
    Set<String> vues = new HashSet<>();
    for (String colonne : entetes) {
      if (!vues.add(colonne)) {
        throw new FichierRefuseException("Colonne en double : « " + colonne + " ».");
      }
      if (!type.colonnes().contains(colonne)) {
        throw new FichierRefuseException(
            "Colonne inconnue « "
                + colonne
                + " » pour "
                + type.chemin()
                + ". Colonnes attendues : "
                + String.join(";", type.colonnes())
                + ".");
      }
    }
    for (String colonne : type.colonnes()) {
      if (!vues.contains(colonne)) {
        throw new FichierRefuseException(
            "Colonne manquante « " + colonne + " » pour " + type.chemin() + ".");
      }
    }
  }

  private static Reader lecteurUtf8(InputStream entree) throws IOException {
    BufferedInputStream tampon = new BufferedInputStream(entree);
    tampon.mark(3);
    byte[] debut = tampon.readNBytes(3);
    boolean bom =
        debut.length == 3
            && (debut[0] & 0xFF) == 0xEF
            && (debut[1] & 0xFF) == 0xBB
            && (debut[2] & 0xFF) == 0xBF;
    if (!bom) {
      tampon.reset();
    }
    return new InputStreamReader(
        tampon,
        StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT));
  }

  private static FichierRefuseException illisible(Exception e) {
    Throwable cause = e instanceof UncheckedIOException u ? u.getCause() : e;
    if (cause instanceof CharacterCodingException) {
      return new FichierRefuseException(
          "Encodage invalide : le fichier doit être en UTF-8.", cause);
    }
    return new FichierRefuseException("Fichier illisible : " + cause.getMessage(), cause);
  }

  private static void fermer(AutoCloseable ressource) {
    try {
      ressource.close();
    } catch (Exception e) {
      // fermeture au mieux : rien à signaler au rapport du lot
    }
  }
}
