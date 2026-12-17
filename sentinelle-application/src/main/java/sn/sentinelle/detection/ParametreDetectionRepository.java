package sn.sentinelle.detection;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParametreDetectionRepository
    extends JpaRepository<ParametreDetection, ParametreDetection.Cle> {

  List<ParametreDetection> findByEtablissementId(UUID etablissementId);
}
