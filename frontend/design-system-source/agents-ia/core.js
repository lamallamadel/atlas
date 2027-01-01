/* SF-33 Agents IA, maquette cliquable. Données de démonstration, rien n'est envoyé ni enregistré.
   Socle : icônes, état, coquilles (espace Pro, particulier, plateforme), barre de la maquette, boîtes de dialogue. */
const ic = (n) => `<svg viewBox="0 0 24 24" aria-hidden="true">${DS_ICONS[n] || DS_ICONS.info}</svg>`;
const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const dh = (n) => `${Number(n).toLocaleString('fr-FR').replace(/\u202f/g, '\u00a0')}\u00a0DH`;
const nb = (n) => Number(n).toLocaleString('fr-FR').replace(/\u202f/g, '\u00a0');
const AGENCY = 'Détroit Immobilier';
const TEAM = { admin: 'Yasmine Alaoui', manager: 'Omar Bennani', agent: 'Salma Idrissi', agent2: 'Mehdi Tazi', comptable: 'Nadia Chraibi' };

const ROLES = {
  admin: ['Administrateur', TEAM.admin, 'pro'], manager: ['Manager', TEAM.manager, 'pro'],
  agent: ['Agent', TEAM.agent, 'pro'], agent2: ['Agent, autre portefeuille', TEAM.agent2, 'pro'],
  comptable: ['Comptable', TEAM.comptable, 'pro'], support: ['Équipe Atlas, accès support', 'Équipe Atlas', 'pro'],
  owner: ['Particulier', 'Hicham El Amrani', 'owner'], superadmin: ['Équipe Atlas', 'Équipe Atlas', 'platform'],
  moderateur: ['Modérateur', 'Modération Atlas', 'platform'], visiteur: ['Visiteur', '', 'portal'], client: ['Client', 'Leïla Berrada', 'portal'],
};

