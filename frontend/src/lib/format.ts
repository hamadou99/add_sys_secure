import type { components } from '../api/schema';

export type Gravite = components['schemas']['Gravite'];
export type StatutAlerte = components['schemas']['StatutAlerte'];
export type Action = components['schemas']['Action'];
export type Qualification = components['schemas']['Qualification'];
export type TypeFichier = components['schemas']['TypeFichier'];

/** Affichage en heure de Dakar (UTC+0), format jj/mm/aaaa hh:mm (ENF-07). */
const FUSEAU = 'Africa/Dakar';

const formatDateHeure = new Intl.DateTimeFormat('fr-FR', {
  timeZone: FUSEAU,
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});

const formatDate = new Intl.DateTimeFormat('fr-FR', {
  timeZone: FUSEAU,
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
});

const formatJourLong = new Intl.DateTimeFormat('fr-FR', {
  timeZone: FUSEAU,
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
});

const formatJourCourt = new Intl.DateTimeFormat('fr-FR', {
  timeZone: 'UTC',
  day: 'numeric',
  month: 'short',
});

export function dateHeure(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : formatDateHeure.format(d).replace(',', '');
}

export function date(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : formatDate.format(d);
}

export function jourLong(d: Date): string {
  return formatJourLong.format(d);
}

/** `2026-12-01` → `1 déc.` */
export function jourCourt(jourIso: string): string {
  return formatJourCourt.format(new Date(`${jourIso}T00:00:00Z`));
}

const relatif = new Intl.RelativeTimeFormat('fr', { numeric: 'auto' });

export function depuis(iso?: string | null, maintenant = Date.now()): string {
  if (!iso) return '—';
  const ecart = (new Date(iso).getTime() - maintenant) / 1000;
  const abs = Math.abs(ecart);
  if (abs < 60) return 'à l’instant';
  if (abs < 3600) return relatif.format(Math.round(ecart / 60), 'minute');
  if (abs < 86400) return relatif.format(Math.round(ecart / 3600), 'hour');
  if (abs < 86400 * 30) return relatif.format(Math.round(ecart / 86400), 'day');
  return dateHeure(iso);
}

export function nombre(n?: number | null): string {
  return n == null ? '—' : new Intl.NumberFormat('fr-FR').format(n);
}

export function duree(ms?: number | null): string {
  if (ms == null) return '—';
  if (ms < 1000) return `${ms} ms`;
  const s = ms / 1000;
  if (s < 60) return `${s.toLocaleString('fr-FR', { maximumFractionDigits: 1 })} s`;
  return `${Math.floor(s / 60)} min ${Math.round(s % 60)} s`;
}

export function heures(h?: number | null): string {
  if (h == null) return '—';
  if (h < 1) return `${Math.round(h * 60)} min`;
  if (h < 48) return `${h.toLocaleString('fr-FR', { maximumFractionDigits: 1 })} h`;
  return `${(h / 24).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} j`;
}

export function pourcent(x?: number | null): string {
  return x == null ? '—' : `${Math.round(x * 100)} %`;
}

export const GRAVITES: Gravite[] = ['CRITIQUE', 'ELEVEE', 'MOYENNE', 'FAIBLE'];

export const LIBELLE_GRAVITE: Record<Gravite, string> = {
  CRITIQUE: 'Critique',
  ELEVEE: 'Élevée',
  MOYENNE: 'Moyenne',
  FAIBLE: 'Faible',
};

export const STATUTS: StatutAlerte[] = [
  'NOUVELLE',
  'EN_ANALYSE',
  'JUSTIFICATION_DEMANDEE',
  'JUSTIFICATION_RECUE',
  'CLOTUREE',
];

export const LIBELLE_STATUT: Record<StatutAlerte, string> = {
  NOUVELLE: 'Nouvelle',
  EN_ANALYSE: 'En analyse',
  JUSTIFICATION_DEMANDEE: 'Justification demandée',
  JUSTIFICATION_RECUE: 'Justification reçue',
  CLOTUREE: 'Clôturée',
};

export const LIBELLE_ACTION: Record<Action, string> = {
  PRENDRE_EN_CHARGE: 'Prendre en charge',
  DEMANDER_JUSTIFICATION: 'Demander une justification',
  RELANCER: 'Relancer',
  CLORE: 'Clore',
  ROUVRIR: 'Rouvrir',
  COMMENTER: 'Commenter',
  ASSIGNER: 'Assigner',
};

