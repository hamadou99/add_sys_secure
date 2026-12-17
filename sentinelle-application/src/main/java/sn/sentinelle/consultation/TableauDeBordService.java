package sn.sentinelle.consultation;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.alerte.EvenementAlerte;
import sn.sentinelle.alerte.EvenementAlerteRepository;
import sn.sentinelle.alerte.Qualification;
import sn.sentinelle.alerte.StatutAlerte;
import sn.sentinelle.alerte.TypeEvenement;
import sn.sentinelle.detection.ExecutionDetection;
import sn.sentinelle.detection.ExecutionDetectionRepository;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.semantique.Gravite;

/**
 * Indicateurs du tableau de bord (EF-CON-01, L6.2), calculés sur les alertes que l'utilisateur peut
 * lire ({@link PerimetreAlertes}) : un administrateur d'établissement ne voit que le volet B.
 */
@Service
public class TableauDeBordService {

  /** Indicateurs calculés ; les clés des tables sont des chaînes (gravité, volet, code). */
  public record Indicateurs(
      Map<String, Integer> ouvertesParGravite,
      Map<String, Integer> ouvertesParVolet,
      List<Jour> tendance,
      Double delaiMedianHeures,
      Map<String, Double> tauxFauxPositifsParCode,
      Optional<ExecutionDetection> derniereExecution) {}

  /** Une journée de la tendance : alertes apparues et clôtures du jour. */
  public record Jour(LocalDate jour, int nouvelles, int cloturees) {}

  private final EtablissementService etablissements;
  private final AlerteRepository alertes;
  private final EvenementAlerteRepository evenements;
  private final ExecutionDetectionRepository executions;
  private final Clock horloge;

  public TableauDeBordService(
      EtablissementService etablissements,
      AlerteRepository alertes,
      EvenementAlerteRepository evenements,
      ExecutionDetectionRepository executions,
      Clock horloge) {
    this.etablissements = etablissements;
    this.alertes = alertes;
    this.evenements = evenements;
    this.executions = executions;
    this.horloge = horloge;
  }

  @Transactional(readOnly = true)
  public Indicateurs calculer(String codeEtablissement, PerimetreAlertes perimetre, int jours) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    ZoneId fuseau = fuseau(etab);
    List<Alerte> visibles =
        alertes.findByEtablissementId(etab.getId()).stream()
            .filter(a -> perimetre.admet(a.getCode()))
            .toList();
    Map<UUID, Alerte> parId =
        visibles.stream().collect(Collectors.toMap(Alerte::getId, Function.identity()));
    List<EvenementAlerte> clotures =
        parId.isEmpty()
            ? List.of()
            : evenements.findByAlerteIdInAndType(parId.keySet(), TypeEvenement.CLOTURE);

    Map<String, Integer> parGravite = new LinkedHashMap<>();
    for (Gravite g : Gravite.values()) {
      parGravite.put(g.name(), 0);
    }
    Map<String, Integer> parVolet = new LinkedHashMap<>();
    parVolet.put("A", 0);
    parVolet.put("B", 0);
    for (Alerte a : visibles) {
      if (a.getStatut() != StatutAlerte.CLOTUREE) {
        parGravite.merge(a.getGravite().name(), 1, Integer::sum);
        parVolet.merge(a.getCode().substring(0, 1), 1, Integer::sum);
      }
    }

    LocalDate aujourdhui = LocalDate.ofInstant(horloge.instant(), fuseau);
    LocalDate premier = aujourdhui.minusDays(jours - 1L);
    Map<LocalDate, int[]> parJour = new TreeMap<>();
    for (LocalDate d = premier; !d.isAfter(aujourdhui); d = d.plusDays(1)) {
      parJour.put(d, new int[2]);
    }
    for (Alerte a : visibles) {
      int[] compte = parJour.get(LocalDate.ofInstant(a.getPremiereDetectionLe(), fuseau));
      if (compte != null) {
        compte[0]++;
      }
    }
    List<Double> delais = new ArrayList<>();
    for (EvenementAlerte e : clotures) {
      int[] compte = parJour.get(LocalDate.ofInstant(e.getHorodatage(), fuseau));
      if (compte != null) {
        compte[1]++;
        Alerte a = parId.get(e.getAlerteId());
        delais.add(
            Duration.between(a.getPremiereDetectionLe(), e.getHorodatage()).toMinutes() / 60.0);
      }
    }
    List<Jour> tendance = new ArrayList<>();
    parJour.forEach((d, c) -> tendance.add(new Jour(d, c[0], c[1])));

    Map<String, int[]> qualifiees = new TreeMap<>();
    for (Alerte a : visibles) {
      if (a.getStatut() == StatutAlerte.CLOTUREE && a.getQualification() != null) {
        int[] c = qualifiees.computeIfAbsent(a.getCode(), k -> new int[2]);
        c[1]++;
        if (a.getQualification() == Qualification.FAUX_POSITIF) {
          c[0]++;
        }
      }
    }
    Map<String, Double> taux = new LinkedHashMap<>();
    qualifiees.forEach((code, c) -> taux.put(code, arrondi((double) c[0] / c[1], 3)));

    Optional<ExecutionDetection> derniere =
        executions.findTop100ByEtablissementIdOrderByDebutDesc(etab.getId()).stream().findFirst();
    return new Indicateurs(parGravite, parVolet, tendance, mediane(delais), taux, derniere);
  }

  static Double mediane(List<Double> valeurs) {
    if (valeurs.isEmpty()) {
      return null;
    }
    List<Double> tries = new ArrayList<>(valeurs);
    Collections.sort(tries);
    int n = tries.size();
    double m = n % 2 == 1 ? tries.get(n / 2) : (tries.get(n / 2 - 1) + tries.get(n / 2)) / 2;
    return arrondi(m, 1);
  }

  private static double arrondi(double valeur, int decimales) {
    double f = Math.pow(10, decimales);
    return Math.round(valeur * f) / f;
  }

  private static ZoneId fuseau(Etablissement etab) {
    try {
      return etab.getFuseau() == null ? ZoneId.of("UTC") : ZoneId.of(etab.getFuseau());
    } catch (java.time.DateTimeException e) {
      return ZoneId.of("UTC");
    }
  }
}
