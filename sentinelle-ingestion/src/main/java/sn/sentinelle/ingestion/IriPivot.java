package sn.sentinelle.ingestion;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/**
 * IRI déterministes des entités du pivot ({@code docs/04} §3). Même règle d'encodage que {@code
 * encoder()} dans {@code tools/pivot_vers_rdf.py} : normalisation NFC, puis on garde les lettres et
 * chiffres ASCII, « - . _ ~ » et les caractères non ASCII autorisés par la RFC 3987 (ucschar) ;
 * tout le reste est encodé en {@code %XX} (UTF-8, hexadécimal majuscule).
 */
public final class IriPivot {

  /** Base par défaut ({@code sentinelle.iri-base}), suivie du code d'établissement. */
  public static final String RACINE_PAR_DEFAUT = "https://sentinelle.example/id/";

  private final String base;

  /**
   * @param base base des IRI de l'établissement, terminée par « / » (par exemple {@code
   *     https://sentinelle.example/id/demo/})
   */
  public IriPivot(String base) {
    if (base == null || !base.endsWith("/")) {
      throw new IllegalArgumentException("La base des IRI doit se terminer par « / » : " + base);
    }
    this.base = base;
  }

  /** Base {@code {racine}{etablissement}/}. */
  public static IriPivot pour(String racine, String codeEtablissement) {
    String r = racine.endsWith("/") ? racine : racine + "/";
    return new IriPivot(r + encoder(codeEtablissement) + "/");
  }

  public String base() {
    return base;
  }

  /** {@code {base}{type}/{identifiant encodé}}. */
  public String iri(String type, String identifiant) {
    return base + type + "/" + encoder(identifiant);
  }

  /** Préfixe des IRI d'un type, {@code {base}{type}/}. */
  public String prefixe(String type) {
    return base + type + "/";
  }

  /** Encode un identifiant pivot en segment d'IRI. */
  public static String encoder(String identifiant) {
    String nfc = Normalizer.normalize(identifiant, Normalizer.Form.NFC);
    StringBuilder sortie = new StringBuilder(nfc.length());
    nfc.codePoints()
        .forEach(
            c -> {
              if (garde(c)) {
                sortie.appendCodePoint(c);
              } else {
                for (byte b : new String(Character.toChars(c)).getBytes(StandardCharsets.UTF_8)) {
                  sortie.append('%').append(String.format("%02X", b & 0xFF));
                }
              }
            });
    return sortie.toString();
  }

  /** Inverse de {@link #encoder} : décode les séquences {@code %XX} (UTF-8). */
  public static String decoder(String segment) {
    ByteArrayOutputStream octets = new ByteArrayOutputStream(segment.length());
    for (int i = 0; i < segment.length(); i++) {
      char c = segment.charAt(i);
      if (c == '%' && i + 2 < segment.length()) {
        octets.write(Integer.parseInt(segment.substring(i + 1, i + 3), 16));
        i += 2;
      } else {
        byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
        if (Character.isHighSurrogate(c) && i + 1 < segment.length()) {
          b = segment.substring(i, i + 2).getBytes(StandardCharsets.UTF_8);
          i++;
        }
        octets.writeBytes(b);
      }
    }
    return octets.toString(StandardCharsets.UTF_8);
  }

  private static boolean garde(int c) {
    if (c < 0x80) {
      return (c >= 'a' && c <= 'z')
          || (c >= 'A' && c <= 'Z')
          || (c >= '0' && c <= '9')
          || c == '-'
          || c == '.'
          || c == '_'
          || c == '~';
    }
    return (c >= 0xA0 && c <= 0xD7FF)
        || (c >= 0xF900 && c <= 0xFDCF)
        || (c >= 0xFDF0 && c <= 0xFFEF)
        || (c >= 0x10000 && c <= 0xEFFFD && (c & 0xFFFF) <= 0xFFFD);
  }
}
