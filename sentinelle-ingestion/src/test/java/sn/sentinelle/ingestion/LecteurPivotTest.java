package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** L2.1 : lecture en flux, en-têtes exacts, refus du fichier entier. */
class LecteurPivotTest {

  private static List<LigneBrute> lire(TypeFichier type, String contenu) {
    try (Stream<LigneBrute> lignes = LecteurPivot.lire(type, JeuPivot.flux(contenu))) {
      return lignes.toList();
    }
  }

  @ParameterizedTest
  @EnumSource(TypeFichier.class)
  @DisplayName("Chaque fichier de l'échantillon a les en-têtes exacts de son type")
  void echantillonLisible(TypeFichier type) throws IOException {
    try (InputStream flux = Files.newInputStream(JeuPivot.ECHANTILLON.resolve(type.chemin()));
        Stream<LigneBrute> lignes = LecteurPivot.lire(type, flux)) {
      assertThat(lignes.toList())
          .isNotEmpty()
          .allMatch(l -> l.nbChamps() == type.colonnes().size());
    }
  }

  @Test
  void numerosDeLigneEtValeurs() {
    List<LigneBrute> lignes =
        lire(TypeFichier.SYSTEMES, "libelle;systeme_id\nDPI;dpi\n\n\"Base; « DPI »\";base_dpi\n");
    assertThat(lignes).hasSize(2);
    assertThat(lignes.get(0).numero()).isEqualTo(2);
    assertThat(lignes.get(0).valeur("systeme_id")).isEqualTo("dpi");
    assertThat(lignes.get(1).valeur("libelle")).isEqualTo("Base; « DPI »");
    assertThat(lignes.get(1).valeur("absente")).isNull();
  }

  @Test
  void bomUtf8Accepte() {
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    byte[] corps =
        "systeme_id;libelle\ndpi;Dossier\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    byte[] tout = new byte[bom.length + corps.length];
    System.arraycopy(bom, 0, tout, 0, 3);
    System.arraycopy(corps, 0, tout, 3, corps.length);
    try (Stream<LigneBrute> l =
        LecteurPivot.lire(TypeFichier.SYSTEMES, new ByteArrayInputStream(tout))) {
      assertThat(l.toList().get(0).valeur("systeme_id")).isEqualTo("dpi");
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"nom_patient", "patient_nom", "prenom_patient", "Prénom_Patient", "patient_name"})
  @DisplayName("EF-ING-07 un fichier avec une colonne de nom de patient est refusé")
  void colonneNomPatientRefusee(String colonne) {
    assertThatThrownBy(
            () -> lire(TypeFichier.PATIENTS, "patient_pseudo;dossier_id;" + colonne + "\n"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Colonne interdite « " + colonne + " »")
        .hasMessageContaining("aucun nom de patient");
  }

  @Test
  void colonneInconnueRefusee() {
    assertThatThrownBy(() -> lire(TypeFichier.SYSTEMES, "systeme_id;libelle;version\n"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Colonne inconnue « version »");
  }

  @Test
  void colonneManquanteRefusee() {
    assertThatThrownBy(() -> lire(TypeFichier.SERVICES, "service_id;libelle\n"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessage("Colonne manquante « rattache_a » pour referentiel/services.csv.");
  }

  @Test
  void colonneEnDoubleRefusee() {
    assertThatThrownBy(() -> lire(TypeFichier.SYSTEMES, "systeme_id;libelle;libelle\n"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Colonne en double");
  }

  @Test
  void fichierVideRefuse() {
    assertThatThrownBy(() -> lire(TypeFichier.SYSTEMES, ""))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Fichier vide");
  }

  @Test
  void encodageInvalideRefuse() {
    byte[] latin1 =
        "systeme_id;libelle\ndpi;Syst\u00e8me\n"
            .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    assertThatThrownBy(
            () -> {
              try (Stream<LigneBrute> l =
                  LecteurPivot.lire(TypeFichier.SYSTEMES, new ByteArrayInputStream(latin1))) {
                l.toList();
              }
            })
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("UTF-8");
  }

  @Test
  void guillemetNonFermeRefuse() {
    assertThatThrownBy(() -> lire(TypeFichier.SYSTEMES, "systeme_id;libelle\ndpi;\"ouvert\n"))
        .isInstanceOf(FichierRefuseException.class)
        .hasMessageContaining("Fichier illisible");
  }
}
