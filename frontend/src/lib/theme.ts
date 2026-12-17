import { useEffect, useState } from 'react';

export type Theme = 'clair' | 'sombre';

export function useTheme(): [Theme, (t: Theme) => void] {
  const [theme, setTheme] = useState<Theme>(
    () => (document.documentElement.dataset.theme as Theme | undefined) ?? 'clair',
  );
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
  }, [theme]);
  return [
    theme,
    (t) => {
      localStorage.setItem('sentinelle.theme', t);
      setTheme(t);
    },
  ];
}
