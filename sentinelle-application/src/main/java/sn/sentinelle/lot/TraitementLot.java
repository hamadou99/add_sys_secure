package sn.sentinelle.lot;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import sn.sentinelle.config.AsyncConfiguration;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.ingestion.ContexteIngestion;
import sn.sentinelle.ingestion.FhirAuditEventAdapter;
import sn.sentinelle.ingestion.IngesteurPivot;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.ingestion.Pseudonymiseur;
import sn.sentinelle.ingestion.Rejet;
import sn.sentinelle.ingestion.ResultatIngestion;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.MagasinFaits;
import sn.sentinelle.semantique.MoteurRegles;
import sn.sentinelle.semantique.ValidateurQualite;

/**
 * Traitement d'un lot reçu (L3.4, docs/03 §3, étapes 3 à 6) : lecture et validation (module
 * ingestion), conversion FHIR au besoin, validation SHACL du lot (EF-ING-06), écriture dans le
 * graphe de l'établissement, statut et rapport. Un seul fil ({@link
 * AsyncConfiguration#POOL_INGESTION}) : les lots sont traités dans l'ordre de dépôt.
 */
@Component
public class TraitementLot {

  private static final Logger LOG = LoggerFactory.getLogger(TraitementLot.class);

  private final LotIngestionRepository lots;
  private final EtablissementRepository etablissements;
  private final EtablissementService serviceEtablissement;
  private final MagasinFaits magasin;
  private final ActifsSemantiques actifs;
  private final MoteurRegles regles;
  private final ValidateurQualite qualite;
  private final SentinelleProperties proprietes;

  public TraitementLot(
      LotIngestionRepository lots,
      EtablissementRepository etablissements,
      EtablissementService serviceEtablissement,
      MagasinFaits magasin,
      ActifsSemantiques actifs,
      MoteurRegles regles,
      ValidateurQualite qualite,
      SentinelleProperties proprietes) {
    this.lots = lots;
    this.etablissements = etablissements;
    this.serviceEtablissement = serviceEtablissement;
    this.magasin = magasin;
    this.actifs = actifs;
    this.regles = regles;
    this.qualite = qualite;
    this.proprietes = proprietes;
  }

  @Async(AsyncConfiguration.POOL_INGESTION)
  public void traiter(UUID idLot) {
    LotIngestion lot = lots.findById(idLot).orElse(null);
    if (lot == null) {
      return;
    }
    lot.demarrer();
    lot = lots.save(lot);
    try {
      Etablissement etab = etablissements.findById(lot.getEtablissementId()).orElseThrow();
      executer(lot, etab);
    } catch (RuntimeException | IOException e) {
      LOG.error("Batch {} failed", idLot, e);
      lot.echouer("Erreur technique pendant le traitement du fichier : " + e.getMessage());
    }
    lots.save(lot);
  }

  private void executer(LotIngestion lot, Etablissement etab) throws IOException {
    String code = etab.getCode();
    Pseudonymiseur pseudonymiseur = serviceEtablissement.pseudonymiseur(etab);
    IriPivot iri = IriPivot.pour(proprietes.iriBase(), code);
    Model faits = magasin.copier(code);
    ContexteIngestion contexte = new ContexteIngestion(iri, faits);
    IngesteurPivot ingesteur =
        new IngesteurPivot(pseudonymiseur, proprietes.ingestion().seuilRejet());
    Path fichier = proprietes.lots().resolve(code).resolve(lot.getId().toString());

    List<RejetLot> remarques = new ArrayList<>();
    ResultatIngestion resultat;
    try (InputStream flux = Files.newInputStream(fichier)) {
      if (lot.getType() == TypeLot.FHIR_AUDITEVENT) {
        FhirAuditEventAdapter.Resultat converti =
            new FhirAuditEventAdapter(pseudonymiseur).convertir(flux);
        converti.avertissements().forEach(a -> remarques.add(new RejetLot(0, a)));
        resultat = ingesteur.ingerer(lot.getType().pivot(), converti.versFlux(), contexte);
      } else {
        resultat = ingesteur.ingerer(lot.getType().pivot(), flux, contexte);
      }
    }

    List<RejetLot> rejets = new ArrayList<>();
    if (resultat.motifRefus() != null) {
      rejets.add(new RejetLot(0, resultat.motifRefus()));
    }
    rejets.addAll(remarques);
    for (Rejet r : resultat.rejets()) {
      rejets.add(new RejetLot(r.ligne(), r.motif()));
    }

    List<ViolationLot> rapport = List.of();
    if (resultat.statut() != sn.sentinelle.ingestion.StatutIngestion.REFUSE) {
      rapport = validerQualite(faits, resultat.modele());
      IngesteurPivot.stocker(resultat, magasin, code);
    }
    lot.terminer(
        StatutLot.valueOf(resultat.statut().name()),
        resultat.nbLignes(),
        resultat.nbRejets(),
        resultat.nbTriplets(),
        rejets,
        rapport);
    LOG.info(
        "Batch {} ({}) for {}: {} lines, {} rejected, status {}",
        lot.getId(),
        lot.getType(),
        code,
        resultat.nbLignes(),
        resultat.nbRejets(),
        resultat.statut());
  }

  /**
   * Validation SHACL (EF-ING-06) : les formes s'appliquent à la TBox, aux faits déjà connus et au
   * lot, après inférences (voir décision L1.6) ; seules les violations des sujets du lot sont
   * rapportées.
   */
  private List<ViolationLot> validerQualite(Model faits, Model lot) {
    Model donnees = actifs.modeleExecution(ModelFactory.createDefaultModel().add(faits).add(lot));
    regles.appliquer(donnees);
    Set<String> sujets =
        lot.listSubjects().filterKeep(Resource::isURIResource).mapWith(Resource::getURI).toSet();
    return qualite.valider(donnees).stream()
        .filter(v -> sujets.contains(v.noeud()))
        .map(v -> new ViolationLot(v.noeud(), v.chemin(), v.message(), v.severite().name()))
        .collect(Collectors.toList());
  }
}
