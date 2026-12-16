package sn.sentinelle.semantique;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.jena.query.Query;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.graph.GraphReadOnly;
import org.apache.jena.update.UpdateFactory;

/**
 * Actifs sémantiques chargés tels quels depuis le classpath (L1.1) : TBox, règles, détections,
 * consultations et formes SHACL. Les fichiers viennent de {@code ontology/}, copié sous {@code
 * sentinelle/ontology/} au build (L0.2) ; aucune requête n'est réécrite en Java.
 *
 * <p>Le chargement échoue ({@link SemantiqueException}) si un fichier est absent, illisible ou
 * syntaxiquement invalide, si l'en-tête d'une détection est hors contrat (docs/05 §2) ou si un code
 * est dupliqué : l'application ne démarre pas avec des actifs incohérents.
 */
public final class ActifsSemantiques {

  /** Racine des actifs dans le classpath. */
  public static final String RACINE_CLASSPATH = "sentinelle/ontology/";

  /** Fichiers de la TBox, dans l'ordre de chargement. */
  public static final List<String> FICHIERS_TBOX =
      List.of("healthaccessonto.ttl", "sentinelle-ext.ttl");

  /** Formes SHACL de qualité appliquées aux lots (les formes S1–S6 du cours ne le sont pas). */
  public static final String FORMES_QUALITE = "sentinelle-shapes.ttl";

  private static final Pattern EN_TETE = Pattern.compile("^#\\s*([A-Z]\\d{2})\\s+(.+)$");
  private static final Pattern GRAVITE = Pattern.compile("^#\\s*Gravité\\s*:\\s*([A-Z]+)");
  private static final Pattern PARAMETRE = Pattern.compile("\\?(\\w+)");
  private static final Pattern NOM_FICHIER = Pattern.compile("^([A-Z]\\d{2})-[\\w-]+\\.rq$");

  private final Model tbox;
  private final List<RegleInference> regles;
  private final Map<String, DefinitionDetection> detections;
  private final Map<String, DefinitionConsultation> consultations;
  private final Map<String, Model> formes;

  private ActifsSemantiques(
      Model tbox,
      List<RegleInference> regles,
      Map<String, DefinitionDetection> detections,
      Map<String, DefinitionConsultation> consultations,
      Map<String, Model> formes) {
    this.tbox = tbox;
    this.regles = List.copyOf(regles);
    this.detections = Collections.unmodifiableMap(detections);
    this.consultations = Collections.unmodifiableMap(consultations);
    this.formes = Collections.unmodifiableMap(formes);
  }

  /** Charge les actifs depuis le classpath du chargeur de cette classe. */
  public static ActifsSemantiques charger() {
    return charger(ActifsSemantiques.class.getClassLoader(), RACINE_CLASSPATH);
  }

  /**
   * Charge les actifs depuis un chargeur de classes et une racine donnés.
   *
   * @param chargeur chargeur de classes
   * @param racine racine des actifs, terminée par {@code /}
   */
  public static ActifsSemantiques charger(ClassLoader chargeur, String racine) {
    Lecteur lecteur = new Lecteur(chargeur, racine);

    Model tbox = ModelFactory.createDefaultModel();
    for (String fichier : FICHIERS_TBOX) {
      tbox.add(lireTurtle(lecteur, fichier));
    }

    List<RegleInference> regles = new ArrayList<>();
    for (String fichier : lecteur.lister("rules/", ".ru")) {
      String texte = lecteur.texte("rules/" + fichier);
      try {
        UpdateFactory.create(texte);
      } catch (RuntimeException e) {
        throw new SemantiqueException("Règles invalides dans rules/" + fichier, e);
      }
      regles.add(new RegleInference(fichier, texte));
    }
    if (regles.isEmpty()) {
      throw new SemantiqueException("Aucun fichier de règles dans " + racine + "rules/");
    }

    Map<String, DefinitionDetection> detections = new LinkedHashMap<>();
    for (String fichier : lecteur.lister("detections/", ".rq")) {
      byte[] octets = lecteur.octets("detections/" + fichier);
      DefinitionDetection d = lireDetection(fichier, octets);
      if (detections.putIfAbsent(d.code(), d) != null) {
        throw new SemantiqueException("Code de détection dupliqué : " + d.code());
      }
    }

    Map<String, DefinitionConsultation> consultations = new LinkedHashMap<>();
    for (String fichier : lecteur.lister("consultations/", ".rq")) {
      DefinitionConsultation c =
          lireConsultation(fichier, lecteur.texte("consultations/" + fichier));
      if (consultations.putIfAbsent(c.code(), c) != null) {
        throw new SemantiqueException("Code de consultation dupliqué : " + c.code());
      }
    }

    Map<String, Model> formes = new LinkedHashMap<>();
    for (String fichier : lecteur.lister("shapes/", ".ttl")) {
      formes.put(fichier, lireTurtle(lecteur, "shapes/" + fichier));
    }
    if (!formes.containsKey(FORMES_QUALITE)) {
      throw new SemantiqueException("Formes de qualité absentes : shapes/" + FORMES_QUALITE);
    }

    return new ActifsSemantiques(lectureSeule(tbox), regles, detections, consultations, formes);
  }

