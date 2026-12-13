// Shared by the website entry and the offline help pages.
const HelpPreferences = (() => {
  const languages = { ja: "日本語", en: "English" };
  const themes = {
    system: { ja: "システム", en: "System" },
    light: { ja: "ライト", en: "Light" },
    dark: { ja: "ダーク", en: "Dark" },
  };
  const values = { la: Object.keys(languages), theme: Object.keys(themes) };
  const prefix = "pictsumu.help.";
  const defaults = {
    la: /^ja(?:-|$)/i.test(navigator.languages?.[0] ?? "") ? "ja" : "en",
    theme: "system",
  };
  function valid(key, value) {
    return values[key].includes(value);
  }
  function read(key) {
    try { return localStorage.getItem(prefix + key); } catch { return null; }
  }
  function write(key, value) {
    if (!valid(key, value)) return;
    try { localStorage.setItem(prefix + key, value); } catch { /* file:// or disabled storage */ }
  }
  function resolve(key, params = new URLSearchParams(location.search)) {
    const query = params.get(key);
    if (valid(key, query)) {
      write(key, query);
      return query;
    }
    const stored = read(key);
    return valid(key, stored) ? stored : defaults[key];
  }
  function withPreferences(href, la, theme) {
    const url = new URL(href, location.href);
    url.searchParams.set("la", la);
    url.searchParams.set("theme", theme);
    return url;
  }

  const lang = resolve("la");
  const theme = resolve("theme");
  document.documentElement.lang = lang;
  document.documentElement.dataset.theme = theme;

  // Local scripts also work when the app opens help directly from file://.
  function addSelector(container, key, label, current) {
    const field = document.createElement("div");
    field.className = "preference";
    const caption = document.createElement("span");
    caption.id = key + "-label";
    caption.textContent = label;
    const menu = document.createElement("details");
    menu.id = key + "-select";
    const summary = document.createElement("summary");
    const selected = document.createElement("span");
    selected.id = key + "-current";
    summary.append(selected);
    summary.setAttribute("aria-labelledby", caption.id + " " + selected.id);
    const options = document.createElement("div");
    options.className = "preference-options";
    options.setAttribute("role", "group");
    options.setAttribute("aria-labelledby", caption.id);

    for (const value of values[key]) {
      const button = document.createElement("button");
      button.type = "button";
      button.value = value;
      button.lang = key === "la" ? value : lang;
      button.textContent = key === "la" ? languages[value] : themes[value][lang] ?? themes[value].en;
      button.setAttribute("aria-pressed", String(value === current));
      if (value === current) selected.textContent = button.textContent;
      button.addEventListener("click", () => {
        menu.open = false;
        summary.focus();
        if (value !== current) {
          location.href = withPreferences(location.href, key === "la" ? value : lang, key === "theme" ? value : theme).href;
        }
      });
      options.append(button);
    }
    menu.append(summary, options);
    field.append(caption, menu);
    container.append(field);
    document.addEventListener("click", event => {
      if (menu.open && !menu.contains(event.target)) menu.open = false;
    });
    menu.addEventListener("keydown", event => {
      if (event.key === "Escape" && menu.open) {
        event.preventDefault();
        menu.open = false;
        summary.focus();
      }
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    const controls = document.querySelector(".header-controls");
    addSelector(controls, "la", lang === "ja" ? "言語" : "Language", lang);
    addSelector(controls, "theme", lang === "ja" ? "テーマ" : "Theme", theme);
    controls.hidden = false;
  });
  return { resolve, withPreferences };
})();
