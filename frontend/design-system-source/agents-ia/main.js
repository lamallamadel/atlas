/* Navigation, barre de la maquette, délégation d'événements. */
const STATE_NOTE = {
  'portail:plafond': 'Plafond du jour atteint (429 ASSISTANT_DAILY_CAP) : la fenêtre n’est plus proposée ; le formulaire de contact de la fiche reste.',
  'portail:eteinte': 'Agence éteinte, suspendue ou en lecture seule. Sur son domaine, pas d’assistant. Sur le portail commun, ses annonces restent citées ; « Être recontacté(e) » renvoie au formulaire de la fiche (409 ASSISTANT_OFF).',
  'portail:annexe': 'Domaine d’agence sans annexe IA acceptée : l’assistant reste sans IA, même si son IA est demandée.',
  'portail:limite': 'Avec IA : 30 messages atteints (429 au 31e).', 'portail:panne': 'Avec IA : le modèle ne répond pas (503) ; l’assistant continue sans IA.',
  'portail:indisponible': 'L’annonce a été retirée pendant la conversation : le passage de main est refusé (410).',
  'portail:aucun': 'La recherche ne rend aucune annonce.',
  'agents:forfait': 'Estimation à partir du forfait Agence : décision D-AGT-09 du 2027-01-01 (carte à l’arrêt, 409 AGENT_BLOCKED, routes 403 PLAN_UPGRADE_REQUIRED). Pour le suivi des leads, D-AGT-09 reste une proposition.',
  'agents:essai': 'Décision D-AGT-14 du 2027-01-01, pour l’estimation seulement : l’essai donne le calcul, pas l’IA générative. Aucun modèle n’est appelé (EX-AGT-128).',
  'mandat:forfait': 'Niveau Essentiel : le bloc « Estimation » n’est pas montré, les routes répondent 403 PLAN_UPGRADE_REQUIRED. L’agent saisit lui-même les deux montants.',
  'mandat:eteint': 'Agent IA éteint après usage : la dernière estimation reste lisible et peut encore être reprise ; « Estimer » répond 409 AGENT_OFF. Éteint sans aucune estimation, le bloc n’est pas montré.',
  'mandat:retiree': 'Demande retirée, expirée, ou compte du particulier supprimé : l’agence relit son estimation, sans lien vers la demande (EX-AGT-095).',
  'mandat:modifiee': 'Un montant changé après la reprise : la proposition part avec les montants de l’agent, sans la mention du calcul.',
  'plateforme:ecart': 'Proposition D-AGT-17 : seuil de 20 points sur 30 jours.',
  'dossier:manager': 'L’agence exige la validation du manager : valider ne donne aucun droit de plus.',
};
function go(screen, state, extra = {}) {
  if (screen.includes(':')) { const [s, st, r, tab] = screen.split(':'); screen = s; state = st; if (r) extra.role = r; if (tab) extra[s === 'dossier' ? 'dtab' : s === 'reglages' ? 'rtab' : 'atab'] = tab; }
  const leaving = S.screen !== screen;
  S.screen = screen; S.state = state || Object.keys(SCREENS[screen].states)[0];
  Object.assign(S, extra);
  if (!extra.role && !SCREENS[screen].roles.includes(S.role)) S.role = SCREENS[screen].roles[0];
  if (screen === 'portail' || (screen === 'reglages' && S.rtab === 'essai')) { if (screen === 'portail' && leaving) { if (!extra.page) S.page = 'accueil'; S.listing = 1; } paReset(); }
  if (screen === 'dossier') S.replySent = false;
  render(); window.scrollTo(0, 0);
  $('#main')?.setAttribute('tabindex', '-1'); $('#main')?.focus({ preventScroll: true });
}
function bar() {
  const sc = SCREENS[S.screen], opt = (o, on) => Object.entries(o).map(([k, l]) => `<option value="${k}" ${k === on ? 'selected' : ''}>${l}</option>`).join('');
  const sel = (id, label, html) => `<label>${label}<select id="${id}">${html}</select></label>`;
  const o = (name, label, o2, on) => `<label>${label}<select data-opt="${name}">${opt(o2, on)}</select></label>`;
  let more = '';
  if (S.screen === 'reglages') more = o('agent', 'Agent IA', Object.fromEntries(AGENT_KEYS.map((k) => [k, AGENTS[k].name])), S.agent) + o('rtab', 'Onglet', { reglages: 'Réglages', essai: 'Essayer', jeu: 'Jeu d’essai', historique: 'Historique' }, S.rtab);
  if (S.screen === 'dossier') more = o('dtab', 'Onglet', { fil: 'Fil', ia: 'IA' }, S.dtab);
  if (S.screen === 'annonce') more = o('atab', 'Onglet', { estimation: 'Estimation', alertes: 'Alertes', textes: 'Textes par portail' }, S.atab);
  if (S.screen === 'portail') more = o('page', 'Page', { accueil: 'Accueil', recherche: 'Recherche', fiche: 'Fiche' }, S.page) + o('mode', 'Mode', { ATLAS: 'Portail commun', AGENCY: 'Domaine d’agence' }, S.mode) + o('lang', 'Langue', { fr: 'Français', ar: 'العربية' }, S.lang) + o('ai', 'IA', { non: 'Sans IA', oui: 'Avec IA' }, S.ai ? 'oui' : 'non');
  const noteTxt = STATE_NOTE[S.screen + ':' + S.state];
  $('#bar').innerHTML = `<div class="mk"><strong>Maquette SF-33, données de démonstration</strong>
    ${sel('mk-screen', 'Écran', opt(Object.fromEntries(Object.entries(SCREENS).map(([k, s]) => [k, s.label])), S.screen))}
    ${Object.keys(sc.states).length > 1 ? sel('mk-state', 'État', opt(sc.states, S.state)) : ''}
    ${sc.roles.length > 1 ? sel('mk-role', 'Vu par', opt(Object.fromEntries(sc.roles.map((r) => [r, ROLES[r][0] + (ROLES[r][1] && ROLES[r][1] !== ROLES[r][0] ? ' · ' + ROLES[r][1] : '')])), S.role)) : ''}
    ${more}<button type="button" data-a="theme" aria-pressed="${document.documentElement.dataset.theme === 'dark'}">${document.documentElement.dataset.theme === 'dark' ? 'Thème clair' : 'Thème sombre'}</button></div>
    ${noteTxt ? `<p class="mk-note">${noteTxt}</p>` : ''}
    ${sc.ex.length ? `<details class="mk-ref" ${S.refs ? 'open' : ''}><summary>Repères SF-33 (${sc.ex.length}) · ${sc.uc} · lot ${sc.lot} · <span class="code">${sc.route}</span></summary><ul>${sc.ex.map((id) => `<li><code>${id}</code><span>${esc(SF33_EX[id][0])}</span></li>`).join('')}</ul></details>` : ''}`;
  $('.mk-ref')?.addEventListener('toggle', (e) => { S.refs = e.target.open; });
}
function render() {
  const sc = SCREENS[S.screen];
  if (!sc.states[S.state]) S.state = Object.keys(sc.states)[0];
  if (!sc.roles.includes(S.role)) S.role = sc.roles[0];
  if (S.screen === 'portail' && S.state === 'annexe') S.mode = 'AGENCY';
  if (S.screen === 'portail' && ['annexe', 'limite', 'panne'].includes(S.state)) S.ai = true;
  if (S.screen === 'reglages' && !AGENTS[S.agent]) S.agent = 'portal';
  const keep = document.activeElement?.id, thread = $('.pa-thread')?.scrollTop;
  bar();
  $('#app').innerHTML = VIEWS[S.screen]();
  document.title = `${sc.label} · SF-33 Agents IA, maquette`;
  document.documentElement.lang = 'fr';
  const th = $('.pa-thread'); if (th) th.scrollTop = th.scrollHeight;
  if (keep && /^(pa-|e-|s-|pf-)/.test(keep)) document.getElementById(keep)?.focus({ preventScroll: true });
  try { history.replaceState(null, '', `#${S.screen}/${S.state}/${S.role}`); } catch (e) { /* aperçu sans historique */ }
}

