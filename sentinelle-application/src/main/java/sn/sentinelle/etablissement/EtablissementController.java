package sn.sentinelle.etablissement;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.EtablissementsApi;
import sn.sentinelle.api.modele.EtablissementCreation;

/** Routes {@code /etablissements} (L3.3). Les rôles arrivent au lot 5 (L5.1). */
@RestController
public class EtablissementController implements EtablissementsApi {

  private final EtablissementService service;

  public EtablissementController(EtablissementService service) {
    this.service = service;
  }

  @Override
  public ResponseEntity<List<sn.sentinelle.api.modele.Etablissement>> etablissementsGet() {
    return ResponseEntity.ok(service.lister().stream().map(EtablissementController::dto).toList());
  }

  @Override
  public ResponseEntity<sn.sentinelle.api.modele.Etablissement> etablissementsPost(
      EtablissementCreation creation) {
    Etablissement cree =
        service.creer(
            creation.getCode(),
            creation.getNom(),
            creation.getFuseau(),
            creation.getConservationMois());
    return ResponseEntity.status(HttpStatus.CREATED).body(dto(cree));
  }

  static sn.sentinelle.api.modele.Etablissement dto(Etablissement e) {
    return new sn.sentinelle.api.modele.Etablissement()
        .code(e.getCode())
        .nom(e.getNom())
        .fuseau(e.getFuseau())
        .conservationMois(e.getConservationMois());
  }
}