/* Écrans du § 9 de SF-33, avec leurs états (§ 4, variantes et erreurs), leurs rôles (§ 7) et leurs exigences. */
const n3 = (a) => a.map((x) => 'EX-AGT-' + String(x).padStart(3, '0'));
const SCREENS = {
  plan: { label: 'Plan des écrans', route: 'Index de la maquette', uc: '', states: { normal: 'Normal' }, roles: ['admin'], ex: [] },
  agents: { label: 'Agents IA', route: '/pro/agents-ia', uc: 'UC-AGT1', lot: '1',
    states: { normal: 'Normal', eteint: 'Agence sans réglage : tout éteint', attente: 'En attente d’un prérequis', forfait: 'Forfait Essentiel', essai: 'Agence en essai', quota: 'Quota d’IA atteint', suspendue: 'Agence suspendue', lecture: 'Abonnement en lecture seule', module1: 'Un module coupé', module: 'Tous les modules coupés', chargement: 'Chargement', erreur: 'Erreur' },
    roles: ['admin', 'manager', 'agent', 'comptable', 'support'], ex: n3([1, 2, 3, 4, 5, 6, 7, 8, 10, 97, 98, 99, 113, 120, 121, 122, 123, 124, 126, 127, 128]) },
  reglages: { label: 'Réglages et essai d’un agent IA', route: '/pro/agents-ia/:key', uc: 'UC-AGT2', lot: '1, 2, 5, 7',
    states: { normal: 'Normal', echec: 'Jeu d’essai échoué', annexe: 'Annexe IA non acceptée' },
    roles: ['admin', 'manager', 'agent', 'support'], ex: n3([4, 10, 20, 21, 22, 23, 24, 39, 40, 48, 50, 74, 75, 82, 113]) },
  relances: { label: 'Relances et visites', route: '/pro/relances', uc: 'UC-AGT4', lot: '5',
    states: { normal: 'Normal', vide: 'Aucun plan à valider', manager: 'Validation du manager exigée', eteint: 'Agent IA éteint' },
    roles: ['admin', 'manager', 'agent', 'comptable'], ex: n3([6, 9, 60, 61, 72, 125]) },
  dossier: { label: 'Dossier : fil et onglet IA', route: '/pro/dossiers/:id', uc: 'UC-AGT3, UC-AGT4', lot: '0, 5',
    states: { propose: 'Plan proposé', actif: 'Plan actif', manager: 'Validé, attend le manager', reponse: 'Arrêté : le client a répondu', stop: 'Arrêté : « stop »', visite: 'Arrêté : visite prise', membre: 'Arrêté par un membre', modele: 'Modèle non approuvé par Meta', retenu: 'WhatsApp a retenu un message', quota: 'Quota de messages atteint', prospection: 'Sans accord de prospection', termine: 'Plan terminé', eteint: 'Agent IA éteint' },
    roles: ['manager', 'admin', 'agent', 'agent2', 'comptable', 'owner', 'support'], ex: n3([9, 35, 37, 38, 43, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 73, 75, 121, 125]) },
  annonce: { label: 'Fiche d’annonce : estimation, alertes', route: '/pro/annonces/:id', uc: 'UC-AGT5, UC-AGT6', lot: '3, 4, 8',
    states: { normal: 'Fiabilité Bonne', moyenne: 'Fiabilité Moyenne', faible: 'Fiabilité Faible, élargi à la ville', insuffisant: 'Moins de trois comparables', surface: 'Surface manquante', ecarte: 'Texte de l’IA écarté', sansia: 'Sans IA', eteint: 'Agent IA éteint' },
    roles: ['manager', 'admin', 'agent', 'agent2', 'comptable', 'owner', 'support'], ex: n3([9, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 94, 96, 100, 102, 103, 106, 121, 123]) },
  mandat: { label: 'Bourse aux mandats : estimation d’une demande', route: '/pro/mandats?demande=:id', uc: 'UC-AGT5', lot: '4.3',
    states: { normal: 'Estimation faite', vierge: 'Rien d’estimé', insuffisant: 'Moins de trois comparables', reprise: 'Fourchette reprise', modifiee: 'Montant changé après la reprise', envoyee: 'Proposition envoyée, fourchette du calcul', saisie: 'Proposition envoyée, montants saisis', eteint: 'Agent IA éteint après usage', forfait: 'Forfait Essentiel', retiree: 'Demande retirée' },
    roles: ['agent', 'admin', 'manager', 'comptable', 'owner', 'support'], ex: n3([91, 92, 93, 95, 98, 121]) },
  alertes: { label: 'Annonces : alertes de diffusion', route: '/pro/annonces', uc: 'UC-AGT6', lot: '3',
    states: { normal: 'Normal', vide: 'Aucune alerte', chargement: 'Chargement', eteint: 'Agent IA éteint' },
    roles: ['manager', 'admin', 'agent', 'comptable'], ex: n3([6, 9, 100, 101, 102, 103, 104, 105]) },
  portail: { label: 'Portail : assistant', route: 'Portail : accueil, recherche, fiche', uc: 'UC-AGT3', lot: 'A0, 2, 7',
    states: { normal: 'Normal', aucun: 'Aucun résultat', indisponible: 'Annonce plus disponible', plafond: 'Plafond du jour atteint', eteinte: 'Agence éteinte, suspendue ou en lecture seule', annexe: 'Avec IA, annexe non acceptée (domaine d’agence)', limite: 'Avec IA, 30 messages atteints', panne: 'Avec IA, modèle indisponible' },
    roles: ['visiteur'], ex: n3([30, 31, 32, 33, 34, 35, 36, 39, 40, 41, 42, 44, 45, 46, 47, 48, 49, 50, 114, 122]) },
  plateforme: { label: 'Plateforme : assistant du portail commun', route: '/plateforme/assistant-portail', uc: 'UC-AGT7', lot: '6',
    states: { normal: 'Normal', budget: 'Budget du mois atteint', ecart: 'Écart de neutralité au-delà du seuil', eteint: 'Assistant éteint' },
    roles: ['superadmin', 'moderateur', 'admin'], ex: n3([110, 111, 112, 113, 114, 115, 121]) },
  notifications: { label: 'Notifications', route: 'Cloche de l’espace, WhatsApp du client', uc: '§ 10', lot: '2 à 6',
    states: { normal: 'Normal' }, roles: ['agent', 'admin', 'owner', 'superadmin', 'client'], ex: n3([67, 68]) },
};

/* État de la maquette */
const S = {
  screen: 'plan', state: 'normal', role: 'admin', refs: false,
  agent: 'portal', rtab: 'reglages', dtab: 'ia', atab: 'estimation',
  page: 'accueil', mode: 'ATLAS', lang: 'fr', ai: false,
};

