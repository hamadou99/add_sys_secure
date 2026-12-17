import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import '@fontsource-variable/fraunces/full.css';
import '@fontsource-variable/fraunces/full-italic.css';
import '@fontsource-variable/instrument-sans';
import '@fontsource-variable/jetbrains-mono';
import './styles/tokens.css';
import './styles/base.css';
import { App } from './App';
import { FournisseurAuth } from './auth/Auth';
import { ProblemeApi } from './api/client';

const client = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15_000,
      refetchOnWindowFocus: false,
      retry: (n, e) => !(e instanceof ProblemeApi && [401, 403, 404, 422].includes(e.status)) && n < 2,
    },
  },
});

const racine = document.getElementById('racine');
if (racine)
  createRoot(racine).render(
    <StrictMode>
      <QueryClientProvider client={client}>
        <BrowserRouter>
          <FournisseurAuth>
            <App />
          </FournisseurAuth>
        </BrowserRouter>
      </QueryClientProvider>
    </StrictMode>,
  );
