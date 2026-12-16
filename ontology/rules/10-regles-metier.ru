# 10-regles-metier.ru
# Traduction en SPARQL Update des règles SWRL R1 à R4 du projet HealthAccessOnto.
# Les quatre règles sont DL-safe et entrent dans le profil OWL 2 RL :
# un moteur de règles en chaînage avant suffit, sans raisonneur DL.
# À exécuter après 00-inference.ru.

PREFIX hao:  <https://example.org/healthaccessonto#>
PREFIX rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
PREFIX xsd:  <http://www.w3.org/2001/XMLSchema#>

# R1  RelationDeSoin(?r) ∧ concerneProfessionnel(?r,?p) ∧ concernePatient(?r,?x) ∧ estActif(?r,true) → traite(?p,?x)
INSERT { ?p hao:traite ?x }
WHERE  {
  ?r rdf:type hao:RelationDeSoin ;
     hao:concerneProfessionnel ?p ;
     hao:concernePatient ?x ;
     hao:estActif true .
} ;

# R2  occupeRole(?p,?role) ∧ RoleClinique(?role) ∧ traite(?p,?x) ∧ aPourDossier(?x,?d) → peutLire(?p,?d)
INSERT { ?p hao:peutLire ?d }
WHERE  {
  ?p hao:occupeRole ?role ;
     hao:traite ?x .
  ?role rdf:type hao:RoleClinique .
  ?x hao:aPourDossier ?d .
} ;

# R3  occupeRole(?p,admin) ∧ occupeRole(?p,auditeur) → PersonneEnConflitSoD(?p)
#     Généralisée : tout couple de rôles déclarés hao:incompatibleAvec.
#     La règle du cours reste vraie : la matrice de référence déclare admin ⟂ auditeur.
INSERT { ?p rdf:type hao:PersonneEnConflitSoD }
WHERE  {
  ?p hao:occupeRole ?r1 , ?r2 .
  ?r1 hao:incompatibleAvec ?r2 .
} ;

# R4  dateDepart(?p,?date) ∧ proprietaire(?c,?p) ∧ estActif(?c,true) → CompteAResilier(?c)
#     Comme dans le cours, la règle ne compare pas la date à « maintenant » :
#     toute date de départ connue suffit. La comparaison temporelle est faite par la détection B01.
INSERT { ?c rdf:type hao:CompteAResilier }
WHERE  {
  ?p hao:dateDepart ?date .
  ?c hao:proprietaire ?p ;
     hao:estActif true .
}
