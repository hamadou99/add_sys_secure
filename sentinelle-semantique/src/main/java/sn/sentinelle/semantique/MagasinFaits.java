package sn.sentinelle.semantique;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.jena.query.Dataset;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.system.StreamRDF;
import org.apache.jena.riot.system.StreamRDFLib;
import org.apache.jena.riot.system.StreamRDFWrapper;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.system.Txn;
import org.apache.jena.tdb2.TDB2Factory;
import org.apache.jena.vocabulary.RDF;

/**
 * Magasin des faits RDF (L1.7) : TDB2 sur disque, un graphe nommé {@code
 * urn:sentinelle:etab:{code}:faits} par établissement. Toutes les opérations sont transactionnelles
 * ; les exécutions travaillent sur une copie mémoire (docs/03 §4).
 */
public final class MagasinFaits implements AutoCloseable {

  private static final Pattern CODE_ETABLISSEMENT =
      Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

  private final Dataset dataset;

  private MagasinFaits(Dataset dataset) {
    this.dataset = dataset;
  }

  /** Ouvre (ou crée) le magasin TDB2 du répertoire donné. */
  public static MagasinFaits ouvrir(Path repertoire) {
    return new MagasinFaits(TDB2Factory.connectDataset(repertoire.toString()));
  }

  /** Magasin TDB2 en mémoire, pour les tests. */
  public static MagasinFaits enMemoire() {
    return new MagasinFaits(TDB2Factory.createDataset());
  }

  /**
   * Nom du graphe des faits d'un établissement.
   *
   * @throws IllegalArgumentException si le code n'est pas alphanumérique (tirets et soulignés
   *     admis, 64 caractères au plus)
   */
  public static String nomGraphe(String codeEtablissement) {
    if (codeEtablissement == null || !CODE_ETABLISSEMENT.matcher(codeEtablissement).matches()) {
      throw new IllegalArgumentException("Code d'établissement invalide : " + codeEtablissement);
    }
    return "urn:sentinelle:etab:" + codeEtablissement + ":faits";
  }

  /** Ajoute les triplets d'un lot d'événements (accès, sessions, relations de soin). */
  public void ajouter(String codeEtablissement, Model lot) {
    String graphe = nomGraphe(codeEtablissement);
    Txn.executeWrite(dataset, () -> dataset.getNamedModel(graphe).add(lot));
  }

  /**
   * Remplace l'état des sujets d'un lot de référentiel (personnes, comptes, rôles…) : tous les
   * triplets dont ces sujets sont sujet sont retirés, puis ceux du lot ajoutés (dernier état
   * connu).
   */
  public void remplacerSujets(String codeEtablissement, Model referentiel) {
    String graphe = nomGraphe(codeEtablissement);
    List<Resource> sujets = referentiel.listSubjects().filterKeep(Resource::isURIResource).toList();
    Txn.executeWrite(
        dataset,
        () -> {
          Model faits = dataset.getNamedModel(graphe);
          for (Resource sujet : sujets) {
            faits.removeAll(sujet, null, null);
          }
          faits.add(referentiel);
        });
  }

  /** Copie mémoire des faits d'un établissement (vide s'il n'en a pas). */
  public Model copier(String codeEtablissement) {
    String graphe = nomGraphe(codeEtablissement);
    return Txn.calculateRead(
        dataset, () -> ModelFactory.createDefaultModel().add(dataset.getNamedModel(graphe)));
  }

  /** Nombre de triplets des faits d'un établissement. */
  public long taille(String codeEtablissement) {
    String graphe = nomGraphe(codeEtablissement);
    return Txn.calculateRead(dataset, () -> dataset.getNamedModel(graphe).size());
  }

  /** Supprime tous les faits d'un établissement ; les autres établissements ne sont pas touchés. */
  public void purger(String codeEtablissement) {
    String graphe = nomGraphe(codeEtablissement);
    Txn.executeWrite(dataset, () -> dataset.getNamedModel(graphe).removeAll());
  }

  /** Bilan d'une purge : événements retirés par type et triplets supprimés. */
  public record BilanPurge(long acces, long sessions, long relationsDeSoin, long triplets) {}

  private static final String HAO = "https://example.org/healthaccessonto#";
  private static final Resource DEMANDE_ACCES =
      ResourceFactory.createResource(HAO + "DemandeAcces");
  private static final Resource SESSION =
      ResourceFactory.createResource(HAO + "SessionPrivilegiee");
  private static final Resource RELATION = ResourceFactory.createResource(HAO + "RelationDeSoin");

