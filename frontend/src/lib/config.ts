/** Configuration lue à l'exécution (`/config.json`, réécrit par le conteneur nginx). */
export interface Configuration {
  oidcAutorite: string;
  oidcClient: string;
}

const DEFAUT: Configuration = {
  oidcAutorite: 'http://localhost:8180/auth/realms/sentinelle',
  oidcClient: 'sentinelle-web',
};

export async function chargerConfiguration(): Promise<Configuration> {
  try {
    const reponse = await fetch('/config.json', { cache: 'no-store' });
    if (!reponse.ok) return DEFAUT;
    return { ...DEFAUT, ...((await reponse.json()) as Partial<Configuration>) };
  } catch {
    return DEFAUT;
  }
}
