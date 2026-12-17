import { describe, expect, it } from 'vitest';
import { dateHeure, heures, typeDepuisNom, ORDRE_DEPOT } from './format';

describe('format', () => {
  it('affiche les dates au format jj/mm/aaaa hh:mm, heure de Dakar (ENF-07)', () => {
    expect(dateHeure('2026-11-19T02:47:00Z')).toBe('19/11/2026 02:47');
    expect(dateHeure(null)).toBe('—');
  });

  it('exprime un délai en minutes, heures ou jours', () => {
    expect(heures(0.5)).toBe('30 min');
    expect(heures(26.5)).toBe('26,5 h');
    expect(heures(72)).toBe('3 j');
  });

  it('reconnaît le type d’un fichier pivot d’après son nom', () => {
    expect(typeDepuisNom('services.csv')).toBe('SERVICES');
    expect(typeDepuisNom('sessions_privilegiees.csv')).toBe('SESSIONS');
    expect(typeDepuisNom('auditevent-A-0006.json')).toBe('FHIR_AUDITEVENT');
    expect(typeDepuisNom('inconnu.csv')).toBeUndefined();
  });

  it('propose les douze fichiers, référentiels d’abord, accès après les sessions', () => {
    expect(ORDRE_DEPOT).toHaveLength(12);
    expect(ORDRE_DEPOT[0]?.type).toBe('SERVICES');
    expect(ORDRE_DEPOT.at(-1)?.type).toBe('ACCES');
  });
});