export const LIBELLE_QUALIFICATION: Record<Qualification, string> = {
  LEGITIME: 'Accès légitime',
  FAUX_POSITIF: 'Faux positif',
  INCIDENT_CONFIRME: 'Incident confirmé',
};

export const DESCRIPTION_QUALIFICATION: Record<Qualification, string> = {
  LEGITIME: 'L’accès était justifié : la détection est correcte mais sans faute.',
  FAUX_POSITIF: 'La détection s’est trompée : les données ou la règle sont à revoir.',
  INCIDENT_CONFIRME: 'Accès injustifié avéré : un commentaire est obligatoire.',
};

export const LIBELLE_EVENEMENT: Record<string, string> = {
  CREATION: 'Alerte créée par la détection',
  REDETECTION: 'Détectée à nouveau',
  ASSIGNATION: 'Assignation',
  PRISE_EN_CHARGE: 'Prise en charge',
  DEMANDE_JUSTIFICATION: 'Justification demandée',
  RELANCE: 'Relance',
  JUSTIFICATION: 'Justification reçue',
  CLOTURE: 'Clôture',
  REOUVERTURE: 'Réouverture',
  COMMENTAIRE: 'Commentaire',
};

export const LIBELLE_SUJET: Record<string, string> = {
  ACCES: 'Accès',
  COMPTE: 'Compte',
  PERSONNE: 'Personne',
  SESSION: 'Session',
};

export const LIBELLE_VOLET: Record<string, string> = {
  A: 'Volet A · Accès aux dossiers',
  B: 'Volet B · Identités et privilèges',
};

/** Ordre de dépôt recommandé (docs/04 §2) : les référentiels avant les événements. */
export const ORDRE_DEPOT: { type: TypeFichier; fichier: string; libelle: string }[] = [
  { type: 'SERVICES', fichier: 'referentiel/services.csv', libelle: 'Services' },
  { type: 'CATEGORIES', fichier: 'referentiel/categories.csv', libelle: 'Catégories de données' },
  { type: 'ROLES', fichier: 'referentiel/roles.csv', libelle: 'Rôles' },
  { type: 'ROLES_INCOMPATIBLES', fichier: 'referentiel/roles_incompatibles.csv', libelle: 'Rôles incompatibles' },
  { type: 'POLITIQUES', fichier: 'referentiel/politiques.csv', libelle: 'Politiques d’accès' },
  { type: 'SYSTEMES', fichier: 'referentiel/systemes.csv', libelle: 'Systèmes' },
  { type: 'PERSONNES', fichier: 'personnes.csv', libelle: 'Personnel' },
  { type: 'COMPTES', fichier: 'comptes.csv', libelle: 'Comptes' },
  { type: 'PATIENTS', fichier: 'patients.csv', libelle: 'Patients (pseudonymisés)' },
  { type: 'RELATIONS_SOIN', fichier: 'relations_soin.csv', libelle: 'Relations de soin' },
  { type: 'SESSIONS', fichier: 'sessions_privilegiees.csv', libelle: 'Sessions à privilèges' },
  { type: 'ACCES', fichier: 'acces.csv', libelle: 'Journal des accès' },
];

export const LIBELLE_STATUT_LOT: Record<string, string> = {
  RECU: 'Reçu',
  EN_COURS: 'En cours',
  IMPORTE: 'Importé',
  IMPORTE_AVEC_REJETS: 'Importé avec rejets',
  REFUSE: 'Refusé',
  ECHEC: 'Échec',
};

export const LIBELLE_STATUT_EXECUTION: Record<string, string> = {
  EN_COURS: 'En cours',
  TERMINEE: 'Terminée',
  ECHEC: 'Échec',
};

/** Devine le type d'un fichier d'après son nom (comme le répertoire surveillé du serveur). */
export function typeDepuisNom(nom: string): TypeFichier | undefined {
  const bas = (nom.toLowerCase().split('/').pop() ?? '').trim();
  if (bas.endsWith('.json') || bas.endsWith('.ndjson')) return 'FHIR_AUDITEVENT';
  const base = (f: string) => f.split('/').pop() ?? f;
  return ORDRE_DEPOT.find((o) => bas === base(o.fichier))?.type;
}