  /** TBox (ontologie et extension), en lecture seule. */
  public Model tbox() {
    return tbox;
  }

  /**
   * Nouveau modèle mémoire d'exécution : TBox ∪ faits (docs/03 §4, étape 2). Les faits ne sont pas
   * modifiés.
   */
  public Model modeleExecution(Model faits) {
    Model modele = ModelFactory.createDefaultModel();
    modele.add(tbox);
    modele.add(faits);
    modele.setNsPrefixes(tbox.getNsPrefixMap());
    return modele;
  }

  /** Fichiers de règles, dans l'ordre alphabétique (ordre d'exécution). */
  public List<RegleInference> regles() {
    return regles;
  }

  /** Détections, par code, dans l'ordre alphabétique des fichiers. */
  public Map<String, DefinitionDetection> detections() {
    return detections;
  }

  /** Détection d'un code donné. */
  public DefinitionDetection detection(String code) {
    DefinitionDetection d = detections.get(code);
    if (d == null) {
      throw new SemantiqueException("Détection inconnue : " + code);
    }
    return d;
  }

  /** Consultations, par code. */
  public Map<String, DefinitionConsultation> consultations() {
    return consultations;
  }

  /** Consultation d'un code donné. */
  public DefinitionConsultation consultation(String code) {
    DefinitionConsultation c = consultations.get(code);
    if (c == null) {
      throw new SemantiqueException("Consultation inconnue : " + code);
    }
    return c;
  }

  /** Toutes les formes SHACL, par nom de fichier, en lecture seule. */
  public Map<String, Model> formes() {
    return formes;
  }

  /** Formes SHACL de qualité des données ({@value #FORMES_QUALITE}). */
  public Model formesQualite() {
    return formes.get(FORMES_QUALITE);
  }

  static DefinitionDetection lireDetection(String fichier, byte[] octets) {
    String texte = new String(octets, StandardCharsets.UTF_8);
    List<String> entete = entete(texte);
    String[] codeEtLibelle = codeEtLibelle(fichier, entete);
    Gravite gravite = null;
    for (String ligne : entete) {
      Matcher m = GRAVITE.matcher(ligne);
      if (m.find()) {
        try {
          gravite = Gravite.valueOf(m.group(1));
        } catch (IllegalArgumentException e) {
          throw new SemantiqueException(
              "Gravité inconnue « " + m.group(1) + " » dans detections/" + fichier, e);
        }
        break;
      }
    }
    if (gravite == null) {
      throw new SemantiqueException("Ligne « # Gravité : … » absente de detections/" + fichier);
    }
    Query requete = analyser("detections/" + fichier, texte);
    if (!requete.isSelectType()
        || !requete.getResultVars().contains("sujet")
        || !requete.getResultVars().contains("details")) {
      throw new SemantiqueException(
          "detections/" + fichier + " doit être un SELECT projetant ?sujet et ?details");
    }
    return new DefinitionDetection(
        codeEtLibelle[0],
        codeEtLibelle[1],
        gravite,
        fichier,
        texte,
        sha256(octets),
        parametres(entete));
  }

  static DefinitionConsultation lireConsultation(String fichier, String texte) {
    List<String> entete = entete(texte);
    String[] codeEtLibelle = codeEtLibelle(fichier, entete);
    analyser("consultations/" + fichier, texte);
    return new DefinitionConsultation(
        codeEtLibelle[0], codeEtLibelle[1], fichier, texte, parametres(entete));
  }

