package sn.sentinelle.detection;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RegleDetectionRepository extends JpaRepository<RegleDetection, String> {

  List<RegleDetection> findAllByOrderByCodeAsc();
}
