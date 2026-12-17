package sn.sentinelle.conservation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sn.sentinelle.detection.ExecutionDetection;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.web.ConflitException;

/**
 * Purge planifiée (EF-ADM-04) de chaque établissement selon {@code sentinelle.purge.cron} (défaut :
 * chaque nuit à 2 h 30 UTC ; {@code -} désactive). Un établissement occupé par une exécution est
 * sauté ; il sera purgé la nuit suivante.
 */
@Component
public class PlanificateurPurge {

  private static final Logger LOG = LoggerFactory.getLogger(PlanificateurPurge.class);

  private final EtablissementService etablissements;
  private final PurgeService purge;

  public PlanificateurPurge(EtablissementService etablissements, PurgeService purge) {
    this.etablissements = etablissements;
    this.purge = purge;
  }

  @Scheduled(cron = "${sentinelle.purge.cron:0 30 2 * * *}")
  public void planifier() {
    for (Etablissement etab : etablissements.lister()) {
      try {
        purge.purger(etab.getCode(), ExecutionDetection.PLANIFICATEUR);
      } catch (ConflitException e) {
        LOG.info("Scheduled purge skipped for {}: execution running", etab.getCode());
      } catch (RuntimeException e) {
        LOG.error("Scheduled purge failed for {}", etab.getCode(), e);
      }
    }
  }
}
