package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** L2.6 : FHIR R4 {@code AuditEvent} → {@code acces.csv} ({@code docs/04} §5). */
class FhirAuditEventAdapterTest {

  static final Path EXEMPLE = Path.of("..", "data", "samples", "fhir", "auditevent-A-0006.json");

  private final FhirAuditEventAdapter adaptateur =
      new FhirAuditEventAdapter(JeuPivot.pseudonymiseur());

  private static String ligneDuPivot(String accesId) throws IOException {
    return Files.readAllLines(JeuPivot.ECHANTILLON.resolve("acces.csv"), StandardCharsets.UTF_8)
        .stream()
        .filter(l -> l.startsWith(accesId + ";"))
        .findFirst()
        .orElseThrow();
  }

  private FhirAuditEventAdapter.Resultat convertir(String json) {
    return adaptateur.convertir(JeuPivot.flux(json));
  }

  @Test
  @DisplayName("EF-ING-02 auditevent-A-0006.json donne exactement la ligne A-0006 du pivot")
  void exempleDonneLaLigneDuPivot() throws IOException {
    FhirAuditEventAdapter.Resultat r;
    try (InputStream flux = Files.newInputStream(EXEMPLE)) {
      r = adaptateur.convertir(flux);
    }
    assertThat(r.avertissements()).isEmpty();
    String[] csv = r.versCsv().split("\n");
    assertThat(csv).hasSize(2);
    assertThat(csv[0]).isEqualTo(String.join(";", TypeFichier.ACCES.colonnes()));
    assertThat(csv[1]).isEqualTo(ligneDuPivot("A-0006"));
  }

  @Test
  @DisplayName("Le CSV produit passe l'ingestion pivot habituelle")
  void csvIngerable() throws IOException {
    String evenement = Files.readString(EXEMPLE);
    FhirAuditEventAdapter.Resultat r = convertir(evenement);
    ContexteIngestion contexte =
        new ContexteIngestion(JeuPivot.IRI, JeuPivot.ingerer(JeuPivot.ECHANTILLON).faits());
    ResultatIngestion ingestion =
        new IngesteurPivot(JeuPivot.pseudonymiseur())
            .ingerer(TypeFichier.ACCES, r.versFlux(), contexte);
    assertThat(ingestion.statut()).isEqualTo(StatutIngestion.IMPORTE);
    assertThat(ingestion.nbTriplets()).isPositive();
  }

  @Test
  void bundleEtNdjson() throws IOException {
    String evenement = Files.readString(EXEMPLE).replace("\n", " ");
    String autre = evenement.replace("\"A-0006\"", "\"A-0100\"");
    String bundle =
        "{\"resourceType\":\"Bundle\",\"type\":\"collection\",\"entry\":[{\"resource\":"
            + evenement
            + "},{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"x\"}},{\"resource\":"
            + autre
            + "}]}";
    FhirAuditEventAdapter.Resultat r = convertir(bundle);
    assertThat(r.lignes()).extracting(l -> l.get("acces_id")).containsExactly("A-0006", "A-0100");
    assertThat(r.avertissements()).singleElement().asString().contains("« Patient »");

    FhirAuditEventAdapter.Resultat nd = convertir(evenement + "\n" + autre + "\n");
    assertThat(nd.lignes()).extracting(l -> l.get("acces_id")).containsExactly("A-0006", "A-0100");
  }

