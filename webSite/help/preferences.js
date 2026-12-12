// Shared by the website entry and the offline help pages.
const HelpPreferences = (() => {
  const values = { la: ["ja", "en"], theme: ["system", "light", "dark"] };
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
  return { resolve, withPreferences };
})();
