import { forwardRef, useEffect, useId, useRef } from 'react';
import type { ButtonHTMLAttributes, ReactNode } from 'react';
import s from './ui.module.css';
import { Icone } from './Icone';
import type { NomIcone } from './Icone';
import { LIBELLE_GRAVITE, LIBELLE_STATUT } from '../lib/format';
import type { Gravite, StatutAlerte } from '../lib/format';
import { ProblemeApi } from '../api/client';

export function cx(...classes: (string | false | null | undefined)[]) {
  return classes.filter(Boolean).join(' ');
}

type Variante = 'principal' | 'secondaire' | 'discret' | 'accent' | 'danger';

export const Bouton = forwardRef<
  HTMLButtonElement,
  ButtonHTMLAttributes<HTMLButtonElement> & {
    variante?: Variante;
    petit?: boolean;
    icone?: NomIcone;
    occupe?: boolean;
  }
>(function Bouton(
  { variante = 'secondaire', petit, icone, occupe, children, className, disabled, ...props },
  ref,
) {
  return (
    <button
      ref={ref}
      type="button"
      className={cx(s.bouton, s[variante], petit && s.petit, className)}
      disabled={disabled || occupe}
      aria-busy={occupe || undefined}
      {...props}
    >
      {icone && <Icone nom={occupe ? 'rafraichir' : icone} taille={petit ? 15 : 17} />}
      {children}
    </button>
  );
});

/** Glyphes de gravité : la forme double la couleur (WCAG 1.4.1). */
const GLYPHE: Record<Gravite, string> = { CRITIQUE: '◆', ELEVEE: '▲', MOYENNE: '●', FAIBLE: '○' };

export function BadgeGravite({ gravite }: { gravite: Gravite }) {
  return (
    <span className={cx(s.badge, s[`g-${gravite}`])}>
      <span className={s.glyphe} aria-hidden="true">
        {GLYPHE[gravite]}
      </span>
      {LIBELLE_GRAVITE[gravite]}
    </span>
  );
}

export function BadgeStatut({ statut }: { statut: StatutAlerte }) {
  return (
    <span className={cx(s.statut, s[`s-${statut}`])} data-statut={statut}>
      <span className={s.pointStatut} aria-hidden="true" />
      <span className={s.libelleStatut}>{LIBELLE_STATUT[statut]}</span>
    </span>
  );
}

export function Code({ code }: { code: string }) {
  return <span className={cx(s.code, code.startsWith('B') && s.codeB)}>{code}</span>;
}

export function Carte({
  titre,
  action,
  children,
  className,
  corps = true,
}: {
  titre?: ReactNode;
  action?: ReactNode;
  children: ReactNode;
  className?: string;
  corps?: boolean;
}) {
  return (
    <section className={cx(s.carte, className)}>
      {(titre || action) && (
        <header className={s.carteEntete}>
          {titre && <h2 className={s.carteTitre}>{titre}</h2>}
          {action}
        </header>
      )}
      {corps ? <div className={s.carteCorps}>{children}</div> : children}
    </section>
  );
}

export function EnTetePage({
  surtitre,
  titre,
  chapeau,
  actions,
}: {
  surtitre?: ReactNode;
  titre: ReactNode;
  chapeau?: ReactNode;
  actions?: ReactNode;
}) {
  return (
    <header className={s.entete}>
      <div>
        {surtitre && <p className={s.surtitre}>{surtitre}</p>}
        <h1 className={s.titrePage}>{titre}</h1>
        {chapeau && <p className={s.chapeau}>{chapeau}</p>}
      </div>
      {actions && <div className={s.actionsEntete}>{actions}</div>}
    </header>
  );
}

export function Squelette({ hauteur = 16, largeur = '100%' }: { hauteur?: number; largeur?: number | string }) {
  return <span className={s.squelette} style={{ display: 'block', height: hauteur, width: largeur }} />;
}

export function Chargement({ lignes = 4, libelle = 'Chargement…' }: { lignes?: number; libelle?: string }) {
  return (
    <div role="status" aria-live="polite" style={{ display: 'grid', gap: 12, padding: '8px 0' }}>
      <span className="visuellement-cache">{libelle}</span>
      {Array.from({ length: lignes }, (_, i) => (
        <Squelette key={i} hauteur={i === 0 ? 22 : 14} largeur={i === 0 ? '40%' : `${92 - i * 9}%`} />
      ))}
    </div>
  );
}

/** Illustration des états vides : un horizon calme sous la lampe du veilleur. */
function IllustrationVide() {
  return (
    <svg width="148" height="96" viewBox="0 0 148 96" aria-hidden="true">
      <defs>
        <radialGradient id="vide-halo" cx="0.5" cy="0.5" r="0.5">
          <stop offset="0" stopColor="var(--accent)" stopOpacity="0.35" />
          <stop offset="1" stopColor="var(--accent)" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle cx="74" cy="40" r="38" fill="url(#vide-halo)" />
      <path d="M20 72h108" stroke="var(--ligne-forte)" strokeWidth="2" strokeLinecap="round" />
      <path d="M36 82h76" stroke="var(--ligne)" strokeWidth="2" strokeLinecap="round" />
      <path
        d="M46 46c7.8-10.4 17-15.6 28-15.6S94.2 35.6 102 46c-7.8 10.4-17 15.6-28 15.6S53.8 56.4 46 46Z"
        fill="var(--surface)"
        stroke="var(--encre-2)"
        strokeWidth="2"
      />
      <circle cx="74" cy="46" r="8" fill="var(--accent)" />
      <circle cx="76.5" cy="43.5" r="2" fill="var(--surface)" />
    </svg>
  );
}

