import { useState } from 'react';
import { useCreerEtablissement, useEtablissements } from '../../api/hooks';
import { Bouton, Carte, Champ, Chargement, EnTetePage, Erreur, Message, Vide, classeSaisie, classesTableau } from '../../ui/primitives';

export function Etablissements() {
  const q = useEtablissements();
  const creer = useCreerEtablissement();
  const [code, setCode] = useState('');
  const [nom, setNom] = useState('');
  const codeValide = /^[a-z0-9-]{2,40}$/.test(code);

  return (
    <>
      <EnTetePage
        surtitre="Plateforme"
        titre={
          <>
            Les <em>établissements</em>
          </>
        }
        chapeau="Chaque établissement a son graphe, sa clé de pseudonymisation et ses alertes, cloisonnés des autres."
      />
      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.4fr) minmax(280px, 1fr)', gap: 24, alignItems: 'start' }}>
        <Carte titre="Établissements" corps={false}>
          <div style={{ paddingTop: 12 }}>
            {q.isPending ? (
              <div style={{ padding: 24 }}>
                <Chargement />
              </div>
            ) : q.isError ? (
              <Erreur erreur={q.error} />
            ) : q.data.length === 0 ? (
              <Vide titre="Aucun établissement">Créez le premier établissement.</Vide>
            ) : (
              <table className={classesTableau.tableau}>
                <caption className="visuellement-cache">Établissements</caption>
                <thead>
                  <tr>
                    <th scope="col">Code</th>
                    <th scope="col">Nom</th>
                    <th scope="col">Fuseau</th>
                    <th scope="col">Conservation</th>
                  </tr>
                </thead>
                <tbody>
                  {q.data.map((e) => (
                    <tr key={e.code}>
                      <td className="mono">{e.code}</td>
                      <td>{e.nom}</td>
                      <td>{e.fuseau}</td>
                      <td>{e.conservationMois} mois</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </Carte>
        <Carte titre="Nouvel établissement">
          <form
            style={{ display: 'grid', gap: 16 }}
            onSubmit={(e) => {
              e.preventDefault();
              creer.mutate({ code, nom, fuseau: 'Africa/Dakar', conservationMois: 24 }, { onSuccess: () => { setCode(''); setNom(''); } });
            }}
          >
            {creer.isError && <Message type="erreur">{creer.error.message}</Message>}
            {creer.isSuccess && <Message type="succes">Établissement créé. Sa clé de pseudonymisation est générée et chiffrée.</Message>}
            <Champ etiquette="Code" aide="Minuscules, chiffres et tirets ; il apparaît dans les adresses.">
              {(id, aide) => <input id={id} aria-describedby={aide} className={classeSaisie} value={code} onChange={(e) => setCode(e.target.value)} placeholder="chu-fann" />}
            </Champ>
            <Champ etiquette="Nom">
              {(id) => <input id={id} className={classeSaisie} value={nom} onChange={(e) => setNom(e.target.value)} placeholder="CHU de Fann" />}
            </Champ>
            <Bouton type="submit" variante="principal" icone="ajout" disabled={!codeValide || !nom.trim()} occupe={creer.isPending}>
              Créer
            </Bouton>
          </form>
        </Carte>
      </div>
    </>
  );
}
