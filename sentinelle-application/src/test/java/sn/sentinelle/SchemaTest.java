package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.journal.ResultatJournal;

/** L3.1 : schéma Flyway de docs/04 §6 ; journal d'audit de l'outil en ajout seul. */
class SchemaTest extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private JournalAuditService journal;

  @Test
  @DisplayName("Les huit tables de docs/04 §6 existent")
  void tables() {
    assertThat(
            jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public'"
                    + " and table_name <> 'flyway_schema_history'",
                String.class))
        .containsExactlyInAnyOrder(
            "etablissement",
            "lot_ingestion",
            "regle_detection",
            "parametre_detection",
            "execution_detection",
            "alerte",
            "evenement_alerte",
            "journal_audit_outil");
  }

  @Test
  @DisplayName("journal_audit_outil : ajout accepté, UPDATE, DELETE et TRUNCATE refusés")
  void journalEnAjoutSeul() {
    // Entrée écrite par le service (chaînée) : la base est partagée par toutes les classes de
    // test, une ligne au hachage arbitraire romprait la chaîne vérifiée par JournalAuditTest.
    journal.ecrire("test", null, "LECTURE_ALERTE", null, null, ResultatJournal.SUCCES);

    assertThatThrownBy(() -> jdbc.update("update journal_audit_outil set utilisateur = 'pirate'"))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("ajout seul");
    assertThatThrownBy(() -> jdbc.update("delete from journal_audit_outil"))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("ajout seul");
    assertThatThrownBy(() -> jdbc.execute("truncate journal_audit_outil"))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("ajout seul");
    assertThat(jdbc.queryForObject("select count(*) from journal_audit_outil", Long.class))
        .isPositive();
  }
}
