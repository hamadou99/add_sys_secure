package sn.sentinelle.detection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import sn.sentinelle.semantique.Gravite;

/**
 * Détection du catalogue (table {@code regle_detection}), recopiée au démarrage depuis {@code
 * ontology/detections} par {@link CatalogueReglesInitializer}.
 */
@Entity
@Table(name = "regle_detection")
public class RegleDetection {

  @Id
  @Column(length = 3)
  private String code;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, length = 1)
  private String volet;

  @Column(nullable = false, length = 200)
  private String libelle;

  @Enumerated(EnumType.STRING)
  @Column(name = "gravite_defaut", nullable = false, length = 10)
  private Gravite graviteDefaut;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "version_requete", nullable = false, length = 64)
  private String versionRequete;

  protected RegleDetection() {}

  public RegleDetection(String code, String libelle, Gravite graviteDefaut, String version) {
    this.code = code;
    this.volet = code.substring(0, 1);
    mettreAJour(libelle, graviteDefaut, version);
  }

  /**
   * @return {@code true} si une valeur a changé
   */
  public final boolean mettreAJour(String libelle, Gravite graviteDefaut, String version) {
    boolean change =
        !libelle.equals(this.libelle)
            || graviteDefaut != this.graviteDefaut
            || !version.equals(this.versionRequete);
    this.libelle = libelle.length() > 200 ? libelle.substring(0, 200) : libelle;
    this.graviteDefaut = graviteDefaut;
    this.versionRequete = version;
    return change;
  }

  public String getCode() {
    return code;
  }

  public String getVolet() {
    return volet;
  }

  public String getLibelle() {
    return libelle;
  }

  public Gravite getGraviteDefaut() {
    return graviteDefaut;
  }

  public String getVersionRequete() {
    return versionRequete;
  }
}
