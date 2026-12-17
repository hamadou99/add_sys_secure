package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.ingestion.TypeFichier;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/**
 * L4.3 et L4.4 : mesure d'ENF-01 sur le jeu synthétique ({@code tools/generer_jeu_synthetique.py}),
 * hors CI standard (profil Maven {@code perf}).
 *
 * <p>Chaîne complète de l'application, comme en production : dépôt des douze fichiers par l'API
 * dans l'ordre, traitement de chaque lot (lecture, validation, SHACL, écriture TDB2 sur disque),
 * puis exécution de toutes les détections avec leurs paramètres par défaut. Mesure par étape ;
 * rappel par code par rapport à {@code attendu.csv} (doit valoir 100 %) ; alertes hors vérité
 * terrain listées. Le résultat est écrit dans {@code docs/perf/AAAA-MM-JJ.md}.
 *
 * <pre>./mvnw -pl sentinelle-application -am -Pperf test</pre>
 */
@Tag("perf")
@TestPropertySource(
    properties = "sentinelle.tdb2=${java.io.tmpdir}/sentinelle-perf/${random.uuid}/tdb2")
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT, Role.AUDITEUR},
    etablissements = {"perf"})
class BenchmarkPerformance extends IntegrationTest {

  static final String ETAB = "perf";
  static final Duration ENF_01 = Duration.ofMinutes(5);
  static final Duration DELAI_MAX = Duration.ofMinutes(60);

  @Autowired private AlerteRepository alertes;
  @Autowired private EtablissementRepository etablissements;

  @Test
  @DisplayName("ENF-01 : ingestion et exécution complètes mesurées ; rappel 100 % sur attendu.csv")
  void mesurer() throws Exception {
    Path jeu = Path.of(System.getProperty("sentinelle.perf.jeu", "target/synthetique"));
    assertThat(jeu.resolve("acces.csv")).as("jeu synthétique à générer d'abord").exists();
    JeuEchantillon depot = new JeuEchantillon(mvc, json);
    depot.creerEtablissement(ETAB);
    UUID etab = etablissements.findByCode(ETAB).orElseThrow().getId();

    // 1. Ingestion, fichier par fichier, dans l'ordre de dépôt.
    Map<String, Long> ingestion = new LinkedHashMap<>();
    Map<String, String> volumes = new LinkedHashMap<>();
    long debutTotal = System.nanoTime();
    for (TypeFichier type : TypeFichier.values()) {
      byte[] contenu = Files.readAllBytes(jeu.resolve(type.chemin()));
      long t = System.nanoTime();
      String id = depot.deposer(ETAB, type.name(), type.chemin(), contenu);
      JsonNode lot = attendre(() -> depot.lot(ETAB, id), "IMPORTE", "statut", "lot " + type);
      ingestion.put(type.chemin(), ms(t));
      volumes.put(
          type.chemin(),
          lot.get("nbLignes").asInt()
              + " lignes, "
              + lot.get("nbTriplets").asInt()
              + " triplets, "
              + lot.get("rapportQualite").size()
              + " violation(s) SHACL");
    }
    long dureeIngestion = ms(debutTotal);

    // 2. Exécution de toutes les détections (paramètres par défaut).
    long t = System.nanoTime();
    String idExecution =
        lire(mvc.perform(post("/api/v1/etablissements/{e}/executions", ETAB))
                .andExpect(status().isAccepted())
                .andReturn())
            .get("id")
            .asText();
    JsonNode execution =
        attendre(
            () -> {
              try {
                return lire(
                    mvc.perform(
                            get("/api/v1/etablissements/{e}/executions/{id}", ETAB, idExecution))
                        .andReturn());
              } catch (Exception e) {
                throw new IllegalStateException(e);
              }
            },
            "TERMINEE",
            "statut",
            "exécution");
    long dureeExecution = ms(t);
    long dureeTotale = ms(debutTotal);

    // 3. Rappel et précision par rapport à la vérité terrain.
    Map<String, TreeSet<String>> attendu = lireAttendu(jeu.resolve("attendu.csv"));
    Map<String, TreeSet<String>> detecte = new TreeMap<>();
    Map<String, String> details = new TreeMap<>();
    for (Alerte a : alertes.findByEtablissementId(etab)) {
      detecte.computeIfAbsent(a.getCode(), c -> new TreeSet<>()).add(a.getSujetIdSource());
      details.put(a.getCode() + ";" + a.getSujetIdSource(), a.getDetails());
    }
    Resultat resultat = new Resultat(attendu, detecte, details);

    Path rapport =
        ecrireRapport(
            jeu,
            ingestion,
            volumes,
            execution.get("rapport"),
            dureeIngestion,
            dureeExecution,
            dureeTotale,
            resultat);
    System.out.println("Rapport de performance : " + rapport.toAbsolutePath().normalize());

    assertThat(resultat.manquants()).as("anomalies non détectées (rappel < 100 %)").isEmpty();
  }

