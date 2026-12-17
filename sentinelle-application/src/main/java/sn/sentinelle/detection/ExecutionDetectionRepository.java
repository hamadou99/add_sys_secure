package sn.sentinelle.detection;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ExecutionDetectionRepository extends JpaRepository<ExecutionDetection, UUID> {

  List<ExecutionDetection> findTop100ByEtablissementIdOrderByDebutDesc(UUID etablissementId);

  Optional<ExecutionDetection> findByIdAndEtablissementId(UUID id, UUID etablissementId);

  /** Au redémarrage, une exécution restée en cours est marquée en échec (ENF-08). */
  @Modifying
  @Transactional
  @Query(
      "update ExecutionDetection e set e.statut = sn.sentinelle.detection.StatutExecution.ECHEC,"
          + " e.fin = CURRENT_TIMESTAMP where e.statut ="
          + " sn.sentinelle.detection.StatutExecution.EN_COURS")
  int marquerInterrompues();
}
