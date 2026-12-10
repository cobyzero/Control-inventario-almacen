// Se aplica antes de pintar y se permite mediante script-src 'self'.
(function () {
  try {
    var guardado = localStorage.getItem('sgai.tema');
    var oscuro = guardado === 'dark'
      || (!guardado && window.matchMedia('(prefers-color-scheme: dark)').matches);
    document.documentElement.classList.toggle('dark', oscuro);
    document.documentElement.dataset.theme = oscuro ? 'dark' : 'light';
  } catch (e) {
    // Almacenamiento no disponible: se usa el tema claro.
  }
})();
