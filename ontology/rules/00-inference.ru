# 00-inference.ru
# Matérialise les inférences OWL dont les règles et les détections ont besoin.
# Remplace un raisonneur OWL DL complet (HermiT ne passe pas à l'échelle des journaux) :
# seules des inférences du profil OWL 2 RL sont reproduites ici.
# Idempotent : peut être rejoué autant de fois que nécessaire.
# Ordre d'exécution : ce fichier, puis R1 à R4 (voir docs/05-catalogue-detections.md).

PREFIX hao:  <https://example.org/healthaccessonto#>
PREFIX rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
PREFIX owl:  <http://www.w3.org/2002/07/owl#>

# I1 Fermeture des sous-classes (rdfs9 + rdfs11)
INSERT { ?x rdf:type ?super }
WHERE  { ?x rdf:type ?c . ?c rdfs:subClassOf+ ?super . FILTER(isIRI(?super)) } ;

# I2 Propriétés inverses déclarées dans l'ontologie
INSERT { ?e hao:appartientAuDossier ?d } WHERE { ?d hao:contientElement ?e } ;
INSERT { ?d hao:contientElement ?e }     WHERE { ?e hao:appartientAuDossier ?d } ;
INSERT { ?p hao:aPourDossier ?d }        WHERE { ?d hao:dossierDe ?p } ;
INSERT { ?d hao:dossierDe ?p }           WHERE { ?p hao:aPourDossier ?d } ;
INSERT { ?r hao:estOccupePar ?p }        WHERE { ?p hao:occupeRole ?r } ;

# I3 Professionnel ≡ Personne ⊓ ∃occupeRole.Role
INSERT { ?p rdf:type hao:Professionnel }
WHERE  { ?p hao:occupeRole ?r } ;

# I4 Classes définies par hasValue sur le rôle
INSERT { ?p rdf:type hao:Medecin }      WHERE { ?p hao:occupeRole hao:role_medecin } ;
INSERT { ?p rdf:type hao:Infirmier }    WHERE { ?p hao:occupeRole hao:role_infirmier } ;
INSERT { ?p rdf:type hao:AdminSysteme } WHERE { ?p hao:occupeRole hao:role_admin_systeme } ;
INSERT { ?p rdf:type hao:Auditeur }     WHERE { ?p hao:occupeRole hao:role_auditeur } ;

# I5 CategorieSensible ≡ niveauSensibilite value 3 ; ElementSensible ≡ ∃aPourCategorie.CategorieSensible
INSERT { ?c rdf:type hao:CategorieSensible }
WHERE  { ?c hao:niveauSensibilite ?n . FILTER(?n = 3) } ;
INSERT { ?e rdf:type hao:ElementSensible }
WHERE  { ?e hao:aPourCategorie ?c . ?c rdf:type hao:CategorieSensible } ;

# I6 Classes définies sur la demande d'accès
INSERT { ?a rdf:type hao:AccesBreakGlass } WHERE { ?a hao:dansContexte hao:urgence } ;
INSERT { ?a rdf:type hao:AccesRefuse }     WHERE { ?a hao:aPourDecision hao:refuse } ;

# I7 Symétrie de l'incompatibilité de rôles (extension Sentinelle)
INSERT { ?r2 hao:incompatibleAvec ?r1 } WHERE { ?r1 hao:incompatibleAvec ?r2 }
