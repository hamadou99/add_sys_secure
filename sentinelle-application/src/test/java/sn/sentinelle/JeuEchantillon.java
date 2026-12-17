package sn.sentinelle;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import sn.sentinelle.ingestion.TypeFichier;

/** Dépôt de fichiers par l'API, et jeu pivot {@code data/samples/pivot}. */
public final class JeuEchantillon {

  public static final Path ECHANTILLON = Path.of("..", "data", "samples", "pivot");
  static final Set<String> TERMINAUX = Set.of("IMPORTE", "IMPORTE_AVEC_REJETS", "REFUSE", "ECHEC");

  private final MockMvc mvc;
  private final ObjectMapper json;

  public JeuEchantillon(MockMvc mvc, ObjectMapper json) {
    this.mvc = mvc;
    this.json = json;
  }

  public static byte[] fichier(TypeFichier type) {
    try {
      return Files.readAllBytes(ECHANTILLON.resolve(type.chemin()));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public void creerEtablissement(String code) throws Exception {
    mvc.perform(
            post("/api/v1/etablissements")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"nom\":\"Établissement " + code + "\"}"))
        .andExpect(status().isCreated());
  }

  /** Dépose un fichier (202) et renvoie l'identifiant du lot. */
  public String deposer(String etab, String type, String nom, byte[] contenu) throws Exception {
    JsonNode lot =
        json.readTree(
            mvc.perform(
                    multipart("/api/v1/etablissements/{etab}/lots", etab)
                        .file(new MockMultipartFile("fichier", nom, "text/csv", contenu))
                        .param("type", type))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    return lot.get("id").asText();
  }

  public String deposer(String etab, String type, String nom, String contenu) throws Exception {
    return deposer(etab, type, nom, contenu.getBytes(StandardCharsets.UTF_8));
  }

  public JsonNode lot(String etab, String id) {
    try {
      return json.readTree(
          mvc.perform(get("/api/v1/etablissements/{etab}/lots/{id}", etab, id))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** Attend la fin du traitement d'un lot et le renvoie. */
  public JsonNode attendreLot(String etab, String id) {
    return IntegrationTest.attendre(
        () -> lot(etab, id), l -> TERMINAUX.contains(l.get("statut").asText()));
  }

  /** Dépose tout le jeu pivot dans l'ordre de dépôt et attend chaque lot. */
  public void deposerTout(String etab) throws Exception {
    for (TypeFichier type : TypeFichier.values()) {
      String id = deposer(etab, type.name(), type.chemin(), fichier(type));
      JsonNode lot = attendreLot(etab, id);
      if (!lot.get("statut").asText().equals("IMPORTE")) {
        throw new AssertionError(type + " non importé : " + lot);
      }
    }
  }
}
