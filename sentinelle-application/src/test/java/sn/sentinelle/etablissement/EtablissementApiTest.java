package sn.sentinelle.etablissement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/** L3.3 : création d'établissement (EF-ADM-01), clé de pseudonymisation chiffrée. */
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"etab-creation", "inconnu"})
class EtablissementApiTest extends IntegrationTest {

  @Autowired private EtablissementRepository depot;
  @Autowired private ChiffrementCles chiffrement;
  @Autowired private EtablissementService service;

  @Test
  @DisplayName("EF-ADM-01 créer un établissement : 201, valeurs par défaut, clé stockée chiffrée")
  void creer() throws Exception {
    mvc.perform(
            post("/api/v1/etablissements")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"etab-creation\",\"nom\":\"Hôpital de test\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.code").value("etab-creation"))
        .andExpect(jsonPath("$.fuseau").value("Africa/Dakar"))
        .andExpect(jsonPath("$.conservationMois").value(24));

    Etablissement cree = depot.findByCode("etab-creation").orElseThrow();
    byte[] stockee = cree.getClePseudoChiffree();
    byte[] cle = chiffrement.dechiffrer(stockee, "etab-creation");
    assertThat(cle).hasSize(32);
    assertThat(stockee).hasSize(1 + 12 + 32 + 16);
    assertThat(java.util.Arrays.equals(stockee, 13, 45, cle, 0, 32)).isFalse();
    assertThat(service.pseudonymiseur(cree).pseudonymiser("123456")).startsWith("HX-");

    mvc.perform(get("/api/v1/etablissements"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.code == 'etab-creation')].nom").value("Hôpital de test"));
  }

  @Test
  @DisplayName("Un code déjà pris donne 409 en application/problem+json")
  void doublon() throws Exception {
    String corps = "{\"code\":\"etab-doublon\",\"nom\":\"A\"}";
    mvc.perform(
            post("/api/v1/etablissements").contentType(MediaType.APPLICATION_JSON).content(corps))
        .andExpect(status().isCreated());
    mvc.perform(
            post("/api/v1/etablissements").contentType(MediaType.APPLICATION_JSON).content(corps))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.detail").value("L'établissement « etab-doublon » existe déjà."));
  }

  @Test
  @DisplayName("Code hors motif, nom absent ou fuseau inconnu : 422")
  void validation() throws Exception {
    for (String corps :
        new String[] {
          "{\"code\":\"Majuscules\",\"nom\":\"A\"}",
          "{\"code\":\"etab-sans-nom\"}",
          "{\"code\":\"etab-fuseau\",\"nom\":\"A\",\"fuseau\":\"Mars/Olympus\"}",
          "{\"code\":\"etab-conservation\",\"nom\":\"A\",\"conservationMois\":0}"
        }) {
      mvc.perform(
              post("/api/v1/etablissements").contentType(MediaType.APPLICATION_JSON).content(corps))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
  }

  @Test
  @DisplayName("Établissement inconnu : 404")
  void inconnu() throws Exception {
    mvc.perform(get("/api/v1/etablissements/inconnu/lots"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
  }
}
