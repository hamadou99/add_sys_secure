package sn.sentinelle.detection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;

/**
 * Au démarrage, recopie le catalogue des détections ({@code ontology/detections}) dans {@code
 * regle_detection} : code, libellé, gravité par défaut, version (SHA-256 du fichier) (L3.5). Une
 * ligne dont le fichier a disparu est conservée : des alertes peuvent la référencer.
 */
@Component
@Order(0)
public class CatalogueReglesInitializer implements ApplicationRunner {

  private static final Logger LOG = LoggerFactory.getLogger(CatalogueReglesInitializer.class);

  private final ActifsSemantiques actifs;
  private final RegleDetectionRepository regles;

  public CatalogueReglesInitializer(ActifsSemantiques actifs, RegleDetectionRepository regles) {
    this.actifs = actifs;
    this.regles = regles;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments arguments) {
    synchroniser();
  }

  /**
   * @return nombre de lignes créées ou modifiées
   */
  @Transactional
  public int synchroniser() {
    int changements = 0;
    for (DefinitionDetection d : actifs.detections().values()) {
      RegleDetection regle = regles.findById(d.code()).orElse(null);
      if (regle == null) {
        regles.save(new RegleDetection(d.code(), d.libelle(), d.gravite(), d.sha256()));
        changements++;
      } else if (regle.mettreAJour(d.libelle(), d.gravite(), d.sha256())) {
        changements++;
      }
    }
    LOG.info(
        "Detection catalogue synchronised: {} rules, {} created or updated",
        actifs.detections().size(),
        changements);
    return changements;
  }
}
