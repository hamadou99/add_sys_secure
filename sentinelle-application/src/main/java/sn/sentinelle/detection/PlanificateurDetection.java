package sn.sentinelle.detection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.web.ConflitException;

/**
 * Exécutions planifiées (L3.6, EF-DET-01) : pour chaque établissement, selon {@code
 * sentinelle.detection.cron} (défaut : toutes les heures ; {@code -} désactive). Un établissement
 * dont l'exécution est déjà en cours est sauté.
 */
@Component
public class PlanificateurDetection {

  private static final Logger LOG = LoggerFactory.getLogger(PlanificateurDetection.class);

  private final EtablissementService etablissements;
  private final ExecutionService executions;

  public PlanificateurDetection(EtablissementService etablissements, ExecutionService executions) {
    this.etablissements = etablissements;
    this.executions = executions;
  }

  @Scheduled(cron = "${sentinelle.detection.cron:0 5 * * * *}")
  public void planifier() {
    for (Etablissement etab : etablissements.lister()) {
      try {
        executions.lancer(etab.getCode(), ExecutionDetection.PLANIFICATEUR);
      } catch (ConflitException e) {
        LOG.info("Scheduled execution skipped for {}: already running", etab.getCode());
      } catch (RuntimeException e) {
        LOG.error("Scheduled execution failed to start for {}", etab.getCode(), e);
      }
    }
  }
}
