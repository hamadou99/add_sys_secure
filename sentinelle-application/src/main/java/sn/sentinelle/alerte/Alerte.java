package sn.sentinelle.alerte;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import sn.sentinelle.semantique.Gravite;

/**
 * Alerte (table {@code alerte}, docs/04 §6), identifiée par {@code (établissement, code, sujet)}
 * (EF-DET-03). Les informations de lecture sont copiées au moment de la détection (ADR-003).
 */
@Entity
@Table(name = "alerte")
public class Alerte {

  @Id private UUID id;

  @Column(name = "etablissement_id", nullable = false)
  private UUID etablissementId;

  @Column(nullable = false, length = 3)
  private String code;

  @Column(name = "sujet_iri", nullable = false, length = 500)
  private String sujetIri;

  @Enumerated(EnumType.STRING)
  @Column(name = "sujet_type", nullable = false, length = 20)
  private TypeSujet sujetType;

  @Column(name = "sujet_id_source", length = 120)
  private String sujetIdSource;

  @Column(name = "personne_iri", length = 500)
  private String personneIri;

  @Column(name = "personne_nom", length = 200)
  private String personneNom;

  @Column(name = "personne_service", length = 200)
  private String personneService;

  @Column(name = "horodatage_evenement")
  private Instant horodatageEvenement;

  @Column(nullable = false, columnDefinition = "text")
  private String details;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private Map<String, Object> preuve;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private Gravite gravite;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private StatutAlerte statut;

  @Enumerated(EnumType.STRING)
  @Column(length = 30)
  private Qualification qualification;

  @Column(name = "assignee_a", length = 120)
  private String assigneeA;

  @Column(name = "premiere_detection_le", nullable = false)
  private Instant premiereDetectionLe;

  @Column(name = "derniere_detection_le", nullable = false)
  private Instant derniereDetectionLe;

  @Column(name = "execution_id")
  private UUID executionId;

  @Version
  @Column(nullable = false)
  private long version;

  protected Alerte() {}

  /** Nouvelle alerte, à l'état {@code NOUVELLE}. */
  public Alerte(
      UUID etablissementId,
      String code,
      String sujetIri,
      Constat constat,
      Gravite gravite,
      UUID executionId,
      Instant maintenant) {
    this.id = UUID.randomUUID();
    this.etablissementId = etablissementId;
    this.code = code;
    this.sujetIri = sujetIri;
    this.statut = StatutAlerte.NOUVELLE;
    this.premiereDetectionLe = maintenant;
    copier(constat, gravite, executionId, maintenant);
  }

  /** Détectée de nouveau alors qu'elle est ouverte : seule la date de détection change. */
  public void redetecter(UUID executionId, Instant maintenant) {
    this.derniereDetectionLe = maintenant;
    this.executionId = executionId;
  }

  /**
   * Close, réapparue avec un événement plus récent que sa clôture (EF-DET-03) : elle repart à
   * l'état {@code NOUVELLE} avec le nouveau constat.
   */
  public void rouvrirParDetection(
      Constat constat, Gravite gravite, UUID executionId, Instant maintenant) {
    this.statut = StatutAlerte.NOUVELLE;
    this.qualification = null;
    copier(constat, gravite, executionId, maintenant);
  }

  /** Applique une transition du circuit de revue ({@link AlerteWorkflow}). */
  void transiter(StatutAlerte vers, Qualification qualificationCloture) {
    if (vers == StatutAlerte.CLOTUREE && statut != StatutAlerte.CLOTUREE) {
      this.qualification = qualificationCloture;
    } else if (statut == StatutAlerte.CLOTUREE && vers != StatutAlerte.CLOTUREE) {
      this.qualification = null;
    }
    this.statut = vers;
  }

  void assigner(String utilisateur) {
    this.assigneeA = tronquer(utilisateur, 120);
  }

  private void copier(Constat constat, Gravite gravite, UUID executionId, Instant maintenant) {
    this.sujetType = constat.sujetType();
    this.sujetIdSource = tronquer(constat.sujetIdSource(), 120);
    this.personneIri = tronquer(constat.personneIri(), 500);
    this.personneNom = tronquer(constat.personneNom(), 200);
    this.personneService = tronquer(constat.personneService(), 200);
    this.horodatageEvenement = constat.horodatage();
    this.details = constat.details();
    this.preuve = new LinkedHashMap<>(constat.preuve());
    this.gravite = gravite;
    this.derniereDetectionLe = maintenant;
    this.executionId = executionId;
  }

  private static String tronquer(String valeur, int longueur) {
    return valeur == null || valeur.length() <= longueur ? valeur : valeur.substring(0, longueur);
  }

  public UUID getId() {
    return id;
  }

  public UUID getEtablissementId() {
    return etablissementId;
  }

  public String getCode() {
    return code;
  }

  public String getSujetIri() {
    return sujetIri;
  }

  public TypeSujet getSujetType() {
    return sujetType;
  }

  public String getSujetIdSource() {
    return sujetIdSource;
  }

  public String getPersonneIri() {
    return personneIri;
  }

  public String getPersonneNom() {
    return personneNom;
  }

  public String getPersonneService() {
    return personneService;
  }

  public Instant getHorodatageEvenement() {
    return horodatageEvenement;
  }

  public String getDetails() {
    return details;
  }

  public Map<String, Object> getPreuve() {
    return preuve;
  }

  public Gravite getGravite() {
    return gravite;
  }

  public StatutAlerte getStatut() {
    return statut;
  }

  public Qualification getQualification() {
    return qualification;
  }

  public String getAssigneeA() {
    return assigneeA;
  }

  public Instant getPremiereDetectionLe() {
    return premiereDetectionLe;
  }

  public Instant getDerniereDetectionLe() {
    return derniereDetectionLe;
  }

  public UUID getExecutionId() {
    return executionId;
  }

  public long getVersion() {
    return version;
  }
}
