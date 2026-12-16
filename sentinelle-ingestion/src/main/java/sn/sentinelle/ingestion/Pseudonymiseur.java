package sn.sentinelle.ingestion;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pseudonymisation des identifiants patients (ADR-004, EF-ING-07). Pseudonyme = « HX- » + 16
 * premiers caractères hexadécimaux (minuscules) de HMAC-SHA256(clé, identifiant), l'identifiant
 * étant débarrassé des espaces de début et de fin, normalisé en NFC et encodé en UTF-8. Un
 * identifiant déjà au format « HX-… » est rendu tel quel. Même algorithme que {@code
 * tools/pseudonymiser.py} ; vecteurs partagés : {@code tools/vecteurs_pseudonymisation.json}.
 */
public final class Pseudonymiseur {

  public static final String PREFIXE = "HX-";
  static final int LONGUEUR_HEX = 16;
  static final int LONGUEUR_CLE_MIN = 32;
  private static final String ALGORITHME = "HmacSHA256";

  private final SecretKeySpec cle;

  /**
   * @param cle clé de pseudonymisation de l'établissement, 32 octets au moins
   */
  public Pseudonymiseur(byte[] cle) {
    if (cle == null || cle.length < LONGUEUR_CLE_MIN) {
      throw new IllegalArgumentException(
          "La clé de pseudonymisation doit faire au moins " + LONGUEUR_CLE_MIN + " octets.");
    }
    this.cle = new SecretKeySpec(cle.clone(), ALGORITHME);
  }

  /** Vrai si la valeur est déjà un pseudonyme ({@code HX-…}). */
  public static boolean estPseudonyme(String valeur) {
    return valeur != null && valeur.startsWith(PREFIXE);
  }

  /** Pseudonyme de l'identifiant ; identité pour un pseudonyme ou une valeur vide. */
  public String pseudonymiser(String identifiant) {
    String valeur = Normalizer.normalize(rogner(identifiant), Normalizer.Form.NFC);
    if (valeur.isEmpty() || estPseudonyme(valeur)) {
      return valeur;
    }
    try {
      Mac mac = Mac.getInstance(ALGORITHME);
      mac.init(cle);
      byte[] empreinte = mac.doFinal(valeur.getBytes(StandardCharsets.UTF_8));
      return PREFIXE + HexFormat.of().formatHex(empreinte).substring(0, LONGUEUR_HEX);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC-SHA256 indisponible", e);
    }
  }

  /** Retire les blancs de début et de fin, espaces insécables compris (comme {@code str.strip}). */
  static String rogner(String valeur) {
    int debut = 0;
    int fin = valeur.length();
    while (debut < fin && blanc(valeur.charAt(debut))) {
      debut++;
    }
    while (fin > debut && blanc(valeur.charAt(fin - 1))) {
      fin--;
    }
    return valeur.substring(debut, fin);
  }

  private static boolean blanc(char c) {
    return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x85;
  }

  /**
   * Vrai pour une colonne qui évoque un nom de patient ({@code nom_patient}, {@code patient_nom},
   * {@code prenom_patient}, {@code patient_name}…) : le fichier entier est alors refusé. Même règle
   * que {@code est_colonne_nom_patient} dans {@code tools/pseudonymiser.py}.
   */
  public static boolean estColonneNomPatient(String colonne) {
    String c =
        Normalizer.normalize(colonne.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{Mn}", "");
    return c.contains("patient")
        && (c.contains("nom") || c.contains("prenom") || c.contains("name"));
  }
}
