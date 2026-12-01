// Each navigation has its own element so an older response cannot replace it.
const SCREENS = {
  overview: showOverview, students: showStudents, companies: showCompanies,
  eligibility: showEligibility, ranked: showRanked, 'why-not': showWhyNot,
  'what-if': showWhatIf, drive: showDrive, reports: showReports, import: showImport,
};
const KEYS = Object.keys(SCREENS);
const TITLES = {
  overview: 'Overview', students: 'Students', companies: 'Companies',
  eligibility: 'Check eligibility', ranked: 'Ranked list', 'why-not': 'Eligibility gaps',
  'what-if': 'What-if simulator', drive: 'Placement drive',
  reports: 'Reports & exports', import: 'Import data',
};
let navigation = 0;
let firstNavigation = true;

async function route() {
  const name = Object.hasOwn(SCREENS, location.hash.slice(1)) ? location.hash.slice(1) : 'overview';
  const request = ++navigation;
  closeRecordForm(false);
  document.title = TITLES[name] + ' · PlaceWise';
  document.getElementById('current-screen').textContent = TITLES[name];
  document.body.dataset.screen = name;
  for (const link of document.querySelectorAll('.nav-link')) {
    if (link.dataset.screen === name) {
      link.setAttribute('aria-current', 'page');
      if (window.matchMedia('(max-width: 900px)').matches) {
        link.scrollIntoView({ inline: 'center', block: 'nearest' });
      }
    } else link.removeAttribute('aria-current');
  }
  const previous = document.getElementById('screen');
  const screen = document.createElement('div');
  screen.id = 'screen';
  screen.className = 'page';
  screen.tabIndex = -1;
  screen.setAttribute('aria-busy', 'true');
  screen.innerHTML = '<div class="boot"><span class="loading-spinner" aria-hidden="true"></span><p>Loading ' + esc(TITLES[name].toLowerCase()) + '…</p></div>';
  previous.replaceWith(screen);
  window.scrollTo(0, 0);
  try {
    await SCREENS[name](screen);
    if (request !== navigation) return;
    if (!firstNavigation) screen.focus({ preventScroll: true });
    firstNavigation = false;
  } catch (error) {
    if (request !== navigation || error.name === 'AbortError') return;
    screen.innerHTML = pageHead(TITLES[name]) + panel('Unable to load this screen', '',
      emptyState('Let’s try that again', esc(error.message), '<button class="btn primary" id="retry-screen">Retry</button>'));
    screen.querySelector('#retry-screen').onclick = route;
  } finally {
    screen.setAttribute('aria-busy', 'false');
  }
}

for (const element of document.querySelectorAll('[data-icon]')) {
  element.insertAdjacentHTML('afterbegin', icon(element.dataset.icon));
}
document.getElementById('today').textContent = new Intl.DateTimeFormat(undefined, {
  day: 'numeric', month: 'short', year: 'numeric',
}).format(new Date());
document.getElementById('today').dateTime = new Date().toISOString().slice(0, 10);
const shortcuts = document.getElementById('shortcuts-dialog');
document.getElementById('shortcut-list').innerHTML = KEYS.map(function (name, i) {
  return '<div class="shortcut-row"><span>' + TITLES[name] + '</span><kbd>' + i + '</kbd></div>';
}).join('');
document.getElementById('shortcuts-open').onclick = function () { shortcuts.showModal(); };
shortcuts.querySelector('[data-close-dialog]').onclick = function () { shortcuts.close(); };
shortcuts.onclick = function (event) { if (event.target === shortcuts) shortcuts.close(); };
document.addEventListener('keydown', function (event) {
  if (event.altKey || event.ctrlKey || event.metaKey || document.querySelector('dialog[open]')) return;
  if (event.target.closest('input, textarea, select, button, [contenteditable="true"]')) return;
  if (event.key === '?') { event.preventDefault(); shortcuts.showModal(); }
  if (/^[0-9]$/.test(event.key)) { event.preventDefault(); location.hash = KEYS[Number(event.key)]; }
});
window.addEventListener('hashchange', route);
api('GET', '/api/overview', {}, false).then(function (answer) {
  document.getElementById('storage').textContent = answer.storage;
}).catch(function () { document.getElementById('storage').textContent = 'Server unavailable'; });
route();
