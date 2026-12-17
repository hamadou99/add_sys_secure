package sn.sentinelle.alerte;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.detection.RapportExecution.CompteurAlertes;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.semantique.ResultatDetection;

/** L3.7 : rapprochement des résultats et des alertes (EF-DET-03), enrichissement, preuve. */
class AlerteRapprochementTest extends IntegrationTest {

  private static final String HAO = "https://example.org/healthaccessonto#";
  private static final String BASE = "https://sentinelle.example/id/rappro/";
  private static final Instant T1 = Instant.parse("2026-11-10T10:00:00Z");

  @Autowired private AlerteService service;
  @Autowired private AlerteRepository alertes;
  @Autowired private EvenementAlerteRepository evenements;
  @Autowired private EtablissementService etablissements;
  @Autowired private ActifsSemantiques actifs;
  @Autowired private JdbcTemplate jdbc;

  private UUID etab;
  private DefinitionDetection a07;
  private Model modele;

  @BeforeEach
  void preparer() {
    String code = "rappro-" + UUID.randomUUID().toString().substring(0, 8);
    etab = etablissements.creer(code, "Rapprochement", null, null).getId();
    a07 = actifs.detection("A07");
    modele = ModelFactory.createDefaultModel();
    Resource service = modele.createResource(BASE + "service/urgences");
    service.addProperty(RDFS.label, "Urgences", "fr");
    Resource personne = modele.createResource(BASE + "personne/P-1");
    personne
        .addProperty(RDF.type, modele.createResource(HAO + "Personne"))
        .addProperty(modele.createProperty("http://xmlns.com/foaf/0.1/name"), "Awa Ndiaye")
        .addProperty(modele.createProperty(HAO, "membreDe"), service);
    modele
        .createResource(BASE + "acces/A-1")
        .addProperty(RDF.type, modele.createResource(HAO + "DemandeAcces"))
        .addProperty(modele.createProperty(HAO, "identifiantSource"), "A-1");
  }

  private ResultatDetection resultat(Instant horodatage) {
    RDFNode date =
        ResourceFactory.createTypedLiteral(horodatage.toString(), XSDDatatype.XSDdateTime);
    return new ResultatDetection(
        "A07",
        BASE + "acces/A-1",
        BASE + "personne/P-1",
        horodatage,
        "Accès après le départ.",
        Map.of(
            "sujet", modele.getResource(BASE + "acces/A-1"),
            "personne", modele.getResource(BASE + "personne/P-1"),
            "horodatage", date,
            "details", ResourceFactory.createStringLiteral("Accès après le départ.")));
  }

  private CompteurAlertes rapprocher(Instant horodatage, Instant maintenant) {
    return service.rapprocher(
        etab,
        a07,
        Gravite.CRITIQUE,
        Map.of(),
        List.of(resultat(horodatage)),
        modele,
        null,
        maintenant);
  }

  @Test
  @DisplayName(
      "L3.7 une nouvelle alerte est enrichie (nom, service, source, type) et porte sa preuve")
  void creationEnrichie() {
    assertThat(rapprocher(T1, DATE_REFERENCE)).isEqualTo(new CompteurAlertes(1, 0));

    Alerte a = alertes.findByEtablissementId(etab).getFirst();
    assertThat(a.getStatut()).isEqualTo(StatutAlerte.NOUVELLE);
    assertThat(a.getSujetType()).isEqualTo(TypeSujet.ACCES);
    assertThat(a.getSujetIdSource()).isEqualTo("A-1");
    assertThat(a.getPersonneNom()).isEqualTo("Awa Ndiaye");
    assertThat(a.getPersonneService()).isEqualTo("Urgences");
    assertThat(a.getHorodatageEvenement()).isEqualTo(T1);
    assertThat(a.getGravite()).isEqualTo(Gravite.CRITIQUE);
    assertThat(a.getPremiereDetectionLe()).isEqualTo(DATE_REFERENCE);
    assertThat(a.getPreuve())
        .containsEntry("code", "A07")
        .containsEntry("versionRequete", a07.sha256())
        .containsEntry("fichier", a07.fichier())
        .containsKey("variables");
    @SuppressWarnings("unchecked")
    Map<String, Object> personne =
        (Map<String, Object>)
            ((Map<String, Object>) a.getPreuve().get("variables")).get("personne");
    assertThat(personne).containsEntry("type", "iri").containsEntry("libelle", "Awa Ndiaye");
    assertThat(evenements.findByAlerteIdOrderByHorodatageAscIdAsc(a.getId()))
        .extracting(EvenementAlerte::getType)
        .containsExactly(TypeEvenement.CREATION);
  }