  private static String[] codeEtLibelle(String fichier, List<String> entete) {
    Matcher nom = NOM_FICHIER.matcher(fichier);
    if (!nom.matches()) {
      throw new SemantiqueException("Nom de fichier hors convention {CODE}-{nom}.rq : " + fichier);
    }
    Matcher m = entete.isEmpty() ? null : EN_TETE.matcher(entete.get(0).strip());
    if (m == null || !m.matches()) {
      throw new SemantiqueException("Première ligne « # {CODE} {Libellé} » absente de " + fichier);
    }
    if (!m.group(1).equals(nom.group(1))) {
      throw new SemantiqueException(
          "Code « " + m.group(1) + " » différent du nom de fichier " + fichier);
    }
    String libelle = m.group(2);
    int parenthese = libelle.indexOf(" (");
    if (parenthese >= 0) {
      libelle = libelle.substring(0, parenthese);
    }
    return new String[] {m.group(1), libelle.strip()};
  }

  /** Lignes de commentaire qui précèdent la première ligne de code. */
  private static List<String> entete(String texte) {
    List<String> lignes = new ArrayList<>();
    for (String ligne : texte.lines().toList()) {
      if (!ligne.startsWith("#")) {
        break;
      }
      lignes.add(ligne);
    }
    return lignes;
  }

  private static Set<String> parametres(List<String> entete) {
    Set<String> noms = new LinkedHashSet<>();
    for (String ligne : entete) {
      if (ligne.contains("Paramètre")) {
        Matcher m = PARAMETRE.matcher(ligne);
        while (m.find()) {
          noms.add(m.group(1));
        }
      }
    }
    return noms;
  }

  private static Query analyser(String chemin, String texte) {
    try {
      return QueryFactory.create(texte);
    } catch (RuntimeException e) {
      throw new SemantiqueException("Requête SPARQL invalide dans " + chemin, e);
    }
  }

  private static Model lireTurtle(Lecteur lecteur, String chemin) {
    Model modele = ModelFactory.createDefaultModel();
    String texte = lecteur.texte(chemin);
    try {
      RDFParser.create().source(new StringReader(texte)).lang(Lang.TURTLE).parse(modele);
    } catch (RuntimeException e) {
      throw new SemantiqueException("Turtle invalide : " + chemin, e);
    }
    return lectureSeule(modele);
  }

  private static Model lectureSeule(Model modele) {
    return ModelFactory.createModelForGraph(new GraphReadOnly(modele.getGraph()));
  }

  static String sha256(byte[] octets) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(octets));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 indisponible", e);
    }
  }

  /** Lit les fichiers sous la racine, que le classpath soit un répertoire ou une archive JAR. */
  private record Lecteur(ClassLoader chargeur, String racine) {

    byte[] octets(String chemin) {
      try (InputStream flux = chargeur.getResourceAsStream(racine + chemin)) {
        if (flux == null) {
          throw new SemantiqueException("Actif introuvable dans le classpath : " + racine + chemin);
        }
        return flux.readAllBytes();
      } catch (IOException e) {
        throw new SemantiqueException("Actif illisible : " + racine + chemin, e);
      }
    }

    String texte(String chemin) {
      return new String(octets(chemin), StandardCharsets.UTF_8);
    }

    /** Noms des fichiers d'un dossier ayant l'extension donnée, triés alphabétiquement. */
    List<String> lister(String dossier, String extension) {
      URL url = chargeur.getResource(racine + dossier);
      if (url == null) {
        throw new SemantiqueException(
            "Dossier introuvable dans le classpath : " + racine + dossier);
      }
      Set<String> noms = new TreeSet<>();
      try {
        if ("jar".equals(url.getProtocol())) {
          JarURLConnection connexion = (JarURLConnection) url.openConnection();
          connexion.setUseCaches(false);
          String prefixe = connexion.getEntryName();
          try (JarFile jar = connexion.getJarFile()) {
            for (JarEntry entree : Collections.list(jar.entries())) {
              String nom = entree.getName();
              if (!entree.isDirectory() && nom.startsWith(prefixe)) {
                String reste = nom.substring(prefixe.length());
                if (!reste.contains("/") && reste.endsWith(extension)) {
                  noms.add(reste);
                }
              }
            }
          }
        } else {
          try (Stream<Path> flux = Files.list(Path.of(url.toURI()))) {
            flux.filter(Files::isRegularFile)
                .map(p -> p.getFileName().toString())
                .filter(n -> n.endsWith(extension))
                .forEach(noms::add);
          }
        }
      } catch (IOException | URISyntaxException | RuntimeException e) {
        throw new SemantiqueException("Dossier illisible : " + racine + dossier, e);
      }
      return List.copyOf(noms);
    }
  }
}
