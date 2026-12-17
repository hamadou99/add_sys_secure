package sn.sentinelle.ingestion;

import java.util.Set;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;

/** Termes de HealthAccessOnto, PROV, ODRL et FOAF utilisés par le mapping ({@code docs/04} §4). */
final class Vocabulaire {

  static final String HAO = "https://example.org/healthaccessonto#";
  static final String PROV = "http://www.w3.org/ns/prov#";
  static final String ODRL = "http://www.w3.org/ns/odrl/2/";
  static final String FOAF = "http://xmlns.com/foaf/0.1/";

  /** Catégories du référentiel qui sont des individus de l'ontologie. */
  static final Set<String> CATEGORIES_ONTO =
      Set.of(
          "donnees_administratives",
          "donnees_cliniques",
          "donnees_psychiatriques",
          "donnees_genetiques",
          "donnees_vih");

  /** Rôles du référentiel qui sont des individus de l'ontologie. */
  static final Set<String> ROLES_ONTO =
      Set.of("role_medecin", "role_infirmier", "role_admin_systeme", "role_auditeur");

  private Vocabulaire() {}

  static Resource hao(String local) {
    return ResourceFactory.createResource(HAO + local);
  }

  static Property haoP(String local) {
    return ResourceFactory.createProperty(HAO, local);
  }

  static Property provP(String local) {
    return ResourceFactory.createProperty(PROV, local);
  }

  static final Property IDENTIFIANT_PATIENT = haoP("identifiantPatient");
  static final Property DOSSIER_DE = haoP("dossierDe");
  static final Property FOAF_NAME = ResourceFactory.createProperty(FOAF, "name");
}
