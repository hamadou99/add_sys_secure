package sn.sentinelle.ingestion.keycloak;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import sn.sentinelle.ingestion.Horodatage;
import sn.sentinelle.ingestion.TypeFichier;

/**
 * Adaptateur Keycloak → {@code personnes.csv} et {@code comptes.csv} (L7.3, EF-ING-09, ADR-002).
 *
 * <p>Entrée : un realm au format d'export de Keycloak ({@code kc.sh export}, objet avec {@code
 * users}, {@code groups}, {@code roles}), ou le même objet construit par {@link LecteurKeycloak}
 * depuis l'API d'administration. Plusieurs fichiers d'utilisateurs ({@code --users
 * different_files}) se fusionnent avant l'appel.
 *
 * <p>Règles, pour chaque utilisateur (hors comptes de service) :
 *
 * <ul>
 *   <li>{@code personne_id} : attribut {@code personne_id}, sinon le nom de connexion ;
 *   <li>{@code nom} : prénom et nom, sinon le nom de connexion ;
 *   <li>{@code service_id} : attribut {@code service_id} de l'utilisateur, sinon celui du premier
 *       de ses groupes (ordre des chemins) qui en porte un, sinon le nom de ce premier groupe ; un
 *       utilisateur sans service est écarté (avertissement) ;
 *   <li>{@code roles} : rôles de realm effectifs (directs, hérités des groupes et des rôles
 *       composites) qui commencent par le préfixe choisi ({@code role_} par défaut) ;
 *   <li>{@code date_arrivee}, {@code date_depart}, {@code patient_pseudo} : attributs du même nom
 *       (dates en UTC « Z », sinon ignorées avec un avertissement) ;
 *   <li>compte : {@code compte_id} = {@code {systeme}-{login}}, propriétaire = la personne, {@code
 *       privilegie} = un des rôles déclarés privilégiés, {@code actif} = compte activé, {@code
 *       derniere_connexion} = attribut {@code derniere_connexion}.
 * </ul>
 *
 * Les comptes de service de Keycloak ({@code serviceAccountClientId}) sont ignorés : l'API
 * d'administration ne les liste pas, et les deux sources doivent donner les mêmes fichiers. Les
 * lignes sont triées par identifiant : deux exports identiques donnent deux fichiers identiques
 * (même empreinte, pas de réimport).
 */
public final class AdaptateurKeycloak {

  /**
   * @param systemeId système des comptes ({@code systemes.csv}), ex. {@code annuaire}
   * @param prefixeRole préfixe des rôles de realm repris dans {@code roles}
   * @param rolesPrivilegies rôles de realm qui rendent un compte privilégié
   */
  public record Options(String systemeId, String prefixeRole, Set<String> rolesPrivilegies) {

    public Options {
      if (systemeId == null || systemeId.isBlank()) {
        throw new IllegalArgumentException("Le système des comptes est obligatoire (--systeme).");
      }
      systemeId = systemeId.strip();
      prefixeRole = prefixeRole == null ? "role_" : prefixeRole;
      rolesPrivilegies = Set.copyOf(rolesPrivilegies);
    }
  }

  /** Les deux fichiers pivot produits et les avertissements. */
  public record Resultat(
      List<Map<String, String>> personnes,
      List<Map<String, String>> comptes,
      List<String> avertissements) {

    public String personnesCsv() {
      return csv(TypeFichier.PERSONNES, personnes);
    }

    public String comptesCsv() {
      return csv(TypeFichier.COMPTES, comptes);
    }
  }

  private AdaptateurKeycloak() {}

  public static Resultat convertir(JsonNode realm, Options options) {
    Map<String, JsonNode> groupes = new HashMap<>();
    for (JsonNode g : realm.path("groups")) {
      indexer(g, "", groupes);
    }
    Map<String, Set<String>> composites = new HashMap<>();
    for (JsonNode r : realm.path("roles").path("realm")) {
      Set<String> c = new TreeSet<>();
      r.path("composites").path("realm").forEach(n -> c.add(n.asText()));
      composites.put(r.path("name").asText(), c);
    }
    List<Map<String, String>> personnes = new ArrayList<>();
    List<Map<String, String>> comptes = new ArrayList<>();
    List<String> avertissements = new ArrayList<>();
    List<JsonNode> utilisateurs = new ArrayList<>();
    realm.path("users").forEach(utilisateurs::add);
    utilisateurs.sort(Comparator.comparing(u -> u.path("username").asText()));
    for (JsonNode u : utilisateurs) {
      String login = u.path("username").asText("");
      if (login.isBlank()) {
        continue;
      }
      if (!u.path("serviceAccountClientId").asText("").isBlank()) {
        continue;
      }
      Set<String> roles = rolesEffectifs(u, groupes, composites);
      Map<String, String> compte = new LinkedHashMap<>();
      compte.put("compte_id", options.systemeId() + "-" + login);
      compte.put("login", login);
      compte.put("systeme_id", options.systemeId());
      compte.put(
          "privilegie",
          String.valueOf(roles.stream().anyMatch(options.rolesPrivilegies()::contains)));
      compte.put("actif", String.valueOf(u.path("enabled").asBoolean(true)));
      compte.put("derniere_connexion", date(u, "derniere_connexion", login, avertissements));
      String service = service(u, groupes);
      if (service == null) {
        avertissements.add(
            "Utilisateur « "
                + login
                + " » écarté : aucun service (attribut service_id ou groupe).");
        continue;
      }
      String personneId = attribut(u, "personne_id");
      if (personneId == null) {
        personneId = login;
      }
      String nom =
          (u.path("firstName").asText("").strip() + " " + u.path("lastName").asText("").strip())
              .strip();
      Map<String, String> personne = new LinkedHashMap<>();
      personne.put("personne_id", personneId);
      personne.put("nom", nom.isEmpty() ? login : nom);
      personne.put("service_id", service);
      personne.put(
          "roles",
          String.join(
              "|",
              roles.stream().filter(r -> r.startsWith(options.prefixeRole())).sorted().toList()));
      personne.put("date_arrivee", date(u, "date_arrivee", login, avertissements));
      personne.put("date_depart", date(u, "date_depart", login, avertissements));
      String pseudo = attribut(u, "patient_pseudo");
      if (pseudo != null && !pseudo.startsWith("HX-")) {
        avertissements.add(
            "Utilisateur « " + login + " » : patient_pseudo ignoré (pseudonyme HX-… attendu).");
        pseudo = null;
      }
      personne.put("patient_pseudo", pseudo == null ? "" : pseudo);
      personnes.add(personne);
      compte.put("proprietaire_id", personneId);
      comptes.add(compte);
    }
    personnes.sort(Comparator.comparing(p -> p.get("personne_id")));
    comptes.sort(Comparator.comparing(c -> c.get("compte_id")));
    return new Resultat(personnes, comptes, avertissements);
  }