const role = () => ROLES[S.role];
const me = () => role()[1];
const isAdmin = () => S.role === 'admin';
const isBoss = () => S.role === 'admin' || S.role === 'manager';
const readOnly = () => S.role === 'support';

/* Composants ds-* */
const av = (n, size = '') => `<span class="ds-avatar ${size && 'ds-avatar--' + size}" role="img" aria-label="${esc(n)}">${esc(n.split(' ').map((x) => x[0]).slice(0, 2).join(''))}</span>`;
const badge = (t, k = '') => `<span class="ds-badge ${k && 'ds-badge--' + k}">${esc(t)}</span>`;
const btn = (label, a, { v = '', k = 'ghost', icon, sm, off, cls = '' } = {}) =>
  `<button type="button" class="ds-btn ds-btn--${k} ${sm ? 'ds-btn--sm' : ''} ${cls}" data-a="${a}" data-v="${esc(v)}" ${off ? `aria-disabled="true" title="${esc(off)}"` : ''}>${icon ? ic(icon) : ''}${label}</button>`;
const link = (label, a, v = '') => `<button type="button" class="link" data-a="${a}" data-v="${esc(v)}">${label}</button>`;
const empty = (icon, t, d, cta = '') => `<div class="card empty">${ic(icon)}<h2>${t}</h2><p>${d}</p>${cta}</div>`;
const note = (kind, text, cta = '', icon) => `<div class="note ${kind && 'note--' + kind}" role="${kind === 'error' ? 'alert' : 'status'}">${ic(icon || (kind === 'ai' ? 'sparkle' : kind === 'success' ? 'check' : kind === 'plain' ? 'info' : 'alert-circle'))}<p class="grow">${text}</p>${cta}</div>`;
const header = ({ eyebrow, back, before = '', accent = '', after = '', desc = '', actions = '', extra = '' }) => `<header class="ds-page-header"><div>
  ${back ? `<button type="button" class="eyebrow" data-a="go" data-v="${back}"><span aria-hidden="true">‹ </span>${eyebrow}</button>` : `<div class="eyebrow">${eyebrow}</div>`}
  <h1>${esc(before)} ${accent ? `<em>${esc(accent)}</em>` : ''} ${esc(after)}</h1>${desc ? `<p>${desc}</p>` : ''}${extra}</div><div class="actions">${actions}</div></header>`;
const tabs = (label, list, on, a) => `<div class="ds-tabs" role="tablist" aria-label="${label}">${list.map(([k, l]) => `<button type="button" role="tab" aria-selected="${k === on}" data-a="${a}" data-v="${k}">${l}</button>`).join('')}</div>`;
const sw = (id, label, on, a, { v = '', off = false, hide = false } = {}) => `<label class="ds-switch"><input type="checkbox" role="switch" id="${id}" ${on ? 'checked' : ''} ${off ? 'disabled' : ''} data-sw="${a}" data-v="${v}"><span class="track" aria-hidden="true"></span><span class="${hide ? 'sr' : ''}">${label}</span></label>`;
const progress = (label, used, max, unit = '') => {
  const p = Math.min(100, Math.round((used / max) * 100)), k = p >= 100 ? 'error' : p >= 80 ? 'warning' : '';
  return `<div class="ds-progress ${k && 'ds-progress--' + k}"><div class="ds-progress__top"><span>${label}</span><b>${nb(used)} / ${nb(max)}${unit}</b></div>
    <div class="ds-progress__track" role="progressbar" aria-label="${esc(label)}" aria-valuemin="0" aria-valuemax="${max}" aria-valuenow="${Math.min(used, max)}"><div class="ds-progress__bar" style="width:${p}%"></div></div></div>`;
};
const kpi = (value, label, a, v = '') => a ? `<button type="button" class="ds-kpi" data-a="${a}" data-v="${v}"><span class="ds-kpi__value">${value}</span><span class="ds-kpi__label">${label}</span></button>`
  : `<div class="ds-kpi"><span class="ds-kpi__value">${value}</span><span class="ds-kpi__label">${label}</span></div>`;
