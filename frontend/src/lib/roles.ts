export type Role =
  | 'ADMIN_PLATEFORME'
  | 'ADMIN_ETABLISSEMENT'
  | 'DPO'
  | 'RSSI'
  | 'AUDITEUR'
  | 'PROFESSIONNEL';

export const ROLES: Role[] = [
  'ADMIN_PLATEFORME',
  'ADMIN_ETABLISSEMENT',
  'DPO',
  'RSSI',
  'AUDITEUR',
  'PROFESSIONNEL',
];

export const LIBELLE_ROLE: Record<Role, string> = {
  ADMIN_PLATEFORME: 'Administration de la plateforme',
  ADMIN_ETABLISSEMENT: "Administration de l'établissement",
  DPO: 'Délégué à la protection des données',
  RSSI: 'Responsable de la sécurité',
  AUDITEUR: 'Auditeur',
  PROFESSIONNEL: 'Professionnel',
};

export const ROLE_COURT: Record<Role, string> = {
  ADMIN_PLATEFORME: 'Admin plateforme',
  ADMIN_ETABLISSEMENT: 'Admin établissement',
  DPO: 'DPO',
  RSSI: 'RSSI',
  AUDITEUR: 'Auditeur',
  PROFESSIONNEL: 'Professionnel',
};

/**
 * Ce que chaque écran exige ; copie de la matrice du serveur (`MatriceAcces`, docs/07 §2).
 * L'interface masque ce qui serait refusé ; le serveur reste seul juge.
 */
export const DROITS = {
  tableauDeBord: ['ADMIN_ETABLISSEMENT', 'AUDITEUR', 'DPO', 'RSSI'],
  alertes: ['ADMIN_ETABLISSEMENT', 'AUDITEUR', 'DPO', 'RSSI'],
  mesAlertes: ['PROFESSIONNEL'],
  equipeSoin: ['AUDITEUR', 'DPO'],
  pisteAudit: ['AUDITEUR', 'DPO'],
  politiques: ['AUDITEUR', 'DPO', 'RSSI'],
  accesRefuses: ['AUDITEUR', 'DPO', 'RSSI'],
  statistiques: ['AUDITEUR', 'DPO', 'RSSI'],
  rapportConformite: ['AUDITEUR', 'DPO', 'RSSI'],
  lots: ['ADMIN_ETABLISSEMENT', 'AUDITEUR'],
  deposer: ['ADMIN_ETABLISSEMENT'],
  executions: ['ADMIN_ETABLISSEMENT', 'AUDITEUR'],
  lancerExecution: ['ADMIN_ETABLISSEMENT'],
  regles: ['ADMIN_ETABLISSEMENT', 'AUDITEUR', 'DPO', 'RSSI'],
  modifierRegle: ['ADMIN_ETABLISSEMENT'],
  journal: ['ADMIN_ETABLISSEMENT', 'AUDITEUR'],
  verifierJournal: ['ADMIN_PLATEFORME', 'ADMIN_ETABLISSEMENT', 'AUDITEUR'],
  etablissements: ['ADMIN_PLATEFORME'],
} satisfies Record<string, Role[]>;

export type Droit = keyof typeof DROITS;

export function peut(roles: readonly Role[], droit: Droit): boolean {
  return (DROITS[droit] as Role[]).some((r) => roles.includes(r));
}

export function consultationsVisibles(roles: readonly Role[]): boolean {
  return (['equipeSoin', 'pisteAudit', 'politiques', 'accesRefuses', 'statistiques'] as Droit[]).some(
    (d) => peut(roles, d),
  );
}

export function administrationVisible(roles: readonly Role[]): boolean {
  return (['lots', 'executions', 'regles', 'journal', 'etablissements'] as Droit[]).some((d) =>
    peut(roles, d),
  );
}
