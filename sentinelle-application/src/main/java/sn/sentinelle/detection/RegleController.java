package sn.sentinelle.detection;

import java.util.List;
import org.springframework.http.ResponseEntity;
import sn.sentinelle.api.modele.Gravite;
import sn.sentinelle.api.modele.ParametreRegle;
import sn.sentinelle.api.modele.Regle;

/**
 * Routes {@code /etablissements/{etab}/regles} : partie « règles » de {@code DetectionApi},
 * implémentée par {@link DetectionController}.
 */
final class RegleController {

  private RegleController() {}

  static ResponseEntity<List<Regle>> lister(RegleService service, String etab) {
    return ResponseEntity.ok(service.lister(etab).stream().map(RegleController::dto).toList());
  }

  static ResponseEntity<Regle> modifier(
      RegleService service, String etab, String code, ParametreRegle parametre) {
    ConfigurationRegle modifiee =
        service.modifier(
            etab,
            code,
            parametre.getActif(),
            parametre.getGravite() == null
                ? null
                : sn.sentinelle.semantique.Gravite.valueOf(parametre.getGravite().getValue()),
            parametre.getParametres() == null || parametre.getParametres().isEmpty()
                ? null
                : parametre.getParametres());
    return ResponseEntity.ok(dto(modifiee));
  }

  static Regle dto(ConfigurationRegle c) {
    return new Regle()
        .code(c.regle().getCode())
        .volet(Regle.VoletEnum.fromValue(c.regle().getVolet()))
        .libelle(c.regle().getLibelle())
        .graviteDefaut(Gravite.fromValue(c.regle().getGraviteDefaut().name()))
        .gravite(Gravite.fromValue(c.gravite().name()))
        .actif(c.actif())
        .parametres(new java.util.LinkedHashMap<>(c.parametres()))
        .versionRequete(c.regle().getVersionRequete());
  }
}
