const language = document.documentElement.lang;
const theme = document.documentElement.dataset.theme;

const darkScheme = matchMedia('(prefers-color-scheme: dark)');
function updateScreenshots() {
  const dark = theme === 'system' ? darkScheme.matches : theme === 'dark';
  for (const img of document.querySelectorAll('.gallery img')) {
    if (language === 'ja') img.alt = img.dataset.altJa;
    const file = img.src.split('/').pop().replace(/-(ja|en)-(light|dark)\.webp$/, '-' + language + '-' + (dark ? 'dark' : 'light') + '.webp');
    img.src = 'thumbnails/' + file;
    img.closest('a').href = 'images/' + file;
  }
}
updateScreenshots();
if (theme === 'system') darkScheme.addEventListener('change', updateScreenshots);

for (const link of document.querySelectorAll('[data-guide]')) {
  link.href = HelpPreferences.withPreferences(link.href, language, theme).href;
}

const layouts = document.querySelector('.layouts');
const mosaic = document.querySelector('.mosaic');
const choices = layouts.querySelectorAll('button');
choices.forEach((button, index) => {
  button.addEventListener('click', () => {
    mosaic.dataset.layout = index;
    for (const choice of choices) choice.setAttribute('aria-pressed', String(choice === button));
  });
});
layouts.hidden = false;

if (language === 'ja') {
  const demo = document.querySelector('.walkthrough video');
  demo.poster = 'videos/demo-ja.webp';
  demo.src = 'videos/demo-ja.mp4';
}
