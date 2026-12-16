package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.junit.jupiter.api.Test;

/** Durée effective des sessions, y compris à cheval sur deux mois (docs/05 §4, B06). */
class DureeSessionEnricherTest {

  private final Model modele = ModelFactory.createDefaultModel();

  @Test
  void calculeLaDureeDUneSessionACheValSurDeuxMois() {
    Resource s = session("2026-11-30T23:00:00Z", "2026-12-01T04:30:00Z");
    assertThat(DureeSessionEnricher.enrichir(modele)).isEqualTo(1);
    assertThat(duree(s)).isEqualTo(330);
  }

  @Test
  void arrondiALaMinuteInferieureEtLitLesDatesSansFuseauEnUtc() {
    Resource s = session("2026-11-12T22:00:00", "2026-11-12T22:10:59");
    DureeSessionEnricher.enrichir(modele);
    assertThat(duree(s)).isEqualTo(10);
  }

  @Test
  void remplaceUneDureeExistante() {
    Resource s = session("2026-11-12T22:00:00Z", "2026-11-12T23:00:00Z");
    s.addLiteral(DureeSessionEnricher.DUREE_EFFECTIVE_MINUTES, 5L);
    DureeSessionEnricher.enrichir(modele);
    DureeSessionEnricher.enrichir(modele);
    assertThat(s.listProperties(DureeSessionEnricher.DUREE_EFFECTIVE_MINUTES).toList()).hasSize(1);
    assertThat(duree(s)).isEqualTo(60);
  }

  @Test
  void ignoreLesSujetsQuiNeSontPasDesSessionsCompletes() {
    Resource sansCompte = modele.createResource("urn:acces");
    sansCompte.addProperty(DureeSessionEnricher.ENDED_AT_TIME, date("2026-11-12T23:00:00Z"));
    Resource sansDebut = modele.createResource("urn:session-sans-debut");
    sansDebut.addProperty(DureeSessionEnricher.VIA_COMPTE, modele.createResource("urn:compte"));
    sansDebut.addProperty(DureeSessionEnricher.ENDED_AT_TIME, date("2026-11-12T23:00:00Z"));

    assertThat(DureeSessionEnricher.enrichir(modele)).isZero();
    assertThat(modele.contains(null, DureeSessionEnricher.DUREE_EFFECTIVE_MINUTES)).isFalse();
  }

  private Resource session(String debut, String fin) {
    return modele
        .createResource("urn:session:" + modele.size())
        .addProperty(DureeSessionEnricher.VIA_COMPTE, modele.createResource("urn:compte"))
        .addProperty(DureeSessionEnricher.STARTED_AT_TIME, date(debut))
        .addProperty(DureeSessionEnricher.ENDED_AT_TIME, date(fin));
  }

  private org.apache.jena.rdf.model.RDFNode date(String lexical) {
    return JeuCours.dateTime(lexical);
  }

  private static int duree(Resource s) {
    return s.getProperty(DureeSessionEnricher.DUREE_EFFECTIVE_MINUTES).getInt();
  }
}
