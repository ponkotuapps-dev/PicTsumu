(() => {
  const root = document.documentElement;
  const lang = HelpPreferences.resolve("la");
  const theme = HelpPreferences.resolve("theme");

  root.lang = lang;
  root.dataset.theme = theme;
  document.querySelector(".guide")?.setAttribute("aria-label", lang === "ja" ? "ヘルプのナビゲーション" : "Help navigation");
  document.querySelector(".languages").setAttribute("role", "group");
  document.querySelector(".languages").setAttribute("aria-label", lang === "ja" ? "表示言語" : "Display language");
  document.title = lang === "ja" ? root.dataset.titleJa : document.title;
  document.querySelectorAll("[data-lang]").forEach(button => {
    button.setAttribute("aria-pressed", String(button.dataset.lang === lang));
    button.addEventListener("click", () => {
      location.href = HelpPreferences.withPreferences(location.href, button.dataset.lang, theme).href;
    });
  });

  const themeSelect = document.querySelector("#theme-select");
  const themeSummary = themeSelect.querySelector("summary");
  const themeCurrent = document.querySelector("#theme-current");
  themeSelect.querySelectorAll("button[data-theme-option]").forEach(button => {
    const value = button.dataset.themeOption;
    button.setAttribute("aria-pressed", String(value === theme));
    if (value === theme) {
      themeCurrent.textContent = button.querySelector(`[lang="${lang}"]`).textContent;
    }
    button.addEventListener("click", () => {
      themeSelect.open = false;
      themeSummary.focus();
      if (value !== theme) {
        location.href = HelpPreferences.withPreferences(location.href, lang, value).href;
      }
    });
  });
  document.addEventListener("click", event => {
    if (themeSelect.open && !themeSelect.contains(event.target)) themeSelect.open = false;
  });
  themeSelect.addEventListener("keydown", event => {
    if (event.key === "Escape" && themeSelect.open) {
      event.preventDefault();
      themeSelect.open = false;
      themeSummary.focus();
    }
  });
  document.querySelector(".header-controls").hidden = false;

  document.querySelectorAll("a[data-help-link]").forEach(link => {
    link.href = HelpPreferences.withPreferences(link.href, lang, theme).href;
  });
})();
