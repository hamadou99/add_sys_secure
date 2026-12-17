package sn.sentinelle.journal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Journal d'audit de l'outil (L5.5, docs/07 §4) : chaque entrée porte le hachage de la précédente.
 *
 * <p>{@code hachage = SHA-256(hachage_precedent ‖ horodatage ‖ utilisateur ‖ établissement ‖ action
 * ‖ ressource ‖ adresse IP ‖ résultat)}, champs séparés par un saut de ligne, valeur absente =
 * chaîne vide, horodatage ISO 8601 UTC à la microseconde (précision de PostgreSQL). La première
 * entrée a pour précédent 64 zéros.
 *
 * <p>Les écritures sont sérialisées par un verrou consultatif PostgreSQL tenu jusqu'à la fin de
 * leur transaction : deux entrées ne peuvent pas revendiquer le même précédent, même avec plusieurs
 * instances de l'application.
 */
@Service
public class JournalAuditService {

  public static final String GENESE = "0".repeat(64);

  /** Clé du verrou consultatif des écritures (« SENTJRNL »). */
  static final long CLE_VERROU = 0x53454e544a524e4cL;

  private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;

  private final JdbcTemplate jdbc;
  private final TransactionTemplate nouvelleTransaction;
  private final TransactionTemplate lecture;
  private final Clock horloge;

  public JournalAuditService(
      JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock horloge) {
    this.jdbc = jdbc;
    this.horloge = horloge;
    this.nouvelleTransaction = new TransactionTemplate(transactions);
    this.nouvelleTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.lecture = new TransactionTemplate(transactions);
    this.lecture.setReadOnly(true);
  }

  /** Écrit une entrée, dans sa propre transaction. */
  public EntreeJournal ecrire(
      String utilisateur,
      String etablissement,
      String action,
      String ressource,
      String adresseIp,
      ResultatJournal resultat) {
    String u = tronquer(utilisateur == null ? "anonyme" : utilisateur, 120);
    String e = tronquer(etablissement, 40);
    String a = tronquer(action, 60);
    String r = tronquer(ressource, 300);
    String ip = tronquer(adresseIp, 64);
    return nouvelleTransaction.execute(
        statut -> {
          jdbc.query("SELECT pg_advisory_xact_lock(?)", rs -> null, CLE_VERROU);
          String precedent =
              jdbc.query(
                  "SELECT hachage FROM journal_audit_outil ORDER BY id DESC LIMIT 1",
                  rs -> rs.next() ? rs.getString(1) : GENESE);
          Instant maintenant = horloge.instant().truncatedTo(ChronoUnit.MICROS);
          String hachage = hachage(precedent, maintenant, u, e, a, r, ip, resultat.name());
          Long id =
              jdbc.queryForObject(
                  "INSERT INTO journal_audit_outil (horodatage, utilisateur, etablissement_code,"
                      + " action, ressource, adresse_ip, resultat, hachage_precedent, hachage)"
                      + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
                  Long.class,
                  maintenant.atOffset(ZoneOffset.UTC),
                  u,
                  e,
                  a,
                  r,
                  ip,
                  resultat.name(),
                  precedent,
                  hachage);
          return new EntreeJournal(
              id, maintenant, u, e, a, r, ip, resultat.name(), precedent, hachage);
        });
  }

  /** Résultat de {@link #verifier()}. */
  public record Verification(boolean integre, long entreesVerifiees, Long premiereRupture) {}

  /**
   * Recalcule toute la chaîne, dans l'ordre des identifiants. Une entrée est rompue si son
   * précédent n'est pas le hachage de l'entrée qui la précède, ou si son hachage ne correspond pas
   * à ses champs.
   */
  public Verification verifier() {
    return lecture.execute(
        statut -> {
          long[] compte = {0};
          Long[] rupture = {null};
          String[] attendu = {GENESE};
          JdbcTemplate curseur = new JdbcTemplate(jdbc.getDataSource());
          curseur.setFetchSize(1000);
          curseur.query(
              "SELECT * FROM journal_audit_outil ORDER BY id",
              (RowCallbackHandler)
                  rs -> {
                    EntreeJournal e = entree(rs);
                    compte[0]++;
                    String recalcule =
                        hachage(
                            e.hachagePrecedent(),
                            e.horodatage(),
                            e.utilisateur(),
                            e.etablissement(),
                            e.action(),
                            e.ressource(),
                            e.adresseIp(),
                            e.resultat());
                    if (rupture[0] == null
                        && (!e.hachagePrecedent().equals(attendu[0])
                            || !recalcule.equals(e.hachage()))) {
                      rupture[0] = e.id();
                    }
                    attendu[0] = e.hachage();
                  });
          return new Verification(rupture[0] == null, compte[0], rupture[0]);
        });
  }

  /** Une page du journal, les plus récentes d'abord, limitée aux établissements donnés. */
  public record PageJournal(List<EntreeJournal> contenu, long total) {}

  public PageJournal lister(
      Collection<String> etablissements, String utilisateur, Instant depuis, int page, int taille) {
    if (etablissements.isEmpty()) {
      return new PageJournal(List.of(), 0);
    }
    StringBuilder where = new StringBuilder(" WHERE etablissement_code IN (");
    List<Object> args = new ArrayList<>();
    for (String code : etablissements) {
      where.append(args.isEmpty() ? "?" : ", ?");
      args.add(code);
    }
    where.append(')');
    if (utilisateur != null && !utilisateur.isBlank()) {
      where.append(" AND utilisateur = ?");
      args.add(utilisateur);
    }
    if (depuis != null) {
      where.append(" AND horodatage >= ?");
      args.add(depuis.atOffset(ZoneOffset.UTC));
    }
    return lecture.execute(
        statut -> {
          Long total =
              jdbc.queryForObject(
                  "SELECT count(*) FROM journal_audit_outil" + where, Long.class, args.toArray());
          List<Object> argsPage = new ArrayList<>(args);
          argsPage.add(taille);
          argsPage.add((long) page * taille);
          List<EntreeJournal> contenu =
              jdbc.query(
                  "SELECT * FROM journal_audit_outil"
                      + where
                      + " ORDER BY id DESC LIMIT ? OFFSET ?",
                  (rs, i) -> entree(rs),
                  argsPage.toArray());
          return new PageJournal(contenu, total == null ? 0 : total);
        });
  }

  static String hachage(
      String precedent,
      Instant horodatage,
      String utilisateur,
      String etablissement,
      String action,
      String ressource,
      String adresseIp,
      String resultat) {
    String canonique =
        String.join(
            "\n",
            precedent,
            ISO.format(horodatage),
            vide(utilisateur),
            vide(etablissement),
            vide(action),
            vide(ressource),
            vide(adresseIp),
            vide(resultat));
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(canonique.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static EntreeJournal entree(ResultSet rs) throws SQLException {
    return new EntreeJournal(
        rs.getLong("id"),
        rs.getObject("horodatage", OffsetDateTime.class).toInstant(),
        rs.getString("utilisateur"),
        rs.getString("etablissement_code"),
        rs.getString("action"),
        rs.getString("ressource"),
        rs.getString("adresse_ip"),
        rs.getString("resultat"),
        rs.getString("hachage_precedent"),
        rs.getString("hachage"));
  }

  private static String vide(String valeur) {
    return valeur == null ? "" : valeur;
  }

  private static String tronquer(String valeur, int longueur) {
    return valeur == null || valeur.length() <= longueur ? valeur : valeur.substring(0, longueur);
  }
}