const facts = (rows) => `<dl class="ds-facts">${rows.map(([k, v]) => `<div><dt>${k}</dt><dd>${v}</dd></div>`).join('')}</dl>`;
const table = (head, rows, cap) => `<div class="ds-table-wrap"><table class="ds-table">${cap ? `<caption class="sr">${cap}</caption>` : ''}<thead><tr>${head.map((h) => `<th scope="col" ${/^#/.test(h) ? 'class="num"' : ''}>${h.replace(/^#/, '')}</th>`).join('')}</tr></thead>
  <tbody>${rows.map((r) => `<tr>${r.map((c, i) => `<td ${/^#/.test(head[i]) ? 'class="num"' : ''}>${c}</td>`).join('')}</tr>`).join('')}</tbody></table></div>`;
const field = (id, label, control, hint = '') => `<div class="field"><label for="${id}">${label}</label>${control}${hint ? `<span class="hint">${hint}</span>` : ''}</div>`;
const aiTag = (t = 'Proposé par l’IA') => `<span class="ai-tag">${ic('sparkle')}${t}</span>`;
const skeleton = (n = 3) => `<div aria-busy="true" aria-label="Chargement">${'<div class="sk"></div>'.repeat(n)}</div>`;

/* Coquilles */
const NAV = [
  [null, [['home', 'Accueil'], ['sparkle', 'Atlas IA']]],
  ['Activité', [['clock', 'Relances et visites', 'relances'], ['check', 'Passages à valider'], ['calendar', 'Agenda'], ['tasks', 'Tâches']]],
  ['Immobilier', [['folder', 'Dossiers', 'dossier'], ['users', 'Contacts'], ['megaphone', 'Annonces', 'alertes'], ['inbox', 'Bourse aux mandats', 'mandat']]],
  ['Pilotage', [['bars-asc', 'Rapports']]],
  ['Administration', [['refresh', 'Règles des dossiers'], ['coin', 'Comptabilité'], ['send', 'Suivi des envois'], ['sparkle', 'Agents IA', 'agents']]],
];
const moduleOff = () => S.screen === 'agents' && S.state === 'module';
function navFor() {
  if (S.role === 'comptable') return [['Administration', [['coin', 'Comptabilité']]]];
  return NAV.map(([g, it]) => [g, it.filter(([, l]) => {
    if (g === 'Administration') return isBoss() || readOnly() ? !(l === 'Agents IA' && moduleOff()) : false;
    return true;
  })]).filter(([, it]) => it.length);
}
const here = { agents: 'Agents IA', reglages: 'Agents IA', relances: 'Relances et visites', dossier: 'Dossiers', annonce: 'Annonces', alertes: 'Annonces', mandat: 'Bourse aux mandats', notifications: 'Accueil', plan: '' };
const counts = () => ({ 'Relances et visites': S.role === 'comptable' ? 0 : plansToValidate().length, Annonces: openAlerts().length });
function shell(body, { banner = '' } = {}) {
  const c = counts();
  const sup = readOnly() ? `<div class="spb" role="region" aria-label="Accès support en cours">${ic('eye')}<p><strong>Accès support : ${AGENCY}</strong>, en lecture seule jusqu’à 11:35. Motif : « Vérifier l’état des agents IA après un signalement ». L’ouverture est inscrite au journal.</p>${btn('Fermer l’accès', 'closeSupport', { sm: true })}</div>` : '';
  return `${sup}<div class="topnav"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name grow">Atlas</span>${av(me(), 'sm')}</div>
  <div class="app"><nav class="side" aria-label="Navigation principale"><div class="brand"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name">Atlas</span></div>
    ${navFor().map(([g, it]) => (g ? `<h2>${g}</h2>` : '') + it.map(([i, l, to]) => `<button type="button" class="nav" ${l === here[S.screen] ? 'aria-current="page"' : ''} data-a="${to ? 'go' : 'out'}" data-v="${to || ''}">${ic(i)}<span>${l}</span>${c[l] ? `<span class="count" aria-label="${c[l]} à traiter">${c[l]}</span>` : ''}</button>`).join('')).join('')}
    <div class="who">${av(me(), 'sm')}<span><b>${esc(me())}</b>${role()[0]} · ${AGENCY}</span></div></nav>
    <main class="pro-page" id="main">${banner}${body}</main></div>`;
}
function ownerShell(body) {
  return `<div class="topnav"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name grow">Atlas</span>${av(me(), 'sm')}</div>
  <div class="app"><nav class="side" aria-label="Navigation principale"><div class="brand"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name">Atlas</span></div>
    <h2>Mon espace</h2>${[['megaphone', 'Mes annonces', 'annonce'], ['inbox', 'Demandes reçues', 'dossier'], ['building', 'Propositions des agences', 'mandat'], ['bell', 'Notifications', 'notifications']].map(([i, l, to]) => `<button type="button" class="nav" ${S.screen === to ? 'aria-current="page"' : ''} data-a="go" data-v="${to}">${ic(i)}<span>${l}</span></button>`).join('')}
    <div class="who">${av(me(), 'sm')}<span><b>${esc(me())}</b>Particulier</span></div></nav>
    <main class="pro-page" id="main">${body}</main></div>`;
}
const PLATFORM_NAV = [['tasks', 'À traiter'], ['check', 'Annonces à vérifier'], ['alert-circle', 'Annonces signalées', 'mod'], ['building', 'Organisations'], ['trending-up', 'Usage des agences'], ['coin', 'Abonnements'], ['sparkle', 'Assistant du portail', 'sa'], ['clock', 'Journal de la plateforme']];
function platformShell(body) {
  const mod = S.role === 'moderateur';
  const items = PLATFORM_NAV.filter(([, l]) => !mod || /signalées|vérifier/.test(l));
  const cur = S.screen === 'notifications' ? 'À traiter' : mod ? 'Annonces signalées' : 'Assistant du portail';
  return `<div class="topnav"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name grow">Atlas</span>${av(me(), 'sm')}</div>
  <div class="app"><nav class="side" aria-label="Navigation de la plateforme"><div class="brand"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name">Atlas</span></div>
    <h2>Plateforme</h2>${items.map(([i, l, to]) => `<button type="button" class="nav" ${l === cur ? 'aria-current="page"' : ''} data-a="${to ? 'go' : 'out'}" data-v="${to ? 'plateforme' : ''}">${ic(i)}<span>${l}</span></button>`).join('')}
    <div class="who">${av(me(), 'sm')}<span><b>${esc(me())}</b>${role()[0]}</span></div></nav>
    <main class="pro-page" id="main">${body}</main></div>`;
}
const denied = (text, code = 'Erreur 403', title = 'Accès refusé') => `<div class="denied"><section class="card" aria-labelledby="denied-title"><span class="code">${ic('lock')}${code}</span>
  <h1 id="denied-title">${title}</h1><p>${text}</p><p class="small">Compte : ${esc(me())} · Rôle : ${role()[0]} · Agence : ${AGENCY}</p><div>${btn('Retour au plan des écrans', 'go', { v: 'plan', k: 'marine' })}</div></section></div>`;

/* Boîte de dialogue, message bref */
let toastTimer;
const toast = (t) => {
  ($('#dlg').open ? $('#dlg') : document.body).append($('#toast'));
  $('#toast').innerHTML = `<span>${esc(t)}</span>`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => ($('#toast').innerHTML = ''), 4500);
};
function dialog(title, body, ok, submit, { k = 'marine', cancel = 'Annuler' } = {}) {
  const d = $('#dlg');
  d.innerHTML = `<form novalidate><h2 id="dlg-title">${title}</h2>${body}<footer><button type="button" class="ds-btn ds-btn--ghost" data-a="close">${cancel}</button>${ok ? `<button class="ds-btn ds-btn--${k}">${ok}</button>` : ''}</footer></form>`;
  d.querySelector('form').onsubmit = (e) => {
    e.preventDefault();
    if (submit && submit(new FormData(e.target), d) === false) return;
    closeDialog(); render();
  };
  d.showModal();
}
const closeDialog = () => { document.body.append($('#toast')); $('#dlg').close(); };
const fail = (id, text) => {
  const i = $('#' + id);
  i.setAttribute('aria-invalid', 'true'); i.setAttribute('aria-describedby', id + '-err');
  if (!$('#' + id + '-err')) i.insertAdjacentHTML('afterend', `<span class="err" id="${id}-err"></span>`);
  $('#' + id + '-err').textContent = text; i.focus();
  return false;
};
const act = {}; const onSwitch = {}; const VIEWS = {};