  @Test
  @DisplayName("EF-ING-07 référence Patient/… en clair pseudonymisée ; règles de conversion")
  void reglesDeConversion() {
    String json =
        """
        {"resourceType":"AuditEvent","id":"A-1","action":"U","recorded":"2026-11-18T04:12:00+01:00",
         "outcome":"4",
         "subtype":[{"code":"update"}],
         "purposeOfEvent":[{"coding":[{"system":"http://terminology.hl7.org/CodeSystem/v3-ActReason","code":"BTG"}]}],
         "agent":[{"who":{"reference":"Practitioner/P-AUTRE"},"requestor":false},
                  {"who":{"reference":"Practitioner/P-MED-01"},"requestor":true}],
         "entity":[{"what":{"reference":"Patient/PAT-000042"},
                    "detail":[{"type":"justification","valueString":"Contrôle"}]}]}
        """;
    FhirAuditEventAdapter.Resultat r = convertir(json);
    Map<String, String> l = r.lignes().get(0);
    assertThat(l.get("horodatage")).isEqualTo("2026-11-18T03:12:00Z");
    assertThat(l.get("personne_id")).isEqualTo("P-MED-01");
    assertThat(l.get("compte_id")).isEmpty();
    assertThat(l.get("patient_pseudo"))
        .isEqualTo(JeuPivot.pseudonymiseur().pseudonymiser("PAT-000042"))
        .startsWith("HX-");
    assertThat(l.get("action")).isEqualTo("modify");
    assertThat(l.get("contexte")).isEqualTo("URGENCE");
    assertThat(l.get("decision")).isEqualTo("REFUSE");
    assertThat(l.get("justification")).isEqualTo("Contrôle");
    assertThat(l.get("categorie_id")).isEqualTo("donnees_cliniques");
    assertThat(r.avertissements())
        .singleElement()
        .asString()
        .contains("A-1")
        .contains("« donnees_cliniques » retenue par défaut");
  }

  @Test
  void actions() {
    assertThat(action("\"action\":\"R\",\"subtype\":[{\"code\":\"export\"}]")).isEqualTo("export");
    assertThat(action("\"action\":\"C\"")).isEqualTo("modify");
    assertThat(action("\"action\":\"E\"")).isEqualTo("export");
    assertThat(action("\"action\":\"R\"")).isEqualTo("read");
  }

  private String action(String champs) {
    String json =
        "{\"resourceType\":\"AuditEvent\",\"id\":\"A-2\","
            + champs
            + ",\"recorded\":\"2026-11-18T03:12:00Z\",\"outcome\":\"0\","
            + "\"agent\":[{\"who\":{\"identifier\":{\"value\":\"P-MED-01\"}},\"requestor\":true}],"
            + "\"entity\":[{\"type\":{\"code\":\"1\"},\"what\":{\"identifier\":{\"value\":\"HX-0001\"}}}]}";
    List<Map<String, String>> lignes = convertir(json).lignes();
    assertThat(lignes).hasSize(1);
    assertThat(lignes.get(0).get("contexte")).isEqualTo("NORMAL");
    assertThat(lignes.get(0).get("decision")).isEqualTo("ACCORDE");
    return lignes.get(0).get("action");
  }

  @Test
  @DisplayName("Un événement inexploitable est écarté avec un avertissement")
  void evenementsEcartes() {
    String base =
        "{\"resourceType\":\"AuditEvent\",\"id\":\"A-3\",\"action\":\"R\",\"recorded\":\"2026-11-18T03:12:00Z\","
            + "\"agent\":[{\"who\":{\"identifier\":{\"value\":\"P-MED-01\"}},\"requestor\":true}],"
            + "\"entity\":[{\"type\":{\"code\":\"1\"},\"what\":{\"identifier\":{\"value\":\"HX-0001\"}}}]}";
    assertThat(ecarte(base.replace("\"action\":\"R\"", "\"action\":\"D\"")))
        .contains("action « D »");
    assertThat(ecarte(base.replace("\"requestor\":true", "\"requestor\":false")))
        .contains("aucun agent demandeur");
    assertThat(ecarte(base.replace("\"code\":\"1\"", "\"code\":\"2\"")))
        .contains("aucune entité patient");
    assertThat(ecarte(base.replace("\"id\":\"A-3\",", ""))).contains("sans id").contains("id");
    assertThat(ecarte(base.replace("2026-11-18T03:12:00Z", "hier"))).contains("« hier » illisible");
    assertThat(ecarte(base.replace("\"recorded\":\"2026-11-18T03:12:00Z\",", "")))
        .contains("recorded");
    assertThat(ecarte(base.replace("{\"identifier\":{\"value\":\"P-MED-01\"}}", "{}")))
        .contains("demandeur sans identifiant");
    assertThat(ecarte(base.replace("{\"identifier\":{\"value\":\"HX-0001\"}}", "{}")))
        .contains("patient sans identifiant");
  }

  private String ecarte(String json) {
    FhirAuditEventAdapter.Resultat r = convertir(json);
    assertThat(r.lignes()).isEmpty();
    return r.avertissements().get(0);
  }

  @Test
  void jsonIlisibleRefuse() {
    assertThatThrownBy(() -> convertir("{pas du json"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Contenu FHIR illisible");
  }
}
