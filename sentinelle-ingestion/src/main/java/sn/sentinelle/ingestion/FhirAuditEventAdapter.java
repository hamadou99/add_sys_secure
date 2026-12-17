package sn.sentinelle.ingestion;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * Adaptateur FHIR R4 {@code AuditEvent} → lignes de {@code acces.csv} (L2.6, EF-ING-02, mapping
 * {@code docs/04} §5). Accepte un {@code Bundle} JSON, un {@code AuditEvent} seul ou un fichier
 * NDJSON d'{@code AuditEvent}. Jackson simple : seuls les champs du mapping sont lus. Un événement
 * inexploitable est écarté avec un avertissement ; le CSV produit passe ensuite par l'ingestion
 * pivot habituelle (validation, références, mapping RDF).
 */
public final class FhirAuditEventAdapter {

  static final String SYSTEME_CATEGORIE_SUFFIXE = "/sentinelle/categorie";
  static final String SYSTEME_ACT_REASON = "http://terminology.hl7.org/CodeSystem/v3-ActReason";
  static final String CATEGORIE_DEFAUT = "donnees_cliniques";

  private static final ObjectMapper JSON =
      new ObjectMapper().enable(JsonParser.Feature.INCLUDE_SOURCE_IN_LOCATION);

  private final Pseudonymiseur pseudonymiseur;

  public FhirAuditEventAdapter(Pseudonymiseur pseudonymiseur) {
    this.pseudonymiseur = pseudonymiseur;
  }

  /** Lignes produites et avertissements destinés au rapport du lot. */
  public record Resultat(List<Map<String, String>> lignes, List<String> avertissements) {

