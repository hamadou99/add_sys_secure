package sn.sentinelle.lot;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface LotIngestionRepository extends JpaRepository<LotIngestion, UUID> {

  Page<LotIngestion> findByEtablissementIdOrderByRecuLeDesc(UUID etablissementId, Pageable page);

  Optional<LotIngestion> findByIdAndEtablissementId(UUID id, UUID etablissementId);

  Optional<LotIngestion> findByEtablissementIdAndEmpreinteSha256AndType(
      UUID etablissementId, String empreinte, TypeLot type);

  List<LotIngestion> findByStatutIn(Collection<StatutLot> statuts);

  /** Au redémarrage, un lot resté en cours est marqué en échec (ENF-08). */
  @Modifying
  @Transactional
  @Query(
      "update LotIngestion l set l.statut = sn.sentinelle.lot.StatutLot.ECHEC,"
          + " l.termineLe = CURRENT_TIMESTAMP where l.statut in (sn.sentinelle.lot.StatutLot.RECU,"
          + " sn.sentinelle.lot.StatutLot.EN_COURS)")
  int marquerInterrompus();
}
