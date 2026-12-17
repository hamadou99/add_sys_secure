import type { Schemas } from '../api/client';

export const ALERTE: Schemas['AlerteDetail'] = {
  id: '6f1c1f9e-6c2b-4c66-9a4e-1f5d7b0e0a01',
  code: 'A01',
  libelle: 'Accès hors relation de soin',
  gravite: 'ELEVEE',
  statut: 'EN_ANALYSE',
  sujetType: 'ACCES',
  sujetIdSource: 'A-0005',
  personneNom: 'Fatou Sène',
  personneService: 'Urgences',
  horodatageEvenement: '2026-11-19T02:47:00Z',
  details: 'Fatou Sène a consulté le dossier HX-0003 sans relation de soin active à cette date.',
  assigneeA: 'dpo.demo',
  autresCodesMemeSujet: ['A03'],
  qualification: null,
  preuve: {
    code: 'A01',
    fichier: 'detections/A01-acces-hors-relation-soin.rq',
    versionRequete: '9f2c4e1d0a7b6c5d4e3f2a1b0c9d8e7f',
    parametres: {},
    variables: {
      sujet: { type: 'iri', valeur: 'https://sentinelle.example/id/demo/acces/A-0005' },
      personne: { type: 'iri', valeur: 'https://sentinelle.example/id/demo/personne/P-INF-01', libelle: 'Fatou Sène' },
      dossier: { type: 'iri', valeur: 'https://sentinelle.example/id/demo/dossier/DOS-0003' },
    },
  },
  premiereDetectionLe: '2026-12-01T00:00:00Z',
  derniereDetectionLe: '2026-12-01T00:00:00Z',
  actionsPossibles: ['DEMANDER_JUSTIFICATION', 'CLORE', 'COMMENTER', 'ASSIGNER'],
  evenements: [
    { type: 'CREATION', acteur: 'sentinelle', horodatage: '2026-12-01T00:00:00Z', contenu: null, statutAvant: null, statutApres: 'NOUVELLE' },
    { type: 'PRISE_EN_CHARGE', acteur: 'dpo.demo', horodatage: '2026-12-01T09:00:00Z', contenu: null, statutAvant: 'NOUVELLE', statutApres: 'EN_ANALYSE' },
  ],
  version: 3,
};

export const PAGE_ALERTES: Schemas['PageAlertes'] = {
  total: 2,
  page: 0,
  contenu: [
    { ...ALERTE, actionsPossibles: undefined } as Schemas['AlerteResume'],
    {
      id: '6f1c1f9e-6c2b-4c66-9a4e-1f5d7b0e0a02',
      code: 'B02',
      libelle: 'Compte à privilèges sans propriétaire',
      gravite: 'CRITIQUE',
      statut: 'NOUVELLE',
      sujetType: 'COMPTE',
      sujetIdSource: 'C-012',
      personneNom: null,
      personneService: null,
      horodatageEvenement: null,
      details: 'Le compte root-dpi a des privilèges et aucun propriétaire.',
      assigneeA: null,
      autresCodesMemeSujet: [],
    },
  ],
};

export const TABLEAU: Schemas['TableauDeBord'] = {
  ouvertesParGravite: { CRITIQUE: 2, ELEVEE: 9, MOYENNE: 7, FAIBLE: 2 },
  ouvertesParVolet: { A: 12, B: 8 },
  tendance: Array.from({ length: 30 }, (_, i) => ({
    jour: new Date(Date.UTC(2026, 10, 2 + i)).toISOString().slice(0, 10),
    nouvelles: i === 29 ? 20 : i % 7,
    cloturees: i % 5 === 0 ? 2 : 0,
  })),
  delaiMedianTraitementHeures: 26.5,
  tauxFauxPositifsParCode: { A06: 0.5, B07: 1 },
  derniereExecution: {
    id: '0f1c1f9e-6c2b-4c66-9a4e-1f5d7b0e0a09',
    statut: 'TERMINEE',
    declencheePar: 'admin.demo',
    debut: '2026-12-01T00:00:00Z',
    fin: '2026-12-01T00:00:04Z',
    rapport: { triplets: 2412, dureesMs: { chargement: 300, 'detection/A01': 40 }, alertesParCode: {} },
  },
};

export const REGLES: Schemas['Regle'][] = [
  { code: 'A01', volet: 'A', libelle: 'Accès hors relation de soin', graviteDefaut: 'ELEVEE', gravite: 'ELEVEE', actif: true, parametres: {}, versionRequete: 'abc' },
  { code: 'B02', volet: 'B', libelle: 'Compte à privilèges sans propriétaire', graviteDefaut: 'CRITIQUE', gravite: 'CRITIQUE', actif: true, parametres: {}, versionRequete: 'def' },
];
