import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, deposerLot, lire } from './client';
import type { Schemas } from './client';
import type { Gravite, StatutAlerte } from '../lib/format';

export interface FiltresAlertes {
  code?: string[];
  volet?: 'A' | 'B';
  gravite?: Gravite[];
  statut?: StatutAlerte[];
  depuis?: string;
  jusqua?: string;
  personne?: string;
  service?: string;
  regrouperParSujet?: boolean;
  tri?: 'gravite' | 'horodatage' | 'statut';
  page?: number;
  taille?: number;
}

export const cles = {
  etablissements: ['etablissements'] as const,
  tableau: (etab: string, jours: number) => ['tableau-de-bord', etab, jours] as const,
  alertes: (etab: string, f: FiltresAlertes) => ['alertes', etab, f] as const,
  alerte: (id: string) => ['alerte', id] as const,
  mesAlertes: ['mes-alertes'] as const,
  lots: (etab: string, page: number) => ['lots', etab, page] as const,
  lot: (etab: string, id: string) => ['lot', etab, id] as const,
  executions: (etab: string) => ['executions', etab] as const,
  regles: (etab: string) => ['regles', etab] as const,
  journal: (etab: string, page: number, utilisateur?: string) =>
    ['journal', etab, page, utilisateur ?? ''] as const,
  verification: ['journal-verification'] as const,
  consultation: (etab: string, nom: string, param?: string) =>
    ['consultation', etab, nom, param ?? ''] as const,
};

export function useEtablissements(actif = true) {
  return useQuery({
    queryKey: cles.etablissements,
    queryFn: () => lire(api.GET('/etablissements')),
    enabled: actif,
    staleTime: 5 * 60_000,
  });
}

export function useTableauDeBord(etab: string, jours = 30) {
  return useQuery({
    queryKey: cles.tableau(etab, jours),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/tableau-de-bord', {
          params: { path: { etab }, query: { jours } },
        }),
      ),
  });
}

export function useAlertes(etab: string, filtres: FiltresAlertes) {
  return useQuery({
    queryKey: cles.alertes(etab, filtres),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/alertes', {
          params: { path: { etab }, query: filtres },
        }),
      ),
    placeholderData: keepPreviousData,
  });
}

export function useAlerte(id: string) {
  return useQuery({
    queryKey: cles.alerte(id),
    queryFn: () => lire(api.GET('/alertes/{alerteId}', { params: { path: { alerteId: id } } })),
  });
}

export function useTransition(id: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (t: Schemas['Transition']) =>
      lire(
        api.POST('/alertes/{alerteId}/transitions', {
          params: { path: { alerteId: id } },
          body: t,
        }),
      ),
    onSuccess: (detail) => {
      client.setQueryData(cles.alerte(id), detail);
      void client.invalidateQueries({ queryKey: ['alertes'] });
      void client.invalidateQueries({ queryKey: ['tableau-de-bord'] });
    },
    onError: () => void client.invalidateQueries({ queryKey: cles.alerte(id) }),
  });
}

export function useMesAlertes() {
  return useQuery({ queryKey: cles.mesAlertes, queryFn: () => lire(api.GET('/moi/alertes')) });
}

export function useJustifier() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, texte }: { id: string; texte: string }) =>
      lire(
        api.POST('/moi/alertes/{alerteId}/justification', {
          params: { path: { alerteId: id } },
          body: { texte },
        }),
      ),
    onSuccess: () => void client.invalidateQueries({ queryKey: cles.mesAlertes }),
  });
}

export function useLots(etab: string, page: number) {
  return useQuery({
    queryKey: cles.lots(etab, page),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/lots', {
          params: { path: { etab }, query: { page, taille: 25 } },
        }),
      ),
    placeholderData: keepPreviousData,
    refetchInterval: (q) =>
      q.state.data?.contenu?.some((l) => l.statut === 'RECU' || l.statut === 'EN_COURS')
        ? 1500
        : false,
  });
}

