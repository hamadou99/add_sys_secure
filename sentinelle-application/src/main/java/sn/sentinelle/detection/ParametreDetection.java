package sn.sentinelle.detection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import sn.sentinelle.semantique.Gravite;

/**
 * Activation et paramètres d'une détection pour un établissement (table {@code
 * parametre_detection}, EF-DET-05). Pas de ligne = valeurs par défaut.
 */
@Entity
@Table(name = "parametre_detection")
@IdClass(ParametreDetection.Cle.class)
public class ParametreDetection {

  @Id
  @Column(name = "etablissement_id")
  private UUID etablissementId;

  @Id
  @Column(length = 3)
  private String code;

  @Column(nullable = false)
  private boolean actif = true;

  @Enumerated(EnumType.STRING)
  @Column(length = 10)
  private Gravite gravite;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private Map<String, Object> parametres = new LinkedHashMap<>();

  protected ParametreDetection() {}

  public ParametreDetection(UUID etablissementId, String code) {
    this.etablissementId = etablissementId;
    this.code = code;
  }

  public UUID getEtablissementId() {
    return etablissementId;
  }

  public String getCode() {
    return code;
  }

  public boolean isActif() {
    return actif;
  }

  public void setActif(boolean actif) {
    this.actif = actif;
  }

  /** Gravité imposée par l'établissement, ou {@code null} pour la gravité du catalogue. */
  public Gravite getGravite() {
    return gravite;
  }

  public void setGravite(Gravite gravite) {
    this.gravite = gravite;
  }

  public Map<String, Object> getParametres() {
    return parametres == null ? Map.of() : parametres;
  }

  public void setParametres(Map<String, Object> parametres) {
    this.parametres = new LinkedHashMap<>(parametres);
  }

  /** Clé composée (établissement, code). */
  public record Cle(UUID etablissementId, String code) implements Serializable {
    public Cle() {
      this(null, null);
    }
  }
}