  /** Vérité terrain : {@code code;sujet_id}. */
  static Map<String, TreeSet<String>> lireAttendu(Path fichier) throws IOException {
    Map<String, TreeSet<String>> attendu = new TreeMap<>();
    Iterator<String> lignes = Files.readAllLines(fichier, StandardCharsets.UTF_8).iterator();
    lignes.next();
    while (lignes.hasNext()) {
      String[] champs = lignes.next().split(";");
      attendu.computeIfAbsent(champs[0], c -> new TreeSet<>()).add(champs[1]);
    }
    return attendu;
  }

  record Resultat(
      Map<String, TreeSet<String>> attendu,
      Map<String, TreeSet<String>> detecte,
      Map<String, String> details) {

    TreeSet<String> codes() {
      TreeSet<String> codes = new TreeSet<>(attendu.keySet());
      codes.addAll(detecte.keySet());
      return codes;
    }

    List<String> manquants() {
      List<String> manquants = new ArrayList<>();
      for (String code : codes()) {
        for (String sujet : attendu.getOrDefault(code, new TreeSet<>())) {
          if (!detecte.getOrDefault(code, new TreeSet<>()).contains(sujet)) {
            manquants.add(code + ";" + sujet);
          }
        }
      }
      return manquants;
    }

    List<String> horsVerite() {
      List<String> hors = new ArrayList<>();
      for (String code : codes()) {
        for (String sujet : detecte.getOrDefault(code, new TreeSet<>())) {
          if (!attendu.getOrDefault(code, new TreeSet<>()).contains(sujet)) {
            hors.add(code + ";" + sujet);
          }
        }
      }
      return hors;
    }
  }

  private Path ecrireRapport(
      Path jeu,
      Map<String, Long> ingestion,
      Map<String, String> volumes,
      JsonNode rapportExecution,
      long dureeIngestion,
      long dureeExecution,
      long dureeTotale,
      Resultat resultat)
      throws IOException {
    StringBuilder md = new StringBuilder();
    LocalDate jour = LocalDate.now(ZoneOffset.UTC);
    boolean atteint = dureeTotale < ENF_01.toMillis();
    md.append("# Mesure de performance du ").append(jour).append("\n\n");
    md.append("Produit par `BenchmarkPerformance` (L4.3), profil Maven `perf`.\n\n");
    md.append("## Résultat\n\n");
    md.append("| Mesure | Valeur |\n|---|---|\n");
    md.append("| Ingestion des 12 fichiers | ").append(duree(dureeIngestion)).append(" |\n");
    md.append("| Exécution des 15 détections | ").append(duree(dureeExecution)).append(" |\n");
    md.append("| **Total (ENF-01 : < 5 min)** | **")
        .append(duree(dureeTotale))
        .append(atteint ? " : atteint" : " : NON atteint")
        .append("** |\n");
    md.append("| Rappel | ").append(resultat.manquants().isEmpty() ? "100 %" : "< 100 %");
    md.append(" |\n| Alertes hors vérité terrain | ")
        .append(resultat.horsVerite().size())
        .append(" |\n\n");

    md.append("## Environnement\n\n");
    md.append("| | |\n|---|---|\n");
    Runtime rt = Runtime.getRuntime();
    md.append("| Processeurs disponibles | ").append(rt.availableProcessors()).append(" |\n");
    md.append("| Mémoire de la JVM (max) | ")
        .append(rt.maxMemory() / (1024 * 1024))
        .append(" Mio |\n");
    md.append("| Mémoire physique | ").append(memoirePhysique()).append(" |\n");
    md.append("| Système | ")
        .append(System.getProperty("os.name"))
        .append(' ')
        .append(System.getProperty("os.version"))
        .append(" (")
        .append(System.getProperty("os.arch"))
        .append(") |\n");
    md.append("| Java | ").append(System.getProperty("java.vm.name"));
    md.append(' ').append(System.getProperty("java.version")).append(" |\n");
    md.append("| Magasin | TDB2 sur disque ; PostgreSQL 16 (Testcontainers) |\n");
    Path generation = jeu.resolve("generation.txt");
    if (Files.exists(generation)) {
      md.append("| Jeu | `")
          .append(Files.readString(generation, StandardCharsets.UTF_8).strip())
          .append("` |\n");
    }
    md.append('\n');

    md.append("## Ingestion (dépôt par l'API jusqu'au statut final, par fichier)\n\n");
    md.append("| Fichier | Durée | Volume |\n|---|---|---|\n");
    ingestion.forEach(
        (f, d) ->
            md.append("| `")
                .append(f)
                .append("` | ")
                .append(duree(d))
                .append(" | ")
                .append(volumes.get(f))
                .append(" |\n"));

    md.append("\n## Exécution (rapport de l'exécution, EF-DET-07)\n\n");
    md.append("Triplets après règles : ")
        .append(rapportExecution.get("triplets").asLong())
        .append("\n\n| Étape | Durée |\n|---|---|\n");
    // Ordre de la chaîne (docs/03 §4) : le JSONB ne conserve pas l'ordre des clés.
    Map<String, Long> etapes = new TreeMap<>(BenchmarkPerformance::ordreEtape);
    rapportExecution
        .get("dureesMs")
        .properties()
        .forEach(e -> etapes.put(e.getKey(), e.getValue().asLong()));
    etapes.forEach(
        (etape, d) -> md.append("| ").append(etape).append(" | ").append(duree(d)).append(" |\n"));

    md.append("\n## Rappel et précision par code (L4.4)\n\n");
    md.append(
        "| Code | Attendues | Détectées | Rappel | Hors vérité terrain |\n|---|---|---|---|---|\n");
    for (String code : resultat.codes()) {
      int a = resultat.attendu().getOrDefault(code, new TreeSet<>()).size();
      TreeSet<String> d = resultat.detecte().getOrDefault(code, new TreeSet<>());
      long trouves =
          resultat.attendu().getOrDefault(code, new TreeSet<>()).stream()
              .filter(d::contains)
              .count();
      long hors =
          d.stream()
              .filter(s -> !resultat.attendu().getOrDefault(code, new TreeSet<>()).contains(s))
              .count();
      md.append("| ")
          .append(code)
          .append(" | ")
          .append(a)
          .append(" | ")
          .append(d.size())
          .append(" | ")
          .append(a == 0 ? "—" : String.format(Locale.FRANCE, "%.1f %%", 100.0 * trouves / a))
          .append(" | ")
          .append(hors)
          .append(" |\n");
    }
    md.append('\n');
    if (!resultat.manquants().isEmpty()) {
      md.append("### Anomalies non détectées\n\n");
      resultat.manquants().forEach(m -> md.append("- `").append(m).append("`\n"));
      md.append('\n');
    }
    md.append("### Alertes hors vérité terrain\n\n");
    if (resultat.horsVerite().isEmpty()) {
      md.append("Aucune : chaque alerte correspond à une anomalie injectée.\n");
    } else {
      resultat
          .horsVerite()
          .forEach(
              h ->
                  md.append("- `")
                      .append(h)
                      .append("` : ")
                      .append(resultat.details().get(h))
                      .append('\n'));
    }

    Path dossier = Path.of("..", "docs", "perf");
    Files.createDirectories(dossier);
    Path fichier = dossier.resolve(jour + ".md");
    Files.writeString(fichier, md.toString(), StandardCharsets.UTF_8);
    return fichier;
  }

