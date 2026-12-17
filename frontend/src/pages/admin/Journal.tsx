import { useState } from 'react';
import s from './Admin.module.css';
import { useJournal, useVerificationJournal } from '../../api/hooks';
import { useEtab } from '../../lib/etablissement';
import { useIdentite } from '../../auth/Auth';
import { peut } from '../../lib/roles';
import { dateHeure, nombre } from '../../lib/format';
import { Bouton, Carte, Chargement, EnTetePage, Erreur, Vide, classesTableau, cx } from '../../ui/primitives';
import { Icone } from '../../ui/Icone';

const ACTIONS: Record<string, string> = {
  ETABLISSEMENT_CREE: 'Établissement créé',
  IMPORT_LOT: 'Dépôt de lot',
  EXECUTION_LANCEE: 'Exécution lancée',
  PARAMETRE_MODIFIE: 'Paramètre modifié',
  LISTE_ALERTES: 'Liste des alertes',
  EXPORT: 'Export CSV',
  CONSULTATION: 'Consultation',
  LECTURE_ALERTE: 'Lecture d’une alerte',
  TRANSITION_ALERTE: 'Action de revue',
  LECTURE_MES_ALERTES: 'Mes alertes',
  JUSTIFICATION: 'Justification',
  LECTURE_JOURNAL: 'Lecture du journal',
  VERIFICATION_JOURNAL: 'Vérification du journal',
  ECRITURE: 'Écriture',
  ACCES: 'Accès',
};

export function Journal() {
  const etab = useEtab();
  const { roles } = useIdentite();
  const [page, setPage] = useState(0);
  const [utilisateur, setUtilisateur] = useState('');
  const [filtre, setFiltre] = useState('');
  const q = useJournal(etab, page, filtre);
  const verification = useVerificationJournal();
  const v = verification.data;
  const total = q.data?.total ?? 0;

  return (
    <>
      <EnTetePage
        surtitre="Administration"
        titre={
          <>
            Journal d’<em>audit</em> de l’outil
          </>
        }
        chapeau="Qui a lu quelle alerte, lancé quelle exécution, exporté quoi. Chaque entrée est chaînée à la précédente par une empreinte SHA-256 : une modification se voit."
      />
      <div className={s.integrite}>
        <span className={cx(s.sceau, v?.integre === true && s.sceauOk, v?.integre === false && s.sceauKo)}>
          <Icone nom={v?.integre === false ? 'alerte' : 'bouclier'} taille={26} />
        </span>
        <div aria-live="polite">
          <strong style={{ fontFamily: 'var(--police-titre)', fontSize: 'var(--t-l)', fontWeight: 560 }}>
            {v == null
              ? 'Intégrité de la chaîne'
              : v.integre
                ? 'Chaîne intègre'
                : `Rupture détectée à l’entrée n° ${v.premiereRupture}`}
          </strong>
          <p style={{ color: 'var(--encre-2)', fontSize: 'var(--t-s)' }}>
            {v == null
              ? 'Recalcule toutes les empreintes depuis la première entrée.'
              : `${nombre(v.entreesVerifiees)} entrées vérifiées à l’instant.`}
          </p>
          {verification.isError && <p style={{ color: 'var(--danger)' }}>{verification.error.message}</p>}
        </div>
        {peut(roles, 'verifierJournal') && (
          <Bouton icone="bouclier" onClick={() => verification.mutate()} occupe={verification.isPending}>
            Vérifier
          </Bouton>
        )}
      </div>
      <Carte corps={false}>
        <form
          style={{ display: 'flex', gap: 8, padding: '16px 24px', borderBottom: '1px solid var(--ligne)', alignItems: 'flex-end' }}
          onSubmit={(e) => {
            e.preventDefault();
            setPage(0);
            setFiltre(utilisateur.trim());
          }}
        >
          <label style={{ display: 'grid', gap: 4, fontSize: 'var(--t-s)', fontWeight: 600 }}>
            Utilisateur
            <input className={s.gravitesSelect} style={{ minWidth: 220 }} value={utilisateur} onChange={(e) => setUtilisateur(e.target.value)} placeholder="dpo.demo" />
          </label>
          <Bouton type="submit" petit icone="filtre">
            Filtrer
          </Bouton>
        </form>
        {q.isPending ? (
          <div style={{ padding: 24 }}>
            <Chargement lignes={6} />
          </div>
        ) : q.isError ? (
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        ) : total === 0 ? (
          <Vide titre="Aucune entrée">Aucune entrée pour ce filtre.</Vide>
        ) : (
          <div className={classesTableau.conteneur}>
            <table className={classesTableau.tableau}>
              <caption className="visuellement-cache">Journal d’audit</caption>
              <thead>
                <tr>
                  <th scope="col">N°</th>
                  <th scope="col">Horodatage</th>
                  <th scope="col">Utilisateur</th>
                  <th scope="col">Action</th>
                  <th scope="col">Ressource</th>
                  <th scope="col">Résultat</th>
                </tr>
              </thead>
              <tbody>
                {q.data.contenu?.map((e) => (
                  <tr key={e.id}>
                    <td className="chiffres mono">{e.id}</td>
                    <td className="chiffres">{dateHeure(e.horodatage)}</td>
                    <td>{e.utilisateur}</td>
                    <td>{ACTIONS[e.action ?? ''] ?? e.action}</td>
                    <td className="mono" style={{ maxWidth: 320, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }} title={e.ressource ?? ''}>
                      {e.ressource ?? '—'}
                    </td>
                    <td>
                      <span className={cx(s.resultatJournal, e.resultat !== 'SUCCES' && s.resultatRefus)}>
                        {e.resultat === 'SUCCES' ? 'Succès' : e.resultat === 'REFUS' ? 'Refus' : 'Erreur'}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {total > 30 && (
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 24px', borderTop: '1px solid var(--ligne)', fontSize: 'var(--t-s)' }}>
            <Bouton petit disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
              Plus récentes
            </Bouton>
            <span>
              Page {page + 1} sur {Math.ceil(total / 30)}
            </span>
            <Bouton petit disabled={(page + 1) * 30 >= total} onClick={() => setPage((p) => p + 1)}>
              Plus anciennes
            </Bouton>
          </div>
        )}
      </Carte>
    </>
  );
}
