package sn.sentinelle.alerte;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlerteRepository extends JpaRepository<Alerte, UUID> {

  List<Alerte> findByEtablissementIdAndCodeAndSujetIriIn(
      UUID etablissementId, String code, Collection<String> sujets);

  List<Alerte> findByEtablissementIdAndSujetIriIn(UUID etablissementId, Collection<String> sujets);

  List<Alerte> findByEtablissementId(UUID etablissementId);
}
