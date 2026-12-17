package sn.sentinelle.etablissement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Établissement audité (table {@code etablissement}, docs/04 §6). */
@Entity
@Table(name = "etablissement")
public class Etablissement {

  @Id private UUID id;

  @Column(nullable = false, unique = true, length = 40)
  private String code;

  @Column(nullable = false, length = 200)
  private String nom;

  @Column(nullable = false, length = 40)
  private String fuseau;

  /** Clé de pseudonymisation chiffrée par la clé maître ({@link ChiffrementCles}). */
  @Column(name = "cle_pseudo_chiffree", nullable = false)
  private byte[] clePseudoChiffree;

  @Column(name = "conservation_mois", nullable = false)
  private int conservationMois;

  @Column(name = "cree_le", nullable = false)
  private Instant creeLe;

  protected Etablissement() {}

  public Etablissement(
      String code, String nom, String fuseau, int conservationMois, byte[] clePseudoChiffree) {
    this.id = UUID.randomUUID();
    this.code = code;
    this.nom = nom;
    this.fuseau = fuseau;
    this.conservationMois = conservationMois;
    this.clePseudoChiffree = clePseudoChiffree.clone();
    this.creeLe = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getCode() {
    return code;
  }

  public String getNom() {
    return nom;
  }

  public String getFuseau() {
    return fuseau;
  }

  public byte[] getClePseudoChiffree() {
    return clePseudoChiffree.clone();
  }

  /** Rotation de la clé maître ({@link RotationCleMaitre}) : même clé, nouveau chiffrement. */
  void rechiffrer(byte[] nouvelleClePseudoChiffree) {
    this.clePseudoChiffree = nouvelleClePseudoChiffree.clone();
  }

  public int getConservationMois() {
    return conservationMois;
  }

  public Instant getCreeLe() {
    return creeLe;
  }
}