  private static int ordreEtape(String a, String b) {
    List<String> rangs = List.of("chargement", "regles/", "detection/", "rapprochement");
    int ra = 0;
    int rb = 0;
    for (int i = 0; i < rangs.size(); i++) {
      ra = a.startsWith(rangs.get(i)) ? i : ra;
      rb = b.startsWith(rangs.get(i)) ? i : rb;
    }
    return ra != rb ? Integer.compare(ra, rb) : a.compareTo(b);
  }

  private static String memoirePhysique() {
    if (ManagementFactory.getOperatingSystemMXBean()
        instanceof com.sun.management.OperatingSystemMXBean os) {
      return String.format(
          Locale.FRANCE, "%.1f Gio", os.getTotalMemorySize() / (1024.0 * 1024 * 1024));
    }
    return "inconnue";
  }

  /** Attend un statut terminal ; échec si le statut final n'est pas celui attendu. */
  private static JsonNode attendre(
      Supplier<JsonNode> valeur, String statutAttendu, String champ, String quoi) {
    Instant limite = Instant.now().plus(DELAI_MAX);
    while (true) {
      JsonNode v = valeur.get();
      String statut = v.get(champ).asText();
      if (!statut.equals("RECU") && !statut.equals("EN_COURS")) {
        assertThat(statut).as(quoi + " : " + v).isEqualTo(statutAttendu);
        return v;
      }
      if (Instant.now().isAfter(limite)) {
        throw new AssertionError(quoi + " : délai dépassé");
      }
      try {
        Thread.sleep(200);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new UncheckedIOException(new IOException(e));
      }
    }
  }

  private static long ms(long depuisNanos) {
    return (System.nanoTime() - depuisNanos) / 1_000_000;
  }

  private static String duree(long ms) {
    return ms < 1000 ? ms + " ms" : String.format(Locale.FRANCE, "%.1f s", ms / 1000.0);
  }
}