  private static void indexer(JsonNode groupe, String parent, Map<String, JsonNode> index) {
    String chemin = groupe.path("path").asText(parent + "/" + groupe.path("name").asText());
    index.put(chemin, groupe);
    for (JsonNode sous : groupe.path("subGroups")) {
      indexer(sous, chemin, index);
    }
  }

  /** Chemins des groupes de l'utilisateur et de leurs ancêtres. */
  private static List<String> cheminsAvecAncetres(JsonNode u) {
    Set<String> chemins = new TreeSet<>();
    for (JsonNode g : u.path("groups")) {
      String chemin = g.asText();
      while (chemin.lastIndexOf('/') > 0) {
        chemins.add(chemin);
        chemin = chemin.substring(0, chemin.lastIndexOf('/'));
      }
      chemins.add(chemin);
    }
    return new ArrayList<>(chemins);
  }

  private static Set<String> rolesEffectifs(
      JsonNode u, Map<String, JsonNode> groupes, Map<String, Set<String>> composites) {
    Deque<String> a = new ArrayDeque<>();
    u.path("realmRoles").forEach(r -> a.add(r.asText()));
    for (String chemin : cheminsAvecAncetres(u)) {
      JsonNode g = groupes.get(chemin);
      if (g != null) {
        g.path("realmRoles").forEach(r -> a.add(r.asText()));
      }
    }
    Set<String> roles = new TreeSet<>();
    while (!a.isEmpty()) {
      String r = a.pop();
      if (roles.add(r)) {
        a.addAll(composites.getOrDefault(r, Set.of()));
      }
    }
    return roles;
  }

  private static String service(JsonNode u, Map<String, JsonNode> groupes) {
    String direct = attribut(u, "service_id");
    if (direct != null) {
      return direct;
    }
    List<String> chemins = new ArrayList<>();
    u.path("groups").forEach(g -> chemins.add(g.asText()));
    chemins.sort(Comparator.naturalOrder());
    for (String chemin : chemins) {
      JsonNode g = groupes.get(chemin);
      String s = g == null ? null : attribut(g, "service_id");
      if (s != null) {
        return s;
      }
    }
    if (chemins.isEmpty()) {
      return null;
    }
    String premier = chemins.get(0);
    return premier.substring(premier.lastIndexOf('/') + 1);
  }

  private static String attribut(JsonNode n, String nom) {
    JsonNode v = n.path("attributes").path(nom);
    String texte = v.isArray() ? (v.isEmpty() ? "" : v.get(0).asText("")) : v.asText("");
    return texte.isBlank() ? null : texte.strip();
  }

  private static String date(JsonNode u, String nom, String login, List<String> avertissements) {
    String texte = attribut(u, nom);
    if (texte == null) {
      return "";
    }
    if (Horodatage.lire(texte).isEmpty()) {
      avertissements.add(
          "Utilisateur « " + login + " » : " + nom + " ignorée (UTC « Z » attendu) : " + texte);
      return "";
    }
    return texte;
  }

  static String csv(TypeFichier type, List<Map<String, String>> lignes) {
    StringWriter sortie = new StringWriter();
    CSVFormat format =
        CSVFormat.DEFAULT
            .builder()
            .setDelimiter(';')
            .setRecordSeparator("\n")
            .setHeader(type.colonnes().toArray(String[]::new))
            .get();
    try (CSVPrinter csv = new CSVPrinter(sortie, format)) {
      for (Map<String, String> ligne : lignes) {
        csv.printRecord(type.colonnes().stream().map(ligne::get).toList());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return sortie.toString();
  }
}
