package sn.sentinelle.etablissement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EtablissementRepository extends JpaRepository<Etablissement, UUID> {

  Optional<Etablissement> findByCode(String code);

  boolean existsByCode(String code);

  List<Etablissement> findAllByOrderByCodeAsc();
}
