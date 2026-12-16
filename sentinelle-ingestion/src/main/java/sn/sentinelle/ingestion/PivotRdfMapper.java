package sn.sentinelle.ingestion;

import static sn.sentinelle.ingestion.Vocabulaire.hao;
import static sn.sentinelle.ingestion.Vocabulaire.haoP;
import static sn.sentinelle.ingestion.Vocabulaire.provP;

import java.util.Collection;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import sn.sentinelle.ingestion.ContexteIngestion.Entite;
import sn.sentinelle.ingestion.LignePivot.Action;
import sn.sentinelle.semantique.DureeSessionEnricher;

/**
 * Mapping pivot → RDF (L2.4), implémentation Java de {@code tools/pivot_vers_rdf.py} qui fait foi :
 * pour les mêmes fichiers, le graphe est isomorphe ({@code MappingIsomorphismTest}). Les IRI sont
 * déterministes ({@link IriPivot}) : réimporter une ligne réécrit les mêmes triplets (EF-ING-04).
 * Le patient et le dossier d'un accès sont résolus dans le {@link ContexteIngestion} (fichiers
 * déposés avant).
 */
public final class PivotRdfMapper {

  private static final Property LIBELLE = RDFS.label;
  private static final Property IDENTIFIANT_SOURCE = haoP("identifiantSource");
  private static final Property STARTED = provP("startedAtTime");
  private static final Property ENDED = provP("endedAtTime");

  private final ContexteIngestion contexte;
  private final IriPivot iri;

  public PivotRdfMapper(ContexteIngestion contexte) {
    this.contexte = contexte;
    this.iri = contexte.iri();
  }

  /** Graphe des lignes d'un fichier (sessions enrichies de leur durée effective, EF-ING-05). */
  public Model convertir(Collection<? extends LignePivot> lignes) {
    Model g = ModelFactory.createDefaultModel();
    for (LignePivot ligne : lignes) {
      ajouter(g, ligne);
    }
    DureeSessionEnricher.enrichir(g);
    return g;
  }