    /** Les lignes au format {@code acces.csv} (UTF-8, « ; », en-tête compris). */
    public String versCsv() {
      StringWriter sortie = new StringWriter();
      CSVFormat format =
          CSVFormat.DEFAULT
              .builder()
              .setDelimiter(';')
              .setRecordSeparator("\n")
              .setHeader(TypeFichier.ACCES.colonnes().toArray(String[]::new))
              .get();
      try (CSVPrinter csv = new CSVPrinter(sortie, format)) {
        for (Map<String, String> ligne : lignes) {
          csv.printRecord(TypeFichier.ACCES.colonnes().stream().map(ligne::get).toList());
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      return sortie.toString();
    }

    /** Le CSV sous forme de flux, prêt pour {@link IngesteurPivot#ingerer}. */
    public InputStream versFlux() {
      return new ByteArrayInputStream(versCsv().getBytes(StandardCharsets.UTF_8));
    }
  }

  /**
   * Convertit un {@code Bundle}, un {@code AuditEvent} ou du NDJSON ; le flux est fermé.
   *
   * @throws FichierRefuseException si le contenu n'est pas du JSON lisible
   */
  public Resultat convertir(InputStream flux) {
    List<Map<String, String>> lignes = new ArrayList<>();
    List<String> avertissements = new ArrayList<>();
    try (flux;
        MappingIterator<JsonNode> ressources = JSON.readerFor(JsonNode.class).readValues(flux)) {
      int rang = 0;
      while (ressources.hasNext()) {
        JsonNode ressource = ressources.next();
        rang++;
        String type = ressource.path("resourceType").asText();
        if ("Bundle".equals(type)) {
          for (JsonNode entree : ressource.path("entry")) {
            traiter(entree.path("resource"), "entrée du Bundle", lignes, avertissements);
          }
        } else {
          traiter(ressource, "ressource n° " + rang, lignes, avertissements);
        }
      }
    } catch (IOException | RuntimeException e) {
      if (e instanceof FichierRefuseException f) {
        throw f;
      }
      throw new FichierRefuseException(
          "Contenu FHIR illisible : JSON ou NDJSON d'AuditEvent attendu.", e);
    }
    return new Resultat(List.copyOf(lignes), List.copyOf(avertissements));
  }

  private void traiter(
      JsonNode ressource,
      String position,
      List<Map<String, String>> lignes,
      List<String> avertissements) {
    String type = ressource.path("resourceType").asText();
    if (!"AuditEvent".equals(type)) {
      avertissements.add(
          "Ressource ignorée (" + position + ") : « " + type + " » au lieu d'AuditEvent.");
      return;
    }
    String id = texte(ressource.path("id"));
    List<String> notes = new ArrayList<>();
    try {
      lignes.add(ligne(ressource, id, notes));
      avertissements.addAll(notes);
    } catch (EvenementInexploitable e) {
      avertissements.add(
          "AuditEvent " + (id == null ? "sans id" : id) + " écarté : " + e.getMessage());
    }
  }

  private Map<String, String> ligne(JsonNode ev, String id, List<String> avertissements) {
    if (id == null) {
      throw new EvenementInexploitable("identifiant (id) absent.");
    }
    JsonNode agent =
        premier(ev.path("agent"), a -> a.path("requestor").asBoolean(false))
            .orElseThrow(() -> new EvenementInexploitable("aucun agent demandeur (requestor)."));
    JsonNode patient =
        premier(ev.path("entity"), FhirAuditEventAdapter::estEntitePatient)
            .orElseThrow(() -> new EvenementInexploitable("aucune entité patient."));

    Map<String, String> l = new LinkedHashMap<>();
    TypeFichier.ACCES.colonnes().forEach(c -> l.put(c, ""));
    l.put("acces_id", id);
    l.put("horodatage", horodatage(texte(ev.path("recorded"))));
    l.put("personne_id", personne(agent.path("who")));
    l.put("compte_id", vide(texte(agent.path("altId"))));
    l.put("patient_pseudo", pseudonymiseur.pseudonymiser(pseudoBrut(patient)));
    l.put("categorie_id", categorie(ev, patient, id, avertissements));
    l.put("action", action(ev));
    l.put("contexte", urgence(ev) ? "URGENCE" : "NORMAL");
    l.put("decision", "0".equals(texte(ev.path("outcome"))) ? "ACCORDE" : "REFUSE");
    l.put("justification", vide(justification(agent, ev)));
    l.put("poste", vide(texte(agent.path("network").path("address"))));
    return l;
  }

  private static boolean estEntitePatient(JsonNode e) {
    return "1".equals(texte(e.path("type").path("code")))
        || Optional.ofNullable(texte(e.path("what").path("reference")))
            .filter(r -> r.startsWith("Patient/"))
            .isPresent();
  }

  private static String horodatage(String recorded) {
    if (recorded == null) {
      throw new EvenementInexploitable("date d'enregistrement (recorded) absente.");
    }
    try {
      return OffsetDateTime.parse(recorded).toInstant().toString();
    } catch (DateTimeParseException e) {
      throw new EvenementInexploitable("date d'enregistrement « " + recorded + " » illisible.");
    }
  }

  private static String personne(JsonNode who) {
    String valeur = texte(who.path("identifier").path("value"));
    if (valeur == null) {
      String reference = texte(who.path("reference"));
      if (reference != null) {
        valeur = reference.substring(reference.lastIndexOf('/') + 1);
      }
    }
    if (valeur == null || valeur.isEmpty()) {
      throw new EvenementInexploitable("demandeur sans identifiant (who).");
    }
    return valeur;
  }

  private static String pseudoBrut(JsonNode entite) {
    String valeur = texte(entite.path("what").path("identifier").path("value"));
    if (valeur == null) {
      String reference = texte(entite.path("what").path("reference"));
      if (reference != null && reference.startsWith("Patient/")) {
        valeur = reference.substring("Patient/".length());
      }
    }
    if (valeur == null || valeur.isBlank()) {
      throw new EvenementInexploitable("patient sans identifiant.");
    }
    return valeur;
  }

  private static String categorie(
      JsonNode ev, JsonNode patient, String id, List<String> avertissements) {
    List<JsonNode> entites = new ArrayList<>();
    entites.add(patient);
    ev.path("entity").forEach(entites::add);
    for (JsonNode entite : entites) {
      for (JsonNode label : entite.path("securityLabel")) {
        String systeme = texte(label.path("system"));
        String code = texte(label.path("code"));
        if (systeme != null && systeme.endsWith(SYSTEME_CATEGORIE_SUFFIXE) && code != null) {
          return code;
        }
      }
    }
    avertissements.add(
        "AuditEvent "
            + id
            + " : catégorie de données absente, « "
            + CATEGORIE_DEFAUT
            + " » retenue par défaut.");
    return CATEGORIE_DEFAUT;
  }

  private static String action(JsonNode ev) {
    for (JsonNode sousType : ev.path("subtype")) {
      if ("export".equals(texte(sousType.path("code")))) {
        return "export";
      }
    }
    String code = texte(ev.path("action"));
    return switch (code == null ? "" : code) {
      case "R" -> "read";
      case "U", "C" -> "modify";
      case "E" -> "export";
      default ->
          throw new EvenementInexploitable(
              "action « " + code + " » sans équivalent dans le pivot (R, C, U, E).");
    };
  }

  private static boolean urgence(JsonNode ev) {
    for (JsonNode motif : ev.path("purposeOfEvent")) {
      for (JsonNode codage : motif.path("coding")) {
        String code = texte(codage.path("code"));
        if (SYSTEME_ACT_REASON.equals(texte(codage.path("system")))
            && ("ETREAT".equals(code) || "BTG".equals(code))) {
          return true;
        }
      }
    }
    return false;
  }

  private static String justification(JsonNode agent, JsonNode ev) {
    for (JsonNode usage : agent.path("purposeOfUse")) {
      String t = texte(usage.path("text"));
      if (t != null) {
        return t;
      }
    }
    for (JsonNode entite : ev.path("entity")) {
      for (JsonNode detail : entite.path("detail")) {
        if ("justification".equals(texte(detail.path("type")))) {
          return texte(detail.path("valueString"));
        }
      }
    }
    return null;
  }

  private static Optional<JsonNode> premier(JsonNode tableau, Predicate<JsonNode> condition) {
    return StreamSupport.stream(tableau.spliterator(), false).filter(condition).findFirst();
  }

  private static String texte(JsonNode n) {
    return n == null || n.isMissingNode() || n.isNull() ? null : n.asText();
  }

  private static String vide(String valeur) {
    return valeur == null ? "" : valeur;
  }

  /** Événement à écarter (motif en français). */
  private static final class EvenementInexploitable extends RuntimeException {
    private static final long serialVersionUID = 1L;

    EvenementInexploitable(String motif) {
      super(motif, null, false, false);
    }
  }
}
