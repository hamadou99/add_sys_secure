package sn.sentinelle.etablissement;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import sn.sentinelle.config.SentinelleProperties;

/**
 * Chiffrement des clés de pseudonymisation par la clé maître (L3.3, docs/07 §5) : AES-256-GCM,
 * vecteur d'initialisation aléatoire de 12 octets, étiquette de 128 bits. Le code de
 * l'établissement est lié comme donnée authentifiée : une clé copiée vers un autre établissement ne
 * se déchiffre pas. Format stocké : {@code version (1 octet) ‖ IV ‖ chiffré ‖ étiquette}.
 */
@Component
public class ChiffrementCles {

  /** Longueur des clés de pseudonymisation générées (HMAC-SHA256 : 32 octets). */
  public static final int LONGUEUR_CLE = 32;

  private static final byte VERSION = 1;
  private static final int LONGUEUR_IV = 12;
  private static final int LONGUEUR_ETIQUETTE_BITS = 128;

  private final SecretKeySpec cleMaitre;
  private final SecureRandom aleatoire = new SecureRandom();

  @Autowired
  public ChiffrementCles(SentinelleProperties proprietes) {
    this(decoderCleMaitre(proprietes.cleMaitre()));
  }

  ChiffrementCles(byte[] cleMaitre) {
    this.cleMaitre = new SecretKeySpec(cleMaitre, "AES");
  }

  static byte[] decoderCleMaitre(String base64) {
    if (base64 == null || base64.isBlank()) {
      throw new IllegalStateException(
          "Clé maître absente : définir SENTINELLE_CLE_MAITRE (32 octets en base64).");
    }
    byte[] cle;
    try {
      cle = Base64.getDecoder().decode(base64.trim());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("Clé maître illisible : base64 attendu.", e);
    }
    if (cle.length != 32) {
      throw new IllegalStateException(
          "Clé maître de " + cle.length + " octets : 32 octets (AES-256) attendus.");
    }
    return cle;
  }

  /** Nouvelle clé de pseudonymisation aléatoire. */
  public byte[] genererCle() {
    byte[] cle = new byte[LONGUEUR_CLE];
    aleatoire.nextBytes(cle);
    return cle;
  }

  public byte[] chiffrer(byte[] clair, String codeEtablissement) {
    byte[] iv = new byte[LONGUEUR_IV];
    aleatoire.nextBytes(iv);
    try {
      Cipher chiffre = Cipher.getInstance("AES/GCM/NoPadding");
      chiffre.init(
          Cipher.ENCRYPT_MODE, cleMaitre, new GCMParameterSpec(LONGUEUR_ETIQUETTE_BITS, iv));
      chiffre.updateAAD(codeEtablissement.getBytes(StandardCharsets.UTF_8));
      byte[] chiffreEtEtiquette = chiffre.doFinal(clair);
      return ByteBuffer.allocate(1 + LONGUEUR_IV + chiffreEtEtiquette.length)
          .put(VERSION)
          .put(iv)
          .put(chiffreEtEtiquette)
          .array();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Chiffrement AES-GCM impossible", e);
    }
  }

  /**
   * @throws IllegalStateException si la donnée est altérée, chiffrée par une autre clé maître ou
   *     pour un autre établissement
   */
  public byte[] dechiffrer(byte[] donnee, String codeEtablissement) {
    if (donnee.length < 1 + LONGUEUR_IV + LONGUEUR_ETIQUETTE_BITS / 8 || donnee[0] != VERSION) {
      throw new IllegalStateException("Clé chiffrée dans un format inconnu.");
    }
    try {
      Cipher chiffre = Cipher.getInstance("AES/GCM/NoPadding");
      chiffre.init(
          Cipher.DECRYPT_MODE,
          cleMaitre,
          new GCMParameterSpec(LONGUEUR_ETIQUETTE_BITS, donnee, 1, LONGUEUR_IV));
      chiffre.updateAAD(codeEtablissement.getBytes(StandardCharsets.UTF_8));
      return chiffre.doFinal(donnee, 1 + LONGUEUR_IV, donnee.length - 1 - LONGUEUR_IV);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(
          "Clé de pseudonymisation indéchiffrable (clé maître ou établissement différents).", e);
    }
  }
}
