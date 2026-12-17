package sn.sentinelle.lot;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.IntrouvableException;

/**
 * Dépôt des fichiers (L3.4, docs/03 §3) : copie dans le répertoire des lots avec calcul de
 * l'empreinte SHA-256 en flux, refus d'un fichier identique déjà accepté ({@code 409}), puis
 * traitement asynchrone par {@link TraitementLot}.
 */
@Service
public class IngestionService {

  private final EtablissementService etablissements;
  private final LotIngestionRepository lots;
  private final TraitementLot traitement;
  private final Path repertoireLots;

  public IngestionService(
      EtablissementService etablissements,
      LotIngestionRepository lots,
      TraitementLot traitement,
      SentinelleProperties proprietes) {
    this.etablissements = etablissements;
    this.lots = lots;
    this.traitement = traitement;
    this.repertoireLots = proprietes.lots();
  }

  /**
   * Enregistre un fichier et lance son traitement. Le lot est renvoyé à l'état {@code RECU}.
   *
   * @throws ConflitException si le même fichier (même empreinte, même type) est déjà importé ou en
   *     cours de traitement
   */
  public LotIngestion deposer(
      String codeEtablissement, TypeLot type, String nomFichier, InputStream flux, String par) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    UUID idFichier = UUID.randomUUID();
    Path fichier = cheminFichier(etab.getCode(), idFichier);
    String empreinte = copier(flux, fichier);

    Optional<LotIngestion> existant =
        lots.findByEtablissementIdAndEmpreinteSha256AndType(etab.getId(), empreinte, type);
    LotIngestion lot;
    if (existant.isPresent()) {
      lot = existant.get();
      if (lot.getStatut().bloqueUnNouveauDepot()) {
        supprimer(fichier);
        throw new ConflitException(
            "Fichier identique déjà déposé (lot "
                + lot.getId()
                + ", statut "
                + lot.getStatut()
                + ").");
      }
      // Fichier refusé ou en échec : le nouveau dépôt reprend la même ligne (clé unique docs/04).
      supprimer(cheminFichier(etab.getCode(), lot.getId()));
      lot.recevoir(nomFichier(nomFichier), par);
    } else {
      lot = new LotIngestion(etab.getId(), type, nomFichier(nomFichier), empreinte, par);
    }
    deplacer(fichier, cheminFichier(etab.getCode(), lot.getId()));
    lot = lots.save(lot);
    traitement.traiter(lot.getId());
    return lot;
  }

  public Page<LotIngestion> lister(String codeEtablissement, int page, int taille) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    return lots.findByEtablissementIdOrderByRecuLeDesc(etab.getId(), PageRequest.of(page, taille));
  }

  public LotIngestion trouver(String codeEtablissement, UUID id) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    return lots.findByIdAndEtablissementId(id, etab.getId())
        .orElseThrow(() -> new IntrouvableException("Lot introuvable : " + id));
  }

  /** Fichier conservé d'un lot : {@code {lots}/{etab}/{id}}. */
  Path cheminFichier(String codeEtablissement, UUID idLot) {
    return repertoireLots.resolve(codeEtablissement).resolve(idLot.toString());
  }

  private static String nomFichier(String nom) {
    String simple =
        nom == null || nom.isBlank() ? "fichier" : Path.of(nom).getFileName().toString();
    return simple.length() > 255 ? simple.substring(0, 255) : simple;
  }

  /** Copie le flux dans {@code cible} et renvoie son empreinte SHA-256 en hexadécimal. */
  private static String copier(InputStream flux, Path cible) {
    try {
      Files.createDirectories(cible.getParent());
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      try (InputStream entree = new DigestInputStream(flux, sha);
          OutputStream sortie = Files.newOutputStream(cible)) {
        entree.transferTo(sortie);
      }
      return HexFormat.of().formatHex(sha.digest());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void deplacer(Path source, Path cible) {
    try {
      Files.move(source, cible, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void supprimer(Path fichier) {
    try {
      Files.deleteIfExists(fichier);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
