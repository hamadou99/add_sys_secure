import { useState } from 'react';
import s from './Admin.module.css';
import { useModifierRegle, useRegles } from '../../api/hooks';
import type { Schemas } from '../../api/client';
import { useEtab } from '../../lib/etablissement';
import { useIdentite } from '../../auth/Auth';
import { peut } from '../../lib/roles';
import { GRAVITES, LIBELLE_GRAVITE } from '../../lib/format';
import type { Gravite } from '../../lib/format';
import { BadgeGravite, Carte, Chargement, Code, EnTetePage, Erreur, Message, Onglets, cx } from '../../ui/primitives';

const PARAMETRES: Record<string, string> = { seuil: 'Seuil (accès / jour)', joursInactivite: 'Inactivité (jours)' };

export function Detections() {
  const etab = useEtab();
  const { roles } = useIdentite();
  const q = useRegles(etab);
  const [volet, setVolet] = useState<'A' | 'B'>('A');
  const modifiable = peut(roles, 'modifierRegle');

  return (
    <>
      <EnTetePage
        surtitre="Administration"
        titre={
          <>
            Catalogue des <em>détections</em>
          </>
        }
        chapeau="Les requêtes SPARQL du catalogue sont figées et versionnées ; l’établissement règle leur activation, leur gravité et leurs seuils."
      />
      <div style={{ marginBottom: 20 }}>
        <Onglets
          libelle="Volet"
          valeur={volet}
          changer={setVolet}
          options={[
            { valeur: 'A', libelle: 'Volet A · Accès aux dossiers' },
            { valeur: 'B', libelle: 'Volet B · Identités et privilèges' },
          ]}
        />
      </div>
      <Carte corps={false}>
        {q.isPending ? (
          <div style={{ padding: 24 }}>
            <Chargement lignes={6} />
          </div>
        ) : q.isError ? (
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        ) : (
          q.data.filter((r) => r.volet === volet).map((r) => <Ligne key={r.code} regle={r} etab={etab} modifiable={modifiable} />)
        )}
      </Carte>
    </>
  );
}

function Ligne({ regle: r, etab, modifiable }: { regle: Schemas['Regle']; etab: string; modifiable: boolean }) {
  const modifier = useModifierRegle(etab);
  const parametres = Object.entries(r.parametres ?? {});
  const [valeurs, setValeurs] = useState<Record<string, string>>(
    Object.fromEntries(parametres.map(([k, v]) => [k, String(v)])),
  );
  const envoyer = (corps: Schemas['ParametreRegle']) => modifier.mutate({ code: r.code ?? '', corps });

  return (
    <div className={cx(s.regle, !r.actif && s.regleInactive)}>
      <Code code={r.code ?? ''} />
      <span>
        <span className={s.regleLibelle}>{r.libelle}</span>
        <br />
        <span className={s.regleSous}>
          Gravité par défaut : {LIBELLE_GRAVITE[r.graviteDefaut ?? 'MOYENNE']} · version <span className="mono">{r.versionRequete?.slice(0, 10)}</span>
        </span>
        {modifier.isError && <Message type="erreur">{modifier.error.message}</Message>}
      </span>
      <span style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
        {parametres.map(([k]) => (
          <label key={k} className={s.parametre}>
            {PARAMETRES[k] ?? k}
            <input
              type="number"
              min={1}
              value={valeurs[k] ?? ''}
              disabled={!modifiable}
              onChange={(e) => setValeurs((v) => ({ ...v, [k]: e.target.value }))}
              onBlur={() => {
                const n = Number(valeurs[k]);
                if (Number.isInteger(n) && n > 0 && String(r.parametres?.[k]) !== valeurs[k]) envoyer({ parametres: { [k]: n } });
              }}
            />
          </label>
        ))}
      </span>
      {modifiable ? (
        <select
          className={s.gravitesSelect}
          aria-label={`Gravité de ${r.code}`}
          value={r.gravite}
          onChange={(e) => envoyer({ gravite: e.target.value as Gravite })}
        >
          {GRAVITES.map((g) => (
            <option key={g} value={g}>
              {LIBELLE_GRAVITE[g]}
            </option>
          ))}
        </select>
      ) : (
        r.gravite && <BadgeGravite gravite={r.gravite} />
      )}
      <label className={s.parametre} style={{ cursor: modifiable ? 'pointer' : 'default' }}>
        <input
          type="checkbox"
          role="switch"
          checked={r.actif ?? false}
          disabled={!modifiable || modifier.isPending}
          onChange={(e) => envoyer({ actif: e.target.checked })}
          style={{ width: 18, height: 18, accentColor: 'var(--primaire)' }}
        />
        {r.actif ? 'Active' : 'Inactive'}
      </label>
    </div>
  );
}
