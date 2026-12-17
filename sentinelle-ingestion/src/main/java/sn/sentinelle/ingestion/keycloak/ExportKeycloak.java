package sn.sentinelle.ingestion.keycloak;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ligne de commande de l'adaptateur Keycloak (L7.3). Écrit {@code personnes.csv} et {@code
 * comptes.csv} dans le répertoire de sortie, à déposer ensuite dans Sentinelle (après les
 * référentiels). Voir {@code docs/04} §5 bis.
 *
 * <pre>
 * # depuis un export (kc.sh export --realm hopital --users realm_file --file hopital.json)
 * java ... ExportKeycloak --fichier hopital.json --systeme annuaire --sortie ./pivot
 * # depuis l'API d'administration (secret dans KEYCLOAK_CLIENT_SECRET)
 * java ... ExportKeycloak --url https://iam.hopital.sn/auth --realm hopital \
 *     --client sentinelle-export --systeme annuaire --roles-privilegies role_admin_systeme
 * </pre>
 */
public final class ExportKeycloak {

  static final String VARIABLE_SECRET = "KEYCLOAK_CLIENT_SECRET";

  private ExportKeycloak() {}

  public static void main(String[] args) {
    int code = executer(args, System.getenv(VARIABLE_SECRET), System.out, System.err);
    if (code != 0) {
      System.exit(code);
    }
  }

  /** Corps de {@link #main}, testable : renvoie le code de sortie. */
  static int executer(String[] args, String secret, PrintStream out, PrintStream err) {
    Map<String, List<String>> o;
    try {
      o = options(args);
    } catch (IllegalArgumentException e) {
      err.println(e.getMessage());
      err.println(USAGE);
      return 2;
    }
    try {
      JsonNode realm;
      if (o.containsKey("fichier")) {
        realm = fusionner(o.get("fichier"));
      } else if (o.containsKey("url")) {
        if (secret == null || secret.isBlank()) {
          err.println("Secret du client absent : définir " + VARIABLE_SECRET + ".");
          return 2;
        }
        realm =
            new LecteurKeycloak(
                    un(o, "url"),
                    o.containsKey("realm") ? un(o, "realm") : "master",
                    o.containsKey("client") ? un(o, "client") : "sentinelle-export",
                    secret)
                .lire();
      } else {
        err.println("Indiquer --fichier ou --url.");
        err.println(USAGE);
        return 2;
      }
      AdaptateurKeycloak.Options options =
          new AdaptateurKeycloak.Options(
              o.containsKey("systeme") ? un(o, "systeme") : null,
              o.containsKey("prefixe-role") ? un(o, "prefixe-role") : "role_",
              o.containsKey("roles-privilegies")
                  ? Arrays.stream(un(o, "roles-privilegies").split(","))
                      .map(String::strip)
                      .filter(s -> !s.isEmpty())
                      .collect(Collectors.toSet())
                  : Set.of());
      AdaptateurKeycloak.Resultat r = AdaptateurKeycloak.convertir(realm, options);
      Path sortie = Path.of(o.containsKey("sortie") ? un(o, "sortie") : ".");
      Files.createDirectories(sortie);
      Files.writeString(sortie.resolve("personnes.csv"), r.personnesCsv(), StandardCharsets.UTF_8);
      Files.writeString(sortie.resolve("comptes.csv"), r.comptesCsv(), StandardCharsets.UTF_8);
      r.avertissements().forEach(a -> err.println("Avertissement : " + a));
      out.println(
          r.personnes().size()
              + " personne(s), "
              + r.comptes().size()
              + " compte(s) écrits dans "
              + sortie.toAbsolutePath());
      return 0;
    } catch (IllegalArgumentException | IllegalStateException | IOException e) {
      err.println("Échec : " + e.getMessage());
      return 1;
    }
  }

  private static final String USAGE =
      "Usage : ExportKeycloak (--fichier export.json [--fichier utilisateurs-0.json ...] |"
          + " --url URL --realm REALM [--client ID]) --systeme SYSTEME"
          + " [--prefixe-role role_] [--roles-privilegies r1,r2] [--sortie DOSSIER]";

  private static Map<String, List<String>> options(String[] args) {
    Set<String> connues =
        Set.of(
            "fichier",
            "url",
            "realm",
            "client",
            "systeme",
            "prefixe-role",
            "roles-privilegies",
            "sortie");
    Map<String, List<String>> o = new LinkedHashMap<>();
    for (int i = 0; i < args.length; i++) {
      String a = args[i];
      if (!a.startsWith("--") || !connues.contains(a.substring(2)) || i + 1 >= args.length) {
        throw new IllegalArgumentException("Option invalide : " + a);
      }
      o.computeIfAbsent(a.substring(2), k -> new ArrayList<>()).add(args[++i]);
    }
    return o;
  }

  private static String un(Map<String, List<String>> o, String nom) {
    return o.get(nom).get(o.get(nom).size() - 1);
  }

  /** Fusionne un export de realm et des fichiers d'utilisateurs séparés. */
  static JsonNode fusionner(List<String> fichiers) throws IOException {
    ObjectMapper json = new ObjectMapper();
    ObjectNode realm = json.createObjectNode();
    ArrayNode users = realm.putArray("users");
    for (String f : fichiers) {
      JsonNode n = json.readTree(Path.of(f).toFile());
      n.path("users").forEach(users::add);
      for (String champ : List.of("groups", "roles")) {
        if (n.has(champ) && !realm.has(champ)) {
          realm.set(champ, n.get(champ));
        }
      }
    }
    return realm;
  }
}
