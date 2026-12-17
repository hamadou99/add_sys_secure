import { useEffect, useMemo, useRef, useState } from 'react';
import s from './Courbe.module.css';
import { classesTableau } from './primitives';
import { jourCourt } from '../lib/format';

export interface PointTendance {
  jour: string;
  nouvelles: number;
  cloturees: number;
}

const HAUTEUR = 220;
const MARGE = { haut: 16, droite: 16, bas: 28, gauche: 34 };

/** Pas « ronds » pour l'axe vertical. */
function graduations(max: number): number[] {
  const brut = Math.max(1, max) / 4;
  const p = 10 ** Math.floor(Math.log10(brut));
  const pas = [1, 2, 5, 10].map((m) => m * p).find((x) => x >= brut) ?? brut;
  const haut = Math.ceil(Math.max(1, max) / pas) * pas;
  return Array.from({ length: Math.round(haut / pas) + 1 }, (_, i) => i * pas);
}

/**
 * Tendance sur la période : alertes nouvelles (trait plein) et clôturées (tirets), réticule et
 * infobulle au survol ou au clavier, vue tableau pour les lecteurs d'écran.
 */
export function Courbe({ points }: { points: PointTendance[] }) {
  const ref = useRef<HTMLDivElement>(null);
  const [largeur, setLargeur] = useState(640);
  const [survol, setSurvol] = useState<number | null>(null);
  const [tableau, setTableau] = useState(false);

  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const o = new ResizeObserver(([e]) => e && setLargeur(Math.max(280, e.contentRect.width)));
    o.observe(el);
    return () => o.disconnect();
  }, []);

  const geo = useMemo(() => {
    const max = Math.max(1, ...points.map((p) => Math.max(p.nouvelles, p.cloturees)));
    const ticks = graduations(max);
    const haut = ticks[ticks.length - 1] ?? 1;
    const l = largeur - MARGE.gauche - MARGE.droite;
    const h = HAUTEUR - MARGE.haut - MARGE.bas;
    const x = (i: number) => MARGE.gauche + (points.length <= 1 ? l / 2 : (i * l) / (points.length - 1));
    const y = (v: number) => MARGE.haut + h - (v / haut) * h;
    const chemin = (cle: 'nouvelles' | 'cloturees') =>
      points.map((p, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${y(p[cle]).toFixed(1)}`).join('');
    const aire =
      points.length > 0
        ? `${chemin('nouvelles')}L${x(points.length - 1)},${y(0)}L${x(0)},${y(0)}Z`
        : '';
    return { ticks, x, y, chemin, aire, l };
  }, [points, largeur]);

  const pas = Math.max(1, Math.ceil(points.length / 7));
  const courant = survol != null ? points[survol] : undefined;

  const choisirDepuis = (clientX: number) => {
    const el = ref.current;
    if (!el || points.length === 0) return;
    const r = el.getBoundingClientRect();
    const rel = (clientX - r.left - MARGE.gauche) / Math.max(1, geo.l);
    setSurvol(Math.min(points.length - 1, Math.max(0, Math.round(rel * (points.length - 1)))));
  };

  return (
    <div>
      <div
        ref={ref}
        className={s.conteneur}
        onMouseMove={(e) => choisirDepuis(e.clientX)}
        onMouseLeave={() => setSurvol(null)}
      >
        <svg
          className={s.svg}
          width={largeur}
          height={HAUTEUR}
          role="img"
          aria-label={`Tendance sur ${points.length} jours : ${points.reduce((a, p) => a + p.nouvelles, 0)} alertes nouvelles, ${points.reduce((a, p) => a + p.cloturees, 0)} clôturées.`}
          tabIndex={0}
          onKeyDown={(e) => {
            if (e.key === 'ArrowRight') setSurvol((v) => Math.min(points.length - 1, (v ?? -1) + 1));
            if (e.key === 'ArrowLeft') setSurvol((v) => Math.max(0, (v ?? points.length) - 1));
            if (e.key === 'Escape') setSurvol(null);
          }}
          onBlur={() => setSurvol(null)}
        >
          <defs>
            <linearGradient id="courbe-degrade" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stopColor="var(--serie-1)" stopOpacity="0.22" />
              <stop offset="1" stopColor="var(--serie-1)" stopOpacity="0" />
            </linearGradient>
          </defs>
          {geo.ticks.map((t) => (
            <g key={t}>
              <line className={s.grille} x1={MARGE.gauche} x2={largeur - MARGE.droite} y1={geo.y(t)} y2={geo.y(t)} />
              <text className={s.axe} x={MARGE.gauche - 8} y={geo.y(t) + 4} textAnchor="end">
                {t}
              </text>
            </g>
          ))}
          {points.map((p, i) =>
            i % pas === 0 || i === points.length - 1 ? (
              <text key={p.jour} className={s.axe} x={geo.x(i)} y={HAUTEUR - 8} textAnchor="middle">
                {jourCourt(p.jour)}
              </text>
            ) : null,
          )}
          <path className={s.aire} d={geo.aire} />
          <path className={s.ligne2} d={geo.chemin('cloturees')} />
          <path className={s.ligne1} d={geo.chemin('nouvelles')} />
          {courant && survol != null && (
            <g>
              <line className={s.reticule} x1={geo.x(survol)} x2={geo.x(survol)} y1={MARGE.haut} y2={HAUTEUR - MARGE.bas} />
              <circle className={s.point2} cx={geo.x(survol)} cy={geo.y(courant.cloturees)} r={4.5} />
              <circle className={s.point1} cx={geo.x(survol)} cy={geo.y(courant.nouvelles)} r={4.5} />
            </g>
          )}
        </svg>
        {courant && survol != null && (
          <div
            className={s.infobulle}
            style={{ left: Math.min(largeur - 80, Math.max(80, geo.x(survol))) }}
            aria-hidden="true"
          >
            <strong>{jourCourt(courant.jour)}</strong>
            <span className={s.ligneInfo}>
              <span className={s.cle}>
                <span className={s.trait1} /> Nouvelles
              </span>
              <b>{courant.nouvelles}</b>
            </span>
            <span className={s.ligneInfo}>
              <span className={s.cle}>
                <span className={s.trait2} /> Clôturées
              </span>
              <b>{courant.cloturees}</b>
            </span>
          </div>
        )}
      </div>
      <div className={s.legende} style={{ marginTop: 12, justifyContent: 'space-between' }}>
        <span style={{ display: 'flex', gap: 16 }}>
          <span className={s.cle}>
            <span className={s.trait1} aria-hidden="true" /> Nouvelles alertes
          </span>
          <span className={s.cle}>
            <span className={s.trait2} aria-hidden="true" /> Clôtures
          </span>
        </span>
        <button type="button" className={s.basculeTableau} onClick={() => setTableau((t) => !t)} aria-expanded={tableau}>
          {tableau ? 'Masquer le tableau' : 'Voir en tableau'}
        </button>
      </div>
      {tableau && (
        <div className={classesTableau.conteneur} style={{ marginTop: 12, maxHeight: 260 }}>
          <table className={classesTableau.tableau}>
            <caption className="visuellement-cache">Alertes nouvelles et clôturées par jour</caption>
            <thead>
              <tr>
                <th scope="col">Jour</th>
                <th scope="col">Nouvelles</th>
                <th scope="col">Clôturées</th>
              </tr>
            </thead>
            <tbody>
              {points.map((p) => (
                <tr key={p.jour}>
                  <td>{jourCourt(p.jour)}</td>
                  <td className="chiffres">{p.nouvelles}</td>
                  <td className="chiffres">{p.cloturees}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