  @Test
  @DisplayName("EF-DET-03 une exécution répétée ne duplique pas l'alerte ouverte")
  void redetectionSansDoublon() {
    rapprocher(T1, DATE_REFERENCE);
    Instant plusTard = DATE_REFERENCE.plusSeconds(3600);

    assertThat(rapprocher(T1, plusTard)).isEqualTo(new CompteurAlertes(0, 1));

    List<Alerte> liste = alertes.findByEtablissementId(etab);
    assertThat(liste).hasSize(1);
    assertThat(liste.getFirst().getDerniereDetectionLe()).isEqualTo(plusTard);
    assertThat(liste.getFirst().getPremiereDetectionLe()).isEqualTo(DATE_REFERENCE);
  }

  @Test
  @DisplayName(
      "EF-DET-03 une alerte close réapparue n'est rouverte que si l'événement est plus récent")
  void alerteClose() {
    rapprocher(T1, DATE_REFERENCE);
    Alerte a = alertes.findByEtablissementId(etab).getFirst();
    Instant cloture = DATE_REFERENCE.plusSeconds(6 * 3600);
    jdbc.update(
        "update alerte set statut = 'CLOTUREE', qualification = 'LEGITIME' where id = ?",
        a.getId());
    jdbc.update(
        "insert into evenement_alerte (alerte_id, type, acteur, horodatage, statut_avant,"
            + " statut_apres) values (?, 'CLOTURE', 'dpo', ?, 'NOUVELLE', 'CLOTUREE')",
        a.getId(),
        java.sql.Timestamp.from(cloture));

    // Même événement (antérieur à la clôture) : l'alerte reste close.
    assertThat(rapprocher(T1, DATE_REFERENCE)).isEqualTo(new CompteurAlertes(0, 1));
    assertThat(alertes.findById(a.getId()).orElseThrow().getStatut())
        .isEqualTo(StatutAlerte.CLOTUREE);

    // Événement postérieur à la clôture : la même alerte est rouverte, sans doublon.
    Instant recent = DATE_REFERENCE.plusSeconds(86_400);
    assertThat(rapprocher(recent, recent.plusSeconds(3600))).isEqualTo(new CompteurAlertes(1, 0));
    Alerte rouverte = alertes.findById(a.getId()).orElseThrow();
    assertThat(rouverte.getStatut()).isEqualTo(StatutAlerte.NOUVELLE);
    assertThat(rouverte.getQualification()).isNull();
    assertThat(rouverte.getHorodatageEvenement()).isEqualTo(recent);
    assertThat(alertes.findByEtablissementId(etab)).hasSize(1);
    assertThat(evenements.findByAlerteIdOrderByHorodatageAscIdAsc(a.getId()))
        .extracting(EvenementAlerte::getType)
        .containsExactly(TypeEvenement.CREATION, TypeEvenement.CLOTURE, TypeEvenement.REDETECTION);
  }

  @Test
  @DisplayName(
      "Un sujet sur plusieurs lignes (A06, une par jour) donne une alerte, la plus récente")
  void plusieursLignesUnSujet() {
    Instant t2 = T1.plusSeconds(86_400);
    CompteurAlertes c =
        service.rapprocher(
            etab,
            a07,
            Gravite.MOYENNE,
            Map.of(),
            List.of(resultat(T1), resultat(t2)),
            modele,
            null,
            DATE_REFERENCE);

    assertThat(c).isEqualTo(new CompteurAlertes(1, 0));
    assertThat(alertes.findByEtablissementId(etab).getFirst().getHorodatageEvenement())
        .isEqualTo(t2);
  }
}
