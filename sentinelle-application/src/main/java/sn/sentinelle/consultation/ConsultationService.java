package sn.sentinelle.consultation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.StmtIterator;
import org.springframework.stereotype.Service;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.MagasinFaits;
import sn.sentinelle.semantique.MoteurConsultation;
import sn.sentinelle.semantique.MoteurRegles;
import sn.sentinelle.semantique.Tableau;

/**
 * Consultations C01 à C05 (EF-CON-02 à EF-CON-05, L6.6) : la requête du catalogue {@code
 * ontology/consultations/} est exécutée telle quelle sur les faits de l'établissement, après
 * application des règles, comme une exécution de détection (docs/03 §4).
 */
@Service
public class ConsultationService {

  /** Résultat rendu à l'API : une chaîne par cellule, {@code null} si la variable est non liée. */
  public record Resultat(List<String> colonnes, List<List<String>> lignes) {}

  private static final Property IDENTIFIANT_PATIENT =
      ResourceFactory.createProperty("https://example.org/healthaccessonto#identifiantPatient");

  private final EtablissementService etablissements;
  private final ActifsSemantiques actifs;
  private final MagasinFaits magasin;
  private final MoteurRegles regles;
  private final MoteurConsultation moteur;
  private final SentinelleProperties proprietes;

  public ConsultationService(
      EtablissementService etablissements,
      ActifsSemantiques actifs,
      MagasinFaits magasin,
      MoteurRegles regles,
      MoteurConsultation moteur,
      SentinelleProperties proprietes) {
    this.etablissements = etablissements;
    this.actifs = actifs;
    this.magasin = magasin;
    this.regles = regles;
    this.moteur = moteur;
    this.proprietes = proprietes;
  }

  public Resultat equipeSoin(String etab, String pseudoPatient) {
    Model modele = modele(etab);
    Resource patient = patient(modele, etab, pseudoPatient);
    return executer("C01", modele, Map.of("patient", patient));
  }

  public Resultat politiques(String etab) {
    return executer("C02", modele(etab), Map.of());
  }

  public Resultat accesRefuses(String etab) {
    return executer("C03", modele(etab), Map.of());
  }

  public Resultat statistiques(String etab) {
    return executer("C04", modele(etab), Map.of());
  }

  public Resultat pisteAudit(String etab, String dossier) {
    Resource iri = ResourceFactory.createResource(iri(etab).iri("dossier", dossier.strip()));
    return executer("C05", modele(etab), Map.of("dossier", iri));
  }

  private Model modele(String codeEtablissement) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    Model modele = actifs.modeleExecution(magasin.copier(etab.getCode()));
    regles.appliquer(modele);
    return modele;
  }

  private IriPivot iri(String etab) {
    return IriPivot.pour(proprietes.iriBase(), etab);
  }

  /** Patient qui porte ce pseudonyme ; à défaut, l'IRI qu'il aurait (résultat vide). */
  private Resource patient(Model modele, String etab, String pseudo) {
    StmtIterator it =
        modele.listStatements(null, IDENTIFIANT_PATIENT, modele.createLiteral(pseudo.strip()));
    try {
      if (it.hasNext()) {
        return it.next().getSubject();
      }
    } finally {
      it.close();
    }
    return ResourceFactory.createResource(iri(etab).iri("patient", pseudo.strip()));
  }

  private Resultat executer(String code, Model modele, Map<String, RDFNode> parametres) {
    Tableau t = moteur.executer(actifs.consultation(code), modele, parametres);
    List<List<String>> lignes = new ArrayList<>(t.lignes().size());
    for (List<RDFNode> ligne : t.lignes()) {
      List<String> valeurs = new ArrayList<>(ligne.size());
      for (RDFNode n : ligne) {
        valeurs.add(texte(n));
      }
      lignes.add(valeurs);
    }
    return new Resultat(t.colonnes(), lignes);
  }

  /** Littéral : forme lexicale ; IRI : identifiant source (dernier segment décodé). */
  static String texte(RDFNode n) {
    if (n == null) {
      return null;
    }
    if (n.isLiteral()) {
      Literal l = n.asLiteral();
      return l.getLexicalForm();
    }
    if (n.isURIResource()) {
      String uri = n.asResource().getURI();
      int i = Math.max(uri.lastIndexOf('/'), uri.lastIndexOf('#'));
      return IriPivot.decoder(uri.substring(i + 1));
    }
    return n.toString();
  }
}
