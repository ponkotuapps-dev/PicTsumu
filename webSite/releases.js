(() => {
  const downloads = 'https://dl.ponkotuapps.dev/';
  const root = document.documentElement;
  const ja = root.lang === 'ja';
  const list = document.querySelector('#release-list');
  const stable = document.querySelector('#stable');
  const platforms = {
    apk: 'Android · ARM64',
    deb: 'Ubuntu · AMD64',
    msi: 'Windows · AMD64',
  };

  if (list) {
    const home = document.querySelector('.logo');
    home.href = HelpPreferences.withPreferences(home.href, root.lang, root.dataset.theme).href;
    if (ja) document.title = 'リリース | PicTsumu';
  }

  function releaseCard({ version, files }) {
    const article = document.createElement('article');
    const title = document.createElement('h3');
    title.textContent = 'PicTsumu ' + version;
    article.append(title);
    const entries = Object.entries(files);
    if (!entries.length) {
      const message = document.createElement('p');
      message.textContent = ja ? '配布ファイルはありません。' : 'No downloads available.';
      article.append(message);
      return article;
    }

    const buttons = document.createElement('div');
    buttons.className = 'actions packages';
    const checksums = document.createElement('ul');
    for (const [path, sha256] of entries) {
      const name = path.split('/').pop();
      const link = document.createElement('a');
      const extension = name.split('.').pop();
      link.className = 'primary';
      link.href = downloads + path;
      link.download = name;
      const distro = name.endsWith('-debian-amd64-nox.deb') ? 'Debian 13' : 'Ubuntu';
      const platform = name.endsWith('-nox.deb') ? distro + ' · AMD64 · CLI (nox)' : platforms[extension];
      link.textContent = platform + ' (.' + extension + ')';
      link.setAttribute('aria-label', (ja ? 'ダウンロード ' : 'Download ') + link.textContent + ' ' + version);
      buttons.append(link);
      if (list) {
        const item = document.createElement('li');
        const code = document.createElement('code');
        code.textContent = 'digest:' + sha256 + ' ' + name;
        item.append(code);
        checksums.append(item);
      }
    }
    article.append(buttons);
    if (list) {
      const label = document.createElement('h4');
      label.textContent = 'SHA-256';
      article.append(label, checksums);
    }
    return article;
  }

  async function loadReleases() {
    const index = list ? 'toc.json' : 'top.json';
    const response = await fetch(downloads + 'pictsumu/' + index, { credentials: 'omit' });
    // The first package upload creates the index.
    if (response.status === 404) return;
    if (!response.ok) throw new Error(index + ' HTTP ' + response.status);
    // Both indexes use descending createdAt order, including backports.
    const releases = await response.json();
    const [latest, ...previous] = releases.filter(entry => entry.production);
    if (latest) stable.replaceChildren(releaseCard(latest));
    if (!list) return;

    const preview = releases.find(entry => !entry.production);
    if (preview) {
      const target = document.querySelector('#preview');
      target.append(releaseCard(preview));
      target.parentElement.hidden = false;
    }
    if (previous.length) {
      const target = document.querySelector('#previous');
      target.append(...previous.map(releaseCard));
      target.parentElement.hidden = false;
    }
  }

  loadReleases().catch(error => {
    console.error(error);
    stable.textContent = ja ? 'リリース情報を取得できませんでした。' : 'Could not load release information.';
  });
})();
