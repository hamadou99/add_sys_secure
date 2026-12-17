package sn.sentinelle.alerte;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AlerteRepository extends JpaRepository<Alerte, UUID> {

  List<Alerte> findByEtablissementIdAndCodeAndSujetIriIn(
      UUID etablissementId, String code, Collection<String> sujets);

  List<Alerte> findByEtablissementIdAndSujetIriIn(UUID etablissementId, Collection<String> sujets);

  List<Alerte> findByEtablissementId(UUID etablissementId);

  /** Alertes d'une personne dans certains états (« Mes alertes »), plus récentes d'abord. */
  List<Alerte> findByEtablissementIdAndPersonneIriAndStatutInOrderByHorodatageEvenementDesc(
      UUID etablissementId, String personneIri, Collection<StatutAlerte> statuts);

  /** Charge une alerte en verrouillant sa ligne jusqu'à la fin de la transaction (transitions). */
  @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from Alerte a where a.id = ?1")
  Optional<Alerte> verrouiller(UUID id);
}
