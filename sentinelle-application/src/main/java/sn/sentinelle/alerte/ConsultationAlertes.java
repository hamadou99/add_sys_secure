package sn.sentinelle.alerte;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.detection.RegleDetection;
import sn.sentinelle.detection.RegleDetectionRepository;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.securite.Utilisateur;

/** Lecture des alertes (L3.8) : liste, détail, export CSV (EF-REV-01, EF-REV-02, EF-REV-08). */
@Service
public class ConsultationAlertes {

  /** Nombre maximal de lignes d'un export CSV. */
  public static final int EXPORT_MAX = 100_000;

  static final List<String> COLONNES_EXPORT =
      List.of(
          "id",
          "code",
          "libelle",
          "gravite",
          "statut",
          "sujet_type",
          "sujet_id_source",
          "personne_nom",
          "personne_service",
          "horodatage_evenement",
          "details",
          "assignee_a",
          "premiere_detection_le",
          "derniere_detection_le");

  private final EtablissementService etablissements;
  private final AlerteRecherche recherche;
  private final AlerteRepository alertes;
  private final EvenementAlerteRepository evenements;
  private final RegleDetectionRepository regles;
  private final RevueAlertes revue;

  public ConsultationAlertes(
      EtablissementService etablissements,
      AlerteRecherche recherche,
      AlerteRepository alertes,
      EvenementAlerteRepository evenements,
      RegleDetectionRepository regles,
      RevueAlertes revue) {
    this.etablissements = etablissements;
    this.recherche = recherche;
    this.alertes = alertes;
    this.evenements = evenements;
    this.regles = regles;
    this.revue = revue;
  }

  /** Une page d'alertes, avec les libellés et les autres codes du même sujet. */
  public record PageAlertes(
      Page<Alerte> page, Map<String, String> libelles, Map<UUID, List<String>> autresCodes) {}

  /** Une alerte, son libellé, son historique et les autres codes du même sujet. */
  public record DetailAlerte(
      Alerte alerte,
      String libelle,
      List<String> autresCodes,
      List<EvenementAlerte> evenements,
      Set<ActionRevue> actionsPossibles) {}

  @Transactional(readOnly = true)
  public PageAlertes rechercher(
      String codeEtablissement,
      FiltreAlertes filtre,
      PerimetreAlertes perimetre,
      int page,
      int taille) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    Page<Alerte> resultat = recherche.rechercher(etab.getId(), filtre, perimetre, page, taille);
    return new PageAlertes(
        resultat, libelles(), autresCodes(etab.getId(), resultat.getContent(), perimetre));
  }

  @Transactional(readOnly = true)
  public DetailAlerte detail(UUID id, Utilisateur utilisateur) {
    Alerte alerte = revue.lisible(id, utilisateur);
    return new DetailAlerte(
        alerte,
        libelles().get(alerte.getCode()),
        autresCodes(
                alerte.getEtablissementId(), List.of(alerte), PerimetreAlertes.lecture(utilisateur))
            .get(alerte.getId()),
        evenements.findByAlerteIdOrderByHorodatageAscIdAsc(alerte.getId()),
        revue.actionsPossibles(alerte, utilisateur));
  }

  /**
   * Export CSV de la recherche (séparateur {@code ;}, UTF-8), {@value #EXPORT_MAX} lignes au plus.
   */
  @Transactional(readOnly = true)
  public String exporter(
      String codeEtablissement, FiltreAlertes filtre, PerimetreAlertes perimetre) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    List<Alerte> contenu =
        recherche.rechercher(etab.getId(), filtre, perimetre, 0, EXPORT_MAX).getContent();
    Map<String, String> libelles = libelles();
    StringWriter sortie = new StringWriter();
    CSVFormat format =
        CSVFormat.DEFAULT
            .builder()
            .setDelimiter(';')
            .setRecordSeparator("\r\n")
            .setHeader(COLONNES_EXPORT.toArray(String[]::new))
            .get();
    try (CSVPrinter csv = new CSVPrinter(sortie, format)) {
      for (Alerte a : contenu) {
        csv.printRecord(
            a.getId(),
            a.getCode(),
            libelles.get(a.getCode()),
            a.getGravite(),
            a.getStatut(),
            a.getSujetType(),
            a.getSujetIdSource(),
            a.getPersonneNom(),
            a.getPersonneService(),
            a.getHorodatageEvenement(),
            a.getDetails(),
            a.getAssigneeA(),
            a.getPremiereDetectionLe(),
            a.getDerniereDetectionLe());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return sortie.toString();
  }

  /** Libellé de chaque code du catalogue. */
  @Transactional(readOnly = true)
  public Map<String, String> libellesParCode() {
    return libelles();
  }

  private Map<String, String> libelles() {
    return regles.findAll().stream()
        .collect(Collectors.toMap(RegleDetection::getCode, RegleDetection::getLibelle));
  }

  /**
   * Pour chaque alerte, les codes des autres alertes portant sur le même sujet, triés, dans le
   * périmètre de l'utilisateur.
   */
  private Map<UUID, List<String>> autresCodes(
      UUID etablissementId, List<Alerte> page, PerimetreAlertes perimetre) {
    if (page.isEmpty()) {
      return Map.of();
    }
    Set<String> sujets = page.stream().map(Alerte::getSujetIri).collect(Collectors.toSet());
    Map<String, Set<String>> codesParSujet =
        alertes.findByEtablissementIdAndSujetIriIn(etablissementId, sujets).stream()
            .filter(a -> perimetre.admet(a.getCode()))
            .collect(
                Collectors.groupingBy(
                    Alerte::getSujetIri,
                    Collectors.mapping(Alerte::getCode, Collectors.toCollection(TreeSet::new))));
    return page.stream()
        .collect(
            Collectors.toMap(
                Alerte::getId,
                a ->
                    codesParSujet.getOrDefault(a.getSujetIri(), Set.of()).stream()
                        .filter(c -> !c.equals(a.getCode()))
                        .toList(),
                (x, y) -> x,
                java.util.LinkedHashMap::new));
  }
}
