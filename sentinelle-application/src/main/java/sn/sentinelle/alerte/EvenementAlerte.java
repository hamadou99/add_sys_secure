package sn.sentinelle.alerte;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Événement de l'historique d'une alerte (table {@code evenement_alerte}). */
@Entity
@Table(name = "evenement_alerte")
public class EvenementAlerte {

  /** Acteur des événements produits par le moteur de détection. */
  public static final String SENTINELLE = "sentinelle";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "alerte_id", nullable = false)
  private UUID alerteId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private TypeEvenement type;

  @Column(nullable = false, length = 120)
  private String acteur;

  @Column(nullable = false)
  private Instant horodatage;

  @Column(columnDefinition = "text")
  private String contenu;

  @Enumerated(EnumType.STRING)
  @Column(name = "statut_avant", length = 30)
  private StatutAlerte statutAvant;

  @Enumerated(EnumType.STRING)
  @Column(name = "statut_apres", length = 30)
  private StatutAlerte statutApres;

  protected EvenementAlerte() {}

  public EvenementAlerte(
      UUID alerteId,
      TypeEvenement type,
      String acteur,
      Instant horodatage,
      String contenu,
      StatutAlerte statutAvant,
      StatutAlerte statutApres) {
    this.alerteId = alerteId;
    this.type = type;
    this.acteur = acteur;
    this.horodatage = horodatage;
    this.contenu = contenu;
    this.statutAvant = statutAvant;
    this.statutApres = statutApres;
  }

  public Long getId() {
    return id;
  }

  public UUID getAlerteId() {
    return alerteId;
  }

  public TypeEvenement getType() {
    return type;
  }

  public String getActeur() {
    return acteur;
  }

  public Instant getHorodatage() {
    return horodatage;
  }

  public String getContenu() {
    return contenu;
  }

  public StatutAlerte getStatutAvant() {
    return statutAvant;
  }

  public StatutAlerte getStatutApres() {
    return statutApres;
  }
}