export function useLot(etab: string, id: string | null) {
  return useQuery({
    queryKey: cles.lot(etab, id ?? ''),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/lots/{lotId}', {
          params: { path: { etab, lotId: id ?? '' } },
        }),
      ),
    enabled: !!id,
  });
}

export function useDeposer(etab: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ type, fichier }: { type: string; fichier: File }) =>
      deposerLot(etab, type, fichier),
    onSettled: () => void client.invalidateQueries({ queryKey: ['lots', etab] }),
  });
}

export function useExecutions(etab: string) {
  return useQuery({
    queryKey: cles.executions(etab),
    queryFn: () =>
      lire(api.GET('/etablissements/{etab}/executions', { params: { path: { etab } } })),
    refetchInterval: (q) => (q.state.data?.some((e) => e.statut === 'EN_COURS') ? 1500 : false),
  });
}

export function useLancerExecution(etab: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () =>
      lire(api.POST('/etablissements/{etab}/executions', { params: { path: { etab } } })),
    onSettled: () => {
      void client.invalidateQueries({ queryKey: cles.executions(etab) });
      void client.invalidateQueries({ queryKey: ['tableau-de-bord'] });
    },
  });
}

export function useRegles(etab: string) {
  return useQuery({
    queryKey: cles.regles(etab),
    queryFn: () => lire(api.GET('/etablissements/{etab}/regles', { params: { path: { etab } } })),
  });
}

export function useModifierRegle(etab: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ code, corps }: { code: string; corps: Schemas['ParametreRegle'] }) =>
      lire(
        api.PUT('/etablissements/{etab}/regles/{code}', {
          params: { path: { etab, code } },
          body: corps,
        }),
      ),
    onSuccess: () => void client.invalidateQueries({ queryKey: cles.regles(etab) }),
  });
}

export function useJournal(etab: string, page: number, utilisateur?: string) {
  return useQuery({
    queryKey: cles.journal(etab, page, utilisateur),
    queryFn: () =>
      lire(
        api.GET('/journal-audit', {
          params: {
            query: { etab, page, taille: 30, ...(utilisateur ? { utilisateur } : {}) },
          },
        }),
      ),
    placeholderData: keepPreviousData,
  });
}

export function useVerificationJournal() {
  return useMutation({ mutationFn: () => lire(api.GET('/journal-audit/verification')) });
}

type Consultation = 'politiques' | 'acces-refuses' | 'statistiques';

export function useConsultation(etab: string, nom: Consultation, actif = true) {
  return useQuery({
    queryKey: cles.consultation(etab, nom),
    queryFn: () => {
      const options = { params: { path: { etab } } };
      switch (nom) {
        case 'politiques':
          return lire(api.GET('/etablissements/{etab}/consultations/politiques', options));
        case 'acces-refuses':
          return lire(api.GET('/etablissements/{etab}/consultations/acces-refuses', options));
        case 'statistiques':
          return lire(api.GET('/etablissements/{etab}/consultations/statistiques', options));
      }
    },
    enabled: actif,
    staleTime: 60_000,
  });
}

export function useEquipeSoin(etab: string, patient: string) {
  return useQuery({
    queryKey: cles.consultation(etab, 'equipe-soin', patient),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/consultations/equipe-soin', {
          params: { path: { etab }, query: { patient } },
        }),
      ),
    enabled: !!patient,
  });
}

export function usePisteAudit(etab: string, dossier: string) {
  return useQuery({
    queryKey: cles.consultation(etab, 'piste-audit', dossier),
    queryFn: () =>
      lire(
        api.GET('/etablissements/{etab}/consultations/piste-audit', {
          params: { path: { etab }, query: { dossier } },
        }),
      ),
    enabled: !!dossier,
  });
}

export function useCreerEtablissement() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (corps: Schemas['EtablissementCreation']) =>
      lire(api.POST('/etablissements', { body: corps })),
    onSuccess: () => void client.invalidateQueries({ queryKey: cles.etablissements }),
  });
}
