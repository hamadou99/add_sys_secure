package sn.sentinelle.detection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sn.sentinelle.lot.LotIngestionRepository;

/**
 * Au démarrage, une exécution ou un lot restés en cours (arrêt brutal) sont marqués en échec
 * (ENF-08) : ils ne seraient jamais terminés.
 */
@Component
@Order(1)
public class RepriseAuDemarrage implements ApplicationRunner {

  private static final Logger LOG = LoggerFactory.getLogger(RepriseAuDemarrage.class);

  private final ExecutionDetectionRepository executions;
  private final LotIngestionRepository lots;

  public RepriseAuDemarrage(ExecutionDetectionRepository executions, LotIngestionRepository lots) {
    this.executions = executions;
    this.lots = lots;
  }

  @Override
  public void run(ApplicationArguments arguments) {
    int e = executions.marquerInterrompues();
    int l = lots.marquerInterrompus();
    if (e + l > 0) {
      LOG.warn("Marked as failed after restart: {} execution(s), {} batch(es)", e, l);
    }
  }
}
