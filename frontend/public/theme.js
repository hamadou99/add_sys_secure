// Applique le thème avant le premier rendu (évite le flash clair → sombre).
(function () {
  try {
    var choix = localStorage.getItem('sentinelle.theme');
    var sombre = choix ? choix === 'sombre' : matchMedia('(prefers-color-scheme: dark)').matches;
    document.documentElement.dataset.theme = sombre ? 'sombre' : 'clair';
  } catch (e) {
    document.documentElement.dataset.theme = 'clair';
  }
})();