export function Vide({ titre, children, action }: { titre: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className={s.etat}>
      <IllustrationVide />
      <p className={s.etatTitre}>{titre}</p>
      {children && <div className={s.etatTexte}>{children}</div>}
      {action}
    </div>
  );
}

export function Erreur({ erreur, reessayer }: { erreur: unknown; reessayer?: () => void }) {
  const p = erreur instanceof ProblemeApi ? erreur : null;
  const titre = p?.titre ?? 'Une erreur est survenue';
  const texte =
    p?.status === 403
      ? 'Votre rôle ne donne pas accès à cette information. Le refus a été inscrit au journal d’audit.'
      : p?.status === 404
        ? 'Cette ressource n’existe pas ou ne vous est pas visible.'
        : (p?.detail ?? (erreur instanceof Error ? erreur.message : 'Réessayez dans un instant.'));
  return (
    <div className={cx(s.etat, s.etatErreur)} role="alert">
      <span
        style={{
          display: 'grid',
          placeItems: 'center',
          width: 56,
          height: 56,
          borderRadius: 18,
          background: 'var(--danger-fond)',
          color: 'var(--danger)',
        }}
      >
        <Icone nom={p?.status === 403 ? 'cadenas' : 'alerte'} taille={26} />
      </span>
      <p className={s.etatTitre}>{titre}</p>
      <p className={s.etatTexte}>{texte}</p>
      {reessayer && (
        <Bouton icone="rafraichir" onClick={reessayer}>
          Réessayer
        </Bouton>
      )}
    </div>
  );
}

export function Message({
  type = 'info',
  children,
}: {
  type?: 'info' | 'erreur' | 'succes';
  children: ReactNode;
}) {
  const classe = { info: s.messageInfo, erreur: s.messageErreur, succes: s.messageSucces }[type];
  return (
    <div className={cx(s.message, classe)} role={type === 'erreur' ? 'alert' : 'status'}>
      <Icone nom={type === 'succes' ? 'check' : type === 'erreur' ? 'alerte' : 'info'} />
      <div>{children}</div>
    </div>
  );
}

export function Champ({
  etiquette,
  aide,
  children,
}: {
  etiquette: string;
  aide?: ReactNode;
  children: (id: string, aideId?: string) => ReactNode;
}) {
  const id = useId();
  const aideId = aide ? `${id}-aide` : undefined;
  return (
    <div className={s.champ}>
      <label className={s.etiquette} htmlFor={id}>
        {etiquette}
      </label>
      {children(id, aideId)}
      {aide && (
        <span id={aideId} className={s.aide}>
          {aide}
        </span>
      )}
    </div>
  );
}

export const classeSaisie = s.saisie;

export function Dialogue({
  ouvert,
  fermer,
  titre,
  description,
  children,
  pied,
}: {
  ouvert: boolean;
  fermer: () => void;
  titre: string;
  description?: ReactNode;
  children?: ReactNode;
  pied: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const titreId = useId();
  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (ouvert && !d.open) {
      if (typeof d.showModal === 'function') d.showModal();
      else d.setAttribute('open', '');
    }
    if (!ouvert && d.open) {
      if (typeof d.close === 'function') d.close();
      else d.removeAttribute('open');
    }
  }, [ouvert]);
  return (
    <dialog
      ref={ref}
      className={s.dialogue}
      aria-labelledby={titreId}
      onCancel={(e) => {
        e.preventDefault();
        fermer();
      }}
    >
      {ouvert && (
        <>
          <div className={s.dialogueEntete}>
            <h2 id={titreId} className={s.dialogueTitre}>
              {titre}
            </h2>
            {description && <p style={{ color: 'var(--encre-2)', marginTop: 6 }}>{description}</p>}
          </div>
          <div className={s.dialogueCorps}>{children}</div>
          <div className={s.dialoguePied}>{pied}</div>
        </>
      )}
    </dialog>
  );
}

export function Onglets<T extends string>({
  valeur,
  options,
  changer,
  libelle,
}: {
  valeur: T;
  options: { valeur: T; libelle: ReactNode }[];
  changer: (v: T) => void;
  libelle: string;
}) {
  return (
    <div className={s.onglets} role="tablist" aria-label={libelle}>
      {options.map((o) => (
        <button
          key={o.valeur}
          type="button"
          role="tab"
          className={s.onglet}
          aria-selected={o.valeur === valeur}
          tabIndex={o.valeur === valeur ? 0 : -1}
          onClick={() => changer(o.valeur)}
          onKeyDown={(e) => {
            const i = options.findIndex((x) => x.valeur === valeur);
            const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
            if (d) {
              const suivant = options[(i + d + options.length) % options.length];
              if (suivant) changer(suivant.valeur);
            }
          }}
        >
          {o.libelle}
        </button>
      ))}
    </div>
  );
}

export const classesTableau = { conteneur: s.tableauConteneur, tableau: s.tableau };
