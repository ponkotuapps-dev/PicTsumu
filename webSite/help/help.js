(() => {
  const root = document.documentElement;
  const lang = root.lang;
  const theme = root.dataset.theme;
  document.querySelector(".guide")?.setAttribute("aria-label", lang === "ja" ? "ヘルプのナビゲーション" : "Help navigation");
  if (lang === "ja") document.title = root.dataset.titleJa;

  document.querySelectorAll("a[data-help-link]").forEach(link => {
    link.href = HelpPreferences.withPreferences(link.href, lang, theme).href;
  });
})();
