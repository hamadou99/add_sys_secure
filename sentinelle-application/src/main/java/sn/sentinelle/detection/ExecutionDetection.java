package sn.sentinelle.detection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Une exécution des détections pour un établissement (table {@code execution_detection}). */
@Entity
@Table(name = "execution_detection")
public class ExecutionDetection {

  /** Valeur de {@code declenchee_par} pour une exécution planifiée. */
  public static final String PLANIFICATEUR = "planificateur";

  @Id private UUID id;

  @Column(name = "etablissement_id", nullable = false)
  private UUID etablissementId;

  @Column(name = "declenchee_par", nullable = false, length = 120)
  private String declencheePar;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private StatutExecution statut;

  @Column(nullable = false)
  private Instant debut;

  private Instant fin;

  @JdbcTypeCode(SqlTypes.JSON)
  private RapportExecution rapport;

  protected ExecutionDetection() {}

  public ExecutionDetection(UUID etablissementId, String declencheePar, Instant debut) {
    this.id = UUID.randomUUID();
    this.etablissementId = etablissementId;
    this.declencheePar = declencheePar;
    this.debut = debut;
    this.statut = StatutExecution.EN_COURS;
  }

  public void terminer(RapportExecution rapport, Instant fin) {
    this.statut = StatutExecution.TERMINEE;
    this.rapport = rapport;
    this.fin = fin;
  }

  public void echouer(String erreur, Instant fin) {
    this.statut = StatutExecution.ECHEC;
    this.rapport =
        new RapportExecution(
            rapport == null ? null : rapport.triplets(),
            rapport == null ? Map.of() : rapport.dureesMs(),
            rapport == null ? Map.of() : rapport.alertesParCode(),
            erreur);
    this.fin = fin;
  }

  public UUID getId() {
    return id;
  }

  public UUID getEtablissementId() {
    return etablissementId;
  }

  public String getDeclencheePar() {
    return declencheePar;
  }

  public StatutExecution getStatut() {
    return statut;
  }

  public Instant getDebut() {
    return debut;
  }

  public Instant getFin() {
    return fin;
  }

  public RapportExecution getRapport() {
    return rapport;
  }
}
