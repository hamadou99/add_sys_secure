package sn.sentinelle.ingestion;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Horodatage du pivot : ISO 8601 en UTC avec suffixe {@code Z} ({@code docs/04} §2). Le texte
 * d'origine est conservé tel quel pour le littéral RDF, comme le fait {@code
 * tools/pivot_vers_rdf.py} (isomorphisme des graphes).
 */
public record Horodatage(String texte, Instant instant) implements Comparable<Horodatage> {

  private static final Pattern FORME_UTC =
      Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z");

  /** Horodatage lu, vide si le texte n'est pas en UTC « Z » ou n'est pas une date valide. */
  public static Optional<Horodatage> lire(String texte) {
    if (texte == null || !FORME_UTC.matcher(texte).matches()) {
      return Optional.empty();
    }
    try {
      return Optional.of(new Horodatage(texte, Instant.parse(texte)));
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }

  @Override
  public int compareTo(Horodatage autre) {
    return instant.compareTo(autre.instant);
  }
}