  private void ajouter(Model g, LignePivot ligne) {
    switch (ligne) {
      case LignePivot.Service s -> {
        Resource r = res(g, Entite.SERVICE, s.id());
        if (s.rattacheA() == null) {
          r.addProperty(RDF.type, hao("Hopital"));
        } else {
          r.addProperty(RDF.type, hao("ServiceHospitalier"));
          r.addProperty(haoP("estRattacheA"), res(g, Entite.SERVICE, s.rattacheA()));
        }
        r.addProperty(LIBELLE, s.libelle(), "fr");
      }
      case LignePivot.Categorie c -> {
        Resource r = res(g, Entite.CATEGORIE, c.id());
        r.addProperty(RDF.type, hao("CategorieDonnees"));
        r.addProperty(LIBELLE, c.libelle(), "fr");
        r.addLiteral(haoP("niveauSensibilite"), entier(g, c.niveauSensibilite(), false));
        if (c.serviceId() != null) {
          r.addProperty(haoP("relevantDuService"), res(g, Entite.SERVICE, c.serviceId()));
        }
      }
      case LignePivot.Role ro -> {
        Resource r = res(g, Entite.ROLE, ro.id());
        r.addProperty(
            RDF.type,
            hao(ro.type() == LignePivot.TypeRole.CLINIQUE ? "RoleClinique" : "RoleTechnique"));
        r.addProperty(LIBELLE, ro.libelle(), "fr");
      }
      case LignePivot.RolesIncompatibles ri ->
          res(g, Entite.ROLE, ri.roleA())
              .addProperty(haoP("incompatibleAvec"), res(g, Entite.ROLE, ri.roleB()));
      case LignePivot.Politique p -> {
        Resource r = g.createResource(iri.iri("politique", p.id()));
        r.addProperty(
            RDF.type,
            hao(p.type() == LignePivot.TypePolitique.PERMISSION ? "Permission" : "Interdiction"));
        r.addProperty(LIBELLE, p.libelle(), "fr");
        r.addProperty(haoP("assigneA"), res(g, Entite.ROLE, p.roleId()));
        r.addProperty(haoP("porteSur"), res(g, Entite.CATEGORIE, p.categorieId()));
        r.addProperty(haoP("autoriseAction"), action(p.action()));
      }
      case LignePivot.Systeme s -> {
        Resource r = res(g, Entite.SYSTEME, s.id());
        r.addProperty(RDF.type, hao("SystemeInformatique"));
        r.addProperty(LIBELLE, s.libelle(), "fr");
      }
      case LignePivot.Personne p -> {
        Resource r = res(g, Entite.PERSONNE, p.id());
        r.addProperty(RDF.type, hao("Personne"));
        r.addLiteral(Vocabulaire.FOAF_NAME, g.createLiteral(p.nom()));
        r.addLiteral(IDENTIFIANT_SOURCE, g.createLiteral(p.id()));
        r.addProperty(haoP("membreDe"), res(g, Entite.SERVICE, p.serviceId()));
        for (String role : p.roles()) {
          r.addProperty(haoP("occupeRole"), res(g, Entite.ROLE, role));
        }
        dateTime(g, r, haoP("dateArrivee"), p.dateArrivee());
        dateTime(g, r, haoP("dateDepart"), p.dateDepart());
        if (p.patientPseudo() != null) {
          // Lien agent ↔ dossier personnel (A04), écrit dès personnes.csv (voir le script Python).
          r.addProperty(RDF.type, hao("Patient"));
          r.addLiteral(Vocabulaire.IDENTIFIANT_PATIENT, g.createLiteral(p.patientPseudo()));
        }
      }
      case LignePivot.Compte c -> {
        Resource r = res(g, Entite.COMPTE, c.id());
        r.addProperty(RDF.type, hao(c.privilegie() ? "ComptePrivilegie" : "Compte"));
        r.addProperty(LIBELLE, c.login(), "fr");
        r.addLiteral(IDENTIFIANT_SOURCE, g.createLiteral(c.id()));
        r.addLiteral(haoP("estActif"), booleen(g, c.actif()));
        if (c.privilegie()) {
          r.addProperty(haoP("donneAccesA"), res(g, Entite.SYSTEME, c.systemeId()));
        }
        if (c.proprietaireId() != null) {
          r.addProperty(haoP("proprietaire"), res(g, Entite.PERSONNE, c.proprietaireId()));
        }
        dateTime(g, r, haoP("derniereConnexion"), c.derniereConnexion());
      }
      case LignePivot.Patient p -> {
        Resource patient = res(g, Entite.PATIENT, p.pseudo());
        Resource dossier = g.createResource(iri.iri("dossier", p.dossierId()));
        patient.addProperty(RDF.type, hao("Patient"));
        patient.addLiteral(Vocabulaire.IDENTIFIANT_PATIENT, g.createLiteral(p.pseudo()));
        dossier.addProperty(RDF.type, hao("DossierPatient"));
        dossier.addProperty(LIBELLE, "Dossier " + p.dossierId(), "fr");
        dossier.addProperty(Vocabulaire.DOSSIER_DE, patient);
      }
      case LignePivot.RelationSoin rs -> {
        Resource r = g.createResource(iri.iri("relation", rs.id()));
        r.addProperty(RDF.type, hao("RelationDeSoin"));
        r.addProperty(haoP("concernePatient"), res(g, Entite.PATIENT, rs.patientPseudo()));
        if (rs.professionnelId() != null) {
          r.addProperty(
              haoP("concerneProfessionnel"), res(g, Entite.PERSONNE, rs.professionnelId()));
        } else {
          r.addProperty(haoP("concerneService"), res(g, Entite.SERVICE, rs.serviceId()));
        }
        dateTime(g, r, STARTED, rs.debut());
        dateTime(g, r, ENDED, rs.fin());
        // estActif conservé pour la règle R1 du cours : relation sans date de fin.
        r.addLiteral(haoP("estActif"), booleen(g, rs.fin() == null));
      }
      case LignePivot.Session s -> {
        Resource r = g.createResource(iri.iri("session", s.id()));
        r.addProperty(RDF.type, hao("SessionPrivilegiee"));
        r.addProperty(DureeSessionEnricher.VIA_COMPTE, res(g, Entite.COMPTE, s.compteId()));
        dateTime(g, r, STARTED, s.debut());
        r.addLiteral(haoP("dureeMaxMinutes"), entier(g, s.dureeMaxMinutes(), true));
        dateTime(g, r, ENDED, s.fin());
        if (s.approbateurId() != null) {
          r.addProperty(haoP("approuvePar"), res(g, Entite.PERSONNE, s.approbateurId()));
        }
      }
      case LignePivot.Acces a -> {
        String dossierId =
            contexte
                .dossier(a.patientPseudo())
                .orElseThrow(
                    () ->
                        new IllegalStateException(
                            "Dossier inconnu pour " + a.patientPseudo() + " (ligne non validée)"));
        Resource dossier = g.createResource(iri.iri("dossier", dossierId));
        // Granularité de l'élément : un élément par (dossier, catégorie).
        Resource element = g.createResource(iri.iri("element", dossierId + "-" + a.categorieId()));
        element.addProperty(RDF.type, hao("ElementDeDonnees"));
        element.addProperty(haoP("aPourCategorie"), res(g, Entite.CATEGORIE, a.categorieId()));
        element.addProperty(LIBELLE, a.categorieId() + " du dossier " + dossierId, "fr");
        dossier.addProperty(haoP("contientElement"), element);
        Resource r = g.createResource(iri.iri("acces", a.id()));
        r.addProperty(RDF.type, hao("DemandeAcces"));
        r.addLiteral(IDENTIFIANT_SOURCE, g.createLiteral(a.id()));
        dateTime(g, r, STARTED, a.horodatage());
        r.addProperty(haoP("demandeur"), res(g, Entite.PERSONNE, a.personneId()));
        if (a.compteId() != null) {
          r.addProperty(haoP("compteUtilise"), res(g, Entite.COMPTE, a.compteId()));
        }
        r.addProperty(haoP("cible"), element);
        r.addProperty(haoP("actionDemandee"), action(a.action()));
        r.addProperty(
            haoP("dansContexte"),
            hao(a.contexte() == LignePivot.Contexte.URGENCE ? "urgence" : "soinNormal"));
        r.addProperty(
            haoP("aPourDecision"),
            hao(a.decision() == LignePivot.Decision.ACCORDE ? "accorde" : "refuse"));
        if (a.justification() != null) {
          r.addLiteral(haoP("justification"), g.createLiteral(a.justification()));
        }
        if (a.poste() != null) {
          r.addLiteral(haoP("posteTravail"), g.createLiteral(a.poste()));
        }
      }
    }
  }

  private Resource res(Model g, Entite entite, String id) {
    return g.createResource(contexte.iri(entite, id));
  }

  private static RDFNode action(Action action) {
    return switch (action) {
      case READ -> ResourceFactory.createResource(Vocabulaire.ODRL + "read");
      case MODIFY -> ResourceFactory.createResource(Vocabulaire.ODRL + "modify");
      case EXPORT -> hao("exporter");
      case ADMIN -> hao("administrer");
    };
  }

  private static void dateTime(Model g, Resource r, Property p, Horodatage h) {
    if (h != null) {
      r.addLiteral(p, g.createTypedLiteral(h.texte(), XSDDatatype.XSDdateTime));
    }
  }

  private static Literal entier(Model g, int valeur, boolean positif) {
    return g.createTypedLiteral(
        Integer.toString(valeur),
        positif ? XSDDatatype.XSDpositiveInteger : XSDDatatype.XSDinteger);
  }

  private static Literal booleen(Model g, boolean valeur) {
    return g.createTypedLiteral(Boolean.toString(valeur), XSDDatatype.XSDboolean);
  }
}