  /**
   * Purge selon la durée de conservation (EF-ADM-04) : retire les événements antérieurs à la
   * limite, c'est-à-dire les accès ({@code hao:DemandeAcces}) dont {@code prov:startedAtTime} est
   * avant la limite, et les sessions à privilèges et relations de soin <em>terminées</em> ({@code
   * prov:endedAtTime}) avant la limite. Tous les triplets où ces événements sont sujet ou objet
   * sont supprimés. Les référentiels (personnes, comptes, rôles, patients pseudonymisés) sont un
   * dernier état connu et ne sont pas touchés ; une relation ou une session encore ouverte est
   * conservée.
   */
  public BilanPurge purgerAvant(String codeEtablissement, Instant limite) {
    String graphe = nomGraphe(codeEtablissement);
    return Txn.calculateWrite(
        dataset,
        () -> {
          Model faits = dataset.getNamedModel(graphe);
          long avant = faits.size();
          List<Resource> acces =
              anterieurs(faits, DEMANDE_ACCES, DureeSessionEnricher.STARTED_AT_TIME, limite);
          List<Resource> sessions =
              anterieurs(faits, SESSION, DureeSessionEnricher.ENDED_AT_TIME, limite);
          List<Resource> relations =
              anterieurs(faits, RELATION, DureeSessionEnricher.ENDED_AT_TIME, limite);
          for (List<Resource> evenements : List.of(acces, sessions, relations)) {
            for (Resource e : evenements) {
              faits.removeAll(e, null, null);
              faits.removeAll(null, null, e);
            }
          }
          return new BilanPurge(
              acces.size(), sessions.size(), relations.size(), avant - faits.size());
        });
  }

  /** Sujets du type donné dont la date (propriété {@code date}) est strictement avant la limite. */
  private static List<Resource> anterieurs(
      Model faits, Resource type, Property date, Instant limite) {
    List<Resource> resultat = new ArrayList<>();
    for (Resource sujet : faits.listSubjectsWithProperty(RDF.type, type).toList()) {
      Statement s = sujet.getProperty(date);
      if (s == null) {
        continue;
      }
      RDFNode valeur = s.getObject();
      Instant instant = instant(valeur);
      if (instant != null && instant.isBefore(limite)) {
        resultat.add(sujet);
      }
    }
    return resultat;
  }

  private static Instant instant(RDFNode valeur) {
    if (!valeur.isLiteral()) {
      return null;
    }
    try {
      return Instant.parse(valeur.asLiteral().getLexicalForm());
    } catch (java.time.format.DateTimeParseException e) {
      try {
        return java.time.OffsetDateTime.parse(valeur.asLiteral().getLexicalForm()).toInstant();
      } catch (java.time.format.DateTimeParseException e2) {
        return null;
      }
    }
  }

  /**
   * Écrit tous les graphes du magasin en N-Quads (sauvegarde, L8.1), dans une seule transaction de
   * lecture : la copie est cohérente même si une ingestion écrit en même temps.
   *
   * @return nombre de quadruplets écrits
   */
  public long exporter(OutputStream sortie) {
    return Txn.calculateRead(
        dataset,
        () -> {
          long n = dataset.asDatasetGraph().stream().count();
          RDFDataMgr.write(sortie, dataset.asDatasetGraph(), Lang.NQUADS);
          return n;
        });
  }

  /**
   * Charge des N-Quads produits par {@link #exporter} (restauration, L8.1), en une transaction
   * d'écriture : en cas d'erreur de lecture, rien n'est ajouté.
   *
   * @return nombre de quadruplets lus
   */
  public long importer(InputStream entree) {
    return Txn.calculateWrite(
        dataset,
        () -> {
          long[] n = {0};
          StreamRDF cible = StreamRDFLib.dataset(dataset.asDatasetGraph());
          StreamRDF compteur =
              new StreamRDFWrapper(cible) {
                @Override
                public void quad(Quad quad) {
                  n[0]++;
                  super.quad(quad);
                }
              };
          RDFParser.source(entree).lang(Lang.NQUADS).parse(compteur);
          return n[0];
        });
  }

  /** Nombre total de quadruplets, tous graphes confondus. */
  public long tailleTotale() {
    return Txn.calculateRead(dataset, () -> dataset.asDatasetGraph().stream().count());
  }

  @Override
  public void close() {
    dataset.close();
  }
}
