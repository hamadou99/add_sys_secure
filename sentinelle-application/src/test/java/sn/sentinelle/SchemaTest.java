package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** L3.1 : schéma Flyway de docs/04 §6 ; journal d'audit de l'outil en ajout seul. */
class SchemaTest extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;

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
  @DisplayName("journal_audit_outil : INSERT accepté, UPDATE, DELETE et TRUNCATE refusés")
  void journalEnAjoutSeul() {
    jdbc.update(
        "insert into journal_audit_outil (utilisateur, action, resultat, hachage_precedent, hachage)"
            + " values ('test', 'LECTURE_ALERTE', 'SUCCES', repeat('0', 64), repeat('a', 64))");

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
