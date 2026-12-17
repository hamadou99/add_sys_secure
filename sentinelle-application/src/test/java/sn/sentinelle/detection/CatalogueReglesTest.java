package sn.sentinelle.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;

/** L3.5 : catalogue synchronisé au démarrage ; EF-DET-05 : paramètres par établissement. */
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"regles", "regles-invalides"})
class CatalogueReglesTest extends IntegrationTest {

  @Autowired private RegleDetectionRepository regles;
  @Autowired private ActifsSemantiques actifs;
  @Autowired private CatalogueReglesInitializer initialiseur;
  @Autowired private JdbcTemplate jdbc;

  @Test
  @DisplayName("L3.5 regle_detection reprend code, volet, libellé, gravité et version des fichiers")
  void catalogueSynchronise() {
    assertThat(regles.count()).isEqualTo(15);
    for (DefinitionDetection d : actifs.detections().values()) {
      RegleDetection r = regles.findById(d.code()).orElseThrow();
      assertThat(r.getLibelle()).isEqualTo(d.libelle());
      assertThat(r.getGraviteDefaut()).isEqualTo(d.gravite());
      assertThat(r.getVersionRequete()).isEqualTo(d.sha256());
      assertThat(r.getVolet()).isEqualTo(d.code().substring(0, 1));
    }
  }

  @Test
  @DisplayName("L3.5 une ligne périmée est corrigée au démarrage suivant ; sinon rien ne change")
  void versionMiseAJour() {
    jdbc.update(
        "update regle_detection set version_requete = repeat('0', 64), libelle = 'ancien'"
            + " where code = 'B07'");

    assertThat(initialiseur.synchroniser()).isEqualTo(1);
    assertThat(regles.findById("B07").orElseThrow().getVersionRequete())
        .isEqualTo(actifs.detection("B07").sha256());
    assertThat(initialiseur.synchroniser()).isZero();
  }

  @Test
  @DisplayName("EF-DET-05 lire et modifier activation, gravité et paramètres d'une détection")
  void parametres() throws Exception {
    new JeuEchantillon(mvc, json).creerEtablissement("regles");

    mvc.perform(get("/api/v1/etablissements/regles/regles"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(15))
        .andExpect(jsonPath("$[?(@.code == 'A06')].parametres.seuil").value(50))
        .andExpect(jsonPath("$[?(@.code == 'B07')].parametres.joursInactivite").value(90))
        .andExpect(jsonPath("$[?(@.code == 'A01')].actif").value(true));

    mvc.perform(
            put("/api/v1/etablissements/regles/regles/A06")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"actif\":false,\"gravite\":\"ELEVEE\",\"parametres\":{\"seuil\":5}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.actif").value(false))
        .andExpect(jsonPath("$.gravite").value("ELEVEE"))
        .andExpect(jsonPath("$.graviteDefaut").value("MOYENNE"))
        .andExpect(jsonPath("$.parametres.seuil").value(5));

    // Une modification partielle garde les autres réglages.
    mvc.perform(
            put("/api/v1/etablissements/regles/regles/A06")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"actif\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.actif").value(true))
        .andExpect(jsonPath("$.gravite").value("ELEVEE"))
        .andExpect(jsonPath("$.parametres.seuil").value(5));
  }

  @Test
  @DisplayName("EF-DET-05 paramètre inconnu, non entier ou nul : 422 ; détection inconnue : 404")
  void parametresInvalides() throws Exception {
    new JeuEchantillon(mvc, json).creerEtablissement("regles-invalides");
    for (String corps :
        new String[] {
          "{\"parametres\":{\"seuil\":5}}", // A01 n'a pas de seuil
        }) {
      mvc.perform(
              put("/api/v1/etablissements/regles-invalides/regles/A01")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(corps))
          .andExpect(status().isUnprocessableEntity());
    }
    for (String corps :
        new String[] {
          "{\"parametres\":{\"seuil\":0}}",
          "{\"parametres\":{\"seuil\":2.5}}",
          "{\"parametres\":{\"seuil\":\"cinq\"}}",
          "{\"gravite\":\"ENORME\"}"
        }) {
      mvc.perform(
              put("/api/v1/etablissements/regles-invalides/regles/A06")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(corps))
          .andExpect(status().is4xxClientError());
    }
    mvc.perform(
            put("/api/v1/etablissements/regles-invalides/regles/A99")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"actif\":false}"))
        .andExpect(status().isNotFound());
  }
}
