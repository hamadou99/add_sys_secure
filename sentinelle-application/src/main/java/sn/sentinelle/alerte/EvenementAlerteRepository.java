package sn.sentinelle.alerte;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EvenementAlerteRepository extends JpaRepository<EvenementAlerte, Long> {

  List<EvenementAlerte> findByAlerteIdOrderByHorodatageAscIdAsc(UUID alerteId);

  /** Date de la dernière clôture d'une alerte. */
  @Query(
      "select max(e.horodatage) from EvenementAlerte e where e.alerteId = ?1"
          + " and e.type = sn.sentinelle.alerte.TypeEvenement.CLOTURE")
  Optional<Instant> derniereCloture(UUID alerteId);
}
