package sn.sentinelle.ingestion;

import java.util.Optional;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;

/**
 * Ce que l'ingestion sait déjà d'un établissement : son graphe de faits (lots précédents). Sert à
 * vérifier les références d'un fichier (EF-ING-03) et à résoudre l'IRI d'un patient et son dossier
 * (le mapping Python le fait en mémoire sur tout le jeu, l'ingestion Java fichier par fichier).
 */
public final class ContexteIngestion {

  private final IriPivot iri;
  private final Model faits;

  public ContexteIngestion(IriPivot iri, Model faits) {
    this.iri = iri;
    this.faits = faits;
  }

  /** Contexte d'un établissement sans faits. */
  public static ContexteIngestion vide(IriPivot iri) {
    return new ContexteIngestion(iri, ModelFactory.createDefaultModel());
  }

  public IriPivot iri() {
    return iri;
  }

  /** Une entité référencée existe dans le graphe (au moins un triplet dont elle est sujet). */
  public boolean existe(Entite entite, String id) {
    if (entite == Entite.CATEGORIE && Vocabulaire.CATEGORIES_ONTO.contains(id)
        || entite == Entite.ROLE && Vocabulaire.ROLES_ONTO.contains(id)) {
      return true;
    }
    if (entite == Entite.PATIENT) {
      return patient(id).isPresent();
    }
    Resource r = faits.createResource(iri(entite, id));
    return faits.contains(r, null, (RDFNode) null);
  }

  /** IRI d'une entité référencée (catégorie et rôle de l'ontologie compris). */
  public String iri(Entite entite, String id) {
    return switch (entite) {
      case CATEGORIE ->
          Vocabulaire.CATEGORIES_ONTO.contains(id)
              ? Vocabulaire.HAO + id
              : iri.iri(entite.segment(), id);
      case ROLE ->
          Vocabulaire.ROLES_ONTO.contains(id)
              ? Vocabulaire.HAO + id
              : iri.iri(entite.segment(), id);
      case PATIENT -> patient(id).map(Resource::getURI).orElse(iri.iri(entite.segment(), id));
      default -> iri.iri(entite.segment(), id);
    };
  }

  /**
   * Sujet connu qui porte ce pseudonyme ({@code hao:identifiantPatient}) : un patient, ou une
   * personne du personnel qui a déclaré son dossier (A04).
   */
  Optional<Resource> patient(String pseudo) {
    return faits
        .listResourcesWithProperty(Vocabulaire.IDENTIFIANT_PATIENT, pseudo)
        .filterKeep(Resource::isURIResource)
        .nextOptional();
  }

  /** Identifiant du dossier d'un patient connu, s'il en a un. */
  public Optional<String> dossier(String pseudo) {
    Optional<Resource> patient = patient(pseudo);
    if (patient.isEmpty()) {
      return Optional.empty();
    }
    String prefixe = iri.prefixe("dossier");
    return faits
        .listStatements(null, Vocabulaire.DOSSIER_DE, patient.get())
        .mapWith(Statement::getSubject)
        .filterKeep(d -> d.isURIResource() && d.getURI().startsWith(prefixe))
        .mapWith(d -> IriPivot.decoder(d.getURI().substring(prefixe.length())))
        .toList()
        .stream()
        .sorted()
        .findFirst();
  }

  /** Entités référencées par les fichiers pivot, avec le segment de leur IRI. */
  public enum Entite {
    SERVICE("service", "service"),
    CATEGORIE("categorie", "catégorie"),
    ROLE("role", "rôle"),
    SYSTEME("systeme", "système"),
    PERSONNE("personne", "personne"),
    COMPTE("compte", "compte"),
    PATIENT("patient", "patient");

    private final String segment;
    private final String libelle;

    Entite(String segment, String libelle) {
      this.segment = segment;
      this.libelle = libelle;
    }

    public String segment() {
      return segment;
    }

    public String libelle() {
      return libelle;
    }
  }
}
