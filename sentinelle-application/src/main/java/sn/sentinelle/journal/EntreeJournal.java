package sn.sentinelle.journal;

import java.time.Instant;

/** Entrée du journal d'audit de l'outil (table {@code journal_audit_outil}). */
public record EntreeJournal(
    long id,
    Instant horodatage,
    String utilisateur,
    String etablissement,
    String action,
    String ressource,
    String adresseIp,
    String resultat,
    String hachagePrecedent,
    String hachage) {}