Object.assign(act, {
  go: (v) => go(v),
  out: () => toast('Hors de cette maquette.'),
  close: () => closeDialog(),
  state: (v) => { S.state = v; render(); },
  theme: () => { const d = document.documentElement; d.dataset.theme = d.dataset.theme === 'dark' ? 'light' : 'dark'; bar(); },
});
act.openAgent = (v) => { const [k, tab] = v.split(':'); S.agent = k; go('reglages', k === 'portal' && S.state === 'attente' ? 'annexe' : 'normal', { rtab: tab }); };

document.addEventListener('click', (e) => {
  const b = e.target.closest('[data-a]');
  if (!b || b.getAttribute('aria-disabled') === 'true') return;
  const fn = act[b.dataset.a];
  if (fn) fn(b.dataset.v, b);
});
document.addEventListener('change', (e) => {
  const el = e.target;
  if (el.id === 'mk-screen') return go(el.value);
  if (el.id === 'mk-state') { S.state = el.value; if (S.screen === 'portail' || S.rtab === 'essai') paReset(); if (S.screen === 'dossier') { S.replySent = false; S.plans[0].status = 'PROPOSED'; } return render(); }
  if (el.id === 'mk-role') { S.role = el.value; return render(); }
  if (el.dataset.sw) return onSwitch[el.dataset.sw]?.(el.dataset.v, el.checked, el);
  if (el.dataset.opt) {
    const k = el.dataset.opt; S[k] = k === 'ai' ? el.value === 'oui' : el.value;
    if (['mode', 'lang', 'ai', 'page'].includes(k)) { if (k === 'page') S.listing = 1; paReset(); if (k !== 'page') S.pa.open = true; }
    if (k === 'rtab' && el.value === 'essai') paReset();
    render();
  }
});
document.addEventListener('submit', (e) => {
  const f = e.target.closest('form[data-form]');
  if (!f) return;
  e.preventDefault();
  const name = f.dataset.form, data = new FormData(f);
  if (FORMS[name]) return FORMS[name](data, f);
  if (name === 'settings') {
    const k = S.agent, set = S.set[k];
    if (k === 'follow_up') {
      const steps = +data.get('steps'), delays = String(data.get('delays')).split(/[,;\s]+/).filter(Boolean).map(Number);
      const okNum = delays.every((d) => Number.isInteger(d) && d >= 1 && d <= 30), inc = delays.every((d, i) => i === 0 || d > delays[i - 1]);
      if (delays.length !== steps || !okNum || !inc) return fail('s-delays', `Indiquez ${steps} délai${steps > 1 ? 's' : ''} en jours, du plus court au plus long, par exemple ${[1, 3, 7, 14].slice(0, steps).join(', ')}.`);
      if (!['whatsapp', 'sms', 'email'].some((c) => data.get(c))) return fail('s-delays', 'Gardez au moins un canal.');
      Object.assign(set, { steps, delays, whatsapp: !!data.get('whatsapp'), sms: !!data.get('sms'), email: !!data.get('email') });
      logIt(k, `a réglé le plan : ${steps} étape${steps > 1 ? 's' : ''}, délais ${delays.map((d) => 'J+' + d).join(', ')}`);
    } else if (k === 'portal') {
      const cap = +data.get('cap');
      if (!(cap >= 10 && cap <= 2000)) return fail('s-cap', 'Indiquez un plafond entre 10 et 2 000 conversations par jour.');
      set.cap = cap; set.ar = !!data.get('ar'); logIt(k, `a réglé le plafond du jour à ${nb(cap)} conversations`);
    } else if (k === 'syndication') {
      if (!data.get('mubawab') && !data.get('avito')) return toast('Gardez au moins un portail contrôlé.');
      set.mubawab = !!data.get('mubawab'); set.avito = !!data.get('avito'); logIt(k, 'a réglé les portails contrôlés');
    } else logIt(k, 'a enregistré les réglages');
    render(); toast('Réglages enregistrés.');
  }
});
document.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey && e.target.id === 'pa-q') { e.preventDefault(); e.target.form.requestSubmit(); } });

/* Départ : écran, état et rôle de l'adresse, sinon le plan des écrans */
(() => {
  const [s, st, r] = (location.hash || '').slice(1).split('/');
  if (SCREENS[s]) go(s, st, r && ROLES[r] ? { role: r } : {}); else go('plan');
})();
