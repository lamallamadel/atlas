/* Annonces : estimation du bien (UC-AGT5), alertes de diffusion (UC-AGT6), textes par portail (lot 8). */
const ANNONCE = { ref: 'ATL-2041', titre: 'Appartement 3 pièces, Malabata', prix: 1450000, surface: 100, etage: '4e étage', agent: TEAM.agent };
const sevOf = { high: ['Grave', 'error'], mid: ['À corriger', 'warning'], low: ['À surveiller', 'info'] };
const ALERTS = [
  { id: 1, kind: 'SOLD_STILL_PUBLISHED', sev: 'high', ann: 'Duplex 4 pièces, Marshan', ref: 'ATL-2012', agent: TEAM.agent, text: 'Ce bien est vendu ou loué et son annonce est encore publiée.', detail: 'Le dossier est passé à « Gagné » le sam. 26 déc.', fix: 'Dépublier' },
  { id: 2, kind: 'FEED_STALE', sev: 'high', ann: 'Flux Avito', ref: 'Toutes les annonces', agent: null, text: 'Avito n’a pas lu votre flux depuis 48 heures.', detail: 'Dernière lecture : sam. 26 déc. à 09:40.', fix: 'Vérifier le flux' },
  { id: 3, kind: 'PRICE_OUTLIER', sev: 'mid', ann: 'Studio, Centre-ville', ref: 'ATL-2077', agent: TEAM.agent, text: 'Prix à plus de 40 % au-dessus de la fourchette du quartier.', detail: '1 950 000 DH affichés ; fourchette du quartier : 620 000 à 790 000 DH.', fix: 'Corriger le prix' },
  { id: 4, kind: 'MISSING_FIELD', sev: 'mid', ann: 'Appartement 3 pièces, Malabata', ref: 'ATL-2041', agent: TEAM.agent, text: 'Champ exigé par Mubawab : l’étage n’est pas renseigné dans le flux.', detail: 'Sans ce champ, Mubawab peut refuser l’annonce.', fix: 'Corriger' },
  { id: 5, kind: 'PHOTOS', sev: 'mid', ann: 'Villa 5 pièces, Cap Spartel', ref: 'ATL-1987', agent: TEAM.agent2, text: 'Deux photos seulement : Avito en demande au moins trois.', detail: '', fix: 'Ajouter des photos' },
  { id: 6, kind: 'DUPLICATE', sev: 'mid', ann: 'Appartement 2 pièces, Iberia', ref: 'ATL-2063', agent: TEAM.agent, text: 'Doublon probable de l’annonce ATL-1820 de votre agence : même adresse, même surface.', detail: '', fix: 'Comparer' },
  { id: 7, kind: 'NO_REQUEST_30D', sev: 'low', ann: 'Terrain 400 m², Boubana', ref: 'ATL-1902', agent: TEAM.agent2, text: 'Aucune demande depuis 30 jours.', detail: 'Publiée le 12 nov. 2026.', fix: 'Revoir l’annonce' },
];
S.alertDone = {};
function openAlerts() {
  if (!S.ag.syndication.on || (S.screen === 'alertes' && ['vide', 'eteint'].includes(S.state)) || S.role === 'comptable') return [];
  return ALERTS.filter((a) => !S.alertDone[a.id] && (isBoss() || readOnly() || a.agent === me() || (a.agent === null && false)));
}
const KIND_LABEL = { SOLD_STILL_PUBLISHED: 'Bien conclu encore publié', FEED_STALE: 'Flux non lu', PRICE_OUTLIER: 'Prix hors fourchette', MISSING_FIELD: 'Champ exigé par un portail', PHOTOS: 'Photos', DUPLICATE: 'Doublon', NO_REQUEST_30D: 'Sans demande' };
function alertList(alerts, { preview = false } = {}) {
  if (!alerts.length) return '';
  const ro = readOnly() || preview;
  return ['high', 'mid', 'low'].map((sv) => {
    const g = alerts.filter((a) => a.sev === sv);
    if (!g.length) return '';
    return `<div class="sev">${badge(sevOf[sv][0], sevOf[sv][1])}<span>${g.length} alerte${g.length > 1 ? 's' : ''}</span></div>` + g.map((a) => `<div class="alert" data-sev="${sv}">${ic(sv === 'low' ? 'info' : 'alert-circle')}
      <div><div class="name">${a.text}</div><div class="small">${a.ann} · ${a.ref}${a.agent && isBoss() && !preview ? ` · ${a.agent}` : ''} · ${KIND_LABEL[a.kind]}</div>${a.detail ? `<div class="small">${a.detail}</div>` : ''}</div>
      <div class="actions">${ro ? '' : a.kind === 'SOLD_STILL_PUBLISHED' ? btn('Dépublier', 'unpublish', { v: a.id, sm: true, k: 'marine' }) : btn(a.fix, 'fixAlert', { v: a.id, sm: true, k: 'marine' })}${ro ? '' : btn('Ignorer', 'ignoreAlert', { v: a.id, sm: true })}</div></div>`).join('');
  }).join('');
}

/* ── Estimation ── */
const COMPS = [
  ['Malabata', 96, 14900, AGENCY], ['Malabata', 104, 14100, null], ['Malabata', 88, 15200, null], ['Malabata', 110, 13600, AGENCY], ['Malabata', 92, 14700, null],
  ['Malabata', 120, 13200, null], ['Malabata', 98, 14500, null], ['Malabata', 101, 14300, AGENCY], ['Malabata', 85, 15400, null],
];
const CITY_COMPS = [['Iberia', 95, 13900, null], ['Marshan', 108, 15100, null], ['Centre-ville', 90, 13400, AGENCY], ['Boubana', 115, 12800, null], ['Iberia', 102, 14200, null]];
const EST = {
  normal: { n: 9, zone: 'le quartier Malabata', rel: ['Bonne', 'success', '9 comparables dans le quartier'], low: 1320000, mid: 1440000, high: 1560000, m2: 14400, comps: COMPS },
  moyenne: { n: 4, zone: 'le quartier Malabata', rel: ['Moyenne', 'warning', '4 comparables dans le quartier'], low: 1290000, mid: 1430000, high: 1590000, m2: 14300, comps: COMPS.slice(0, 4) },
  faible: { n: 5, zone: 'la ville de Tanger', rel: ['Faible', 'error', '2 comparables dans le quartier : calcul élargi à la ville'], low: 1210000, mid: 1390000, high: 1580000, m2: 13900, comps: CITY_COMPS },
};
const PITCH_AI = 'Cet appartement de 100 m² au 4e étage se situe au cœur de la fourchette observée à Malabata. Sa surface, proche de la médiane des biens comparables, et son bon état général soutiennent un prix affiché autour de 1 440 000 DH, soit 14 400 DH par m². L’étage élevé, avec ascenseur, joue en sa faveur.';
const pitchPlain = (e) => `Le bien est estimé entre ${dh(e.low)} et ${dh(e.high)}, avec une médiane de ${dh(e.mid)}, soit ${dh(e.m2)} par m². Le calcul s’appuie sur ${e.n} annonces comparables dans ${e.zone}, corrigées de la surface, de l’étage et de l’état.`;
const estKey = (st) => (EST[st] ? st : ['ecarte', 'sansia'].includes(st) ? 'normal' : null);

function estimationForm(ro, st) {
  const dis = ro ? 'disabled' : '', sel = (id, l, opts, v) => field(id, l, `<select id="${id}" ${dis}>${opts.map((o) => `<option ${o === v ? 'selected' : ''}>${o}</option>`).join('')}</select>`);
  return `<section class="card pad stackv" aria-labelledby="est-f"><h2 id="est-f" style="margin:0">Le bien</h2>
    <div class="cols">${sel('e-type', 'Type', ['Appartement', 'Villa', 'Studio', 'Terrain'], 'Appartement')}${sel('e-tx', 'Transaction', ['Vente', 'Location'], 'Vente')}</div>
    <div class="cols">${sel('e-ville', 'Ville', ['Tanger', 'Tétouan'], 'Tanger')}${sel('e-q', 'Quartier', ['Malabata', 'Iberia', 'Marshan', 'Boubana'], 'Malabata')}</div>
    <div class="trio">${field('e-surf', 'Surface, en m²', `<input id="e-surf" type="number" inputmode="numeric" value="${st === 'surface' ? '' : 100}" ${dis} ${st === 'surface' ? 'aria-invalid="true" aria-describedby="e-surf-err"' : ''}>${st === 'surface' ? '<span class="err" id="e-surf-err">Indiquez la surface pour estimer ce bien.</span>' : ''}`)}
      ${sel('e-et', 'Étage', ['Rez-de-chaussée', '1er à 3e', '4e et plus'], '4e et plus')}${sel('e-etat', 'État', ['À rénover', 'Bon état', 'Neuf ou refait'], 'Bon état')}</div>
    ${ro ? '' : `<div class="actions">${btn('Estimer ce bien', 'estimate', { k: 'marine', icon: 'gauge' })}</div>`}</section>`;
}

function estimationPanel(st, { preview = false } = {}) {
  const ro = readOnly();
  if (st === 'eteint' || (!preview && !S.ag.valuation.on)) return note('plain', `<strong>${offLine('valuation')}</strong> Les estimations déjà faites restent lisibles.`, isAdmin() ? btn('Ouvrir Agents IA', 'go', { v: 'agents', sm: true }) : '')
    + `<section class="card pad stackv"><h2 style="margin:0">Dernière estimation</h2><p class="small">Faite le mar. 22 déc. 2026 par ${TEAM.agent} · règles version 1 · 9 comparables gardés</p><div><div class="eyebrow">Fourchette de prix, en DH</div><div class="range">${kpi(nb(1320000), 'Basse')}${kpi(nb(1440000), 'Médiane')}${kpi(nb(1560000), 'Haute')}</div></div><p class="small">Calculé sur des prix affichés, pas sur des prix de vente.</p></section>`;
  const form = estimationForm(ro || preview, st);
  if (st === 'surface') return `<div class="split split--even">${form}<section class="card empty">${ic('gauge')}<h2>Indiquez la surface pour estimer ce bien.</h2><p>Sans surface, Atlas ne peut pas calculer un prix au m².</p></section></div>`;
  if (st === 'insuffisant') return `<div class="split split--even">${form}<section class="card empty">${ic('gauge')}<h2>Pas assez d’annonces comparables pour donner un chiffre.</h2><p>Deux annonces comparables dans le quartier Malabata. Il en faut au moins trois : Atlas ne donne ni fourchette, ni texte.</p>${ro ? '' : btn('Élargir à la ville', 'state', { v: 'faible', k: 'marine' })}</section></div>`;
  const e = EST[estKey(st)], aiOn = S.ag.valuation.ai && st !== 'sansia' && !(S.screen === 'agents' && S.state === 'quota');
  const byAi = aiOn && st !== 'ecarte';
  const pitch = `<section class="card pad stackv ${byAi ? 'card--ai' : ''}" aria-labelledby="pitch-t"><div class="row row--between"><div>${byAi ? aiTag('Rédigé par l’IA à partir du calcul') : badge('Texte sans IA')}<h2 id="pitch-t" style="margin:6px 0 0">Argumentaire</h2></div></div>
      ${st === 'ecarte' ? note('warning', 'Le texte de l’IA a été écarté : il citait un montant absent du calcul. Le texte sans IA est gardé.') : ''}
      <p>${byAi ? PITCH_AI : pitchPlain(e)}</p><p class="small">${byAi ? 'L’IA rédige le texte, jamais un chiffre : chaque montant vient du calcul.' : 'Texte construit par Atlas à partir du calcul, sans appel à un modèle.'}</p></section>`;
  const result = `<section class="card pad stackv" aria-labelledby="est-r"><div class="row row--between"><h2 id="est-r" style="margin:0">Estimation</h2><span class="row">${badge('Fiabilité ' + e.rel[0], e.rel[1])}<span class="small">${e.rel[2]}</span></span></div>
      <div><div class="eyebrow">Fourchette de prix, en DH</div><div class="range">${kpi(nb(e.low), 'Basse')}${kpi(nb(e.mid), 'Médiane')}${kpi(nb(e.high), 'Haute')}</div></div>
      <p><strong>${dh(e.m2)} par m²</strong> <span class="small">· prix affiché de l’annonce : ${dh(ANNONCE.prix)}, soit ${dh(14500)} par m²</span></p>
      ${note('plain', '<strong>Calculé sur des prix affichés, pas sur des prix de vente.</strong>')}
      <div><h3 style="margin-top:0">Corrections appliquées</h3>${facts([['Surface', '100 m² pour une médiane de 98 m² : −\u00a00,5\u00a0%'], ['Étage', '4e étage avec ascenseur : +\u00a01,5\u00a0%'], ['État', 'Bon état : aucune correction']])}</div>
      <p class="small">Règles version 1 · ${e.n} comparables gardés avec l’estimation · calcul du lun. 28 déc. 2026 à 10:35. Relue plus tard, l’estimation reste identique, même si une annonce comparable est retirée.</p></section>`;
  const comps = `<section class="card"><div class="pad" style="padding-bottom:8px"><h2 style="margin:0 0 4px">Annonces comparables <span class="small">(${e.n})</span></h2><p class="small">Appartements à vendre, une annonce par bien, publiées ou mises à jour depuis 12 mois au plus, dans ${e.zone}. Pour une annonce d’un autre annonceur, Atlas ne montre que le quartier, la surface et le prix au m².</p></div>
      ${table(['Quartier', '#Surface', '#Prix au m²', 'Annonceur'], e.comps.map(([q, s, p, who]) => [q, s + ' m²', dh(p), who ? `${who}` : '<span class="small">Autre annonceur</span>']), 'Annonces comparables')}</section>`;
  const pdfBtn = preview || ro ? '' : `<div class="actions">${btn('Aperçu de l’avis de valeur en PDF', 'pdf', { v: st, k: 'marine', icon: 'file-pdf' })}</div>`;
  return `<div class="split split--even"><div class="stackv">${form}${comps}</div><div class="stackv">${result}${pitch}${pdfBtn}</div></div>`;
}

function ownerPrice() {
  return ownerShell(header({ eyebrow: 'Mes annonces', before: 'Appartement 2 pièces,', accent: 'Iberia', desc: 'Réf. P-0418 · 880 000 DH · 64 m² · Publiée le 3 déc. 2026' })
    + `<section class="card pad stackv"><h2 style="margin:0">Repère de prix</h2><p>Dans le quartier Iberia, les appartements de 2 pièces sont affichés entre <strong>${dh(790000)}</strong> et <strong>${dh(940000)}</strong>.</p>
      <p class="small">Repère calculé sur des prix affichés, pas sur des prix de vente.</p></section>`
    + note('plain', 'L’estimation détaillée, l’avis de valeur en PDF et l’argumentaire rédigé par l’IA sont réservés aux agences. Votre repère de prix ne change pas.'));
}

const PORTAL_TEXTS = [
  { p: 'Mubawab', lang: 'fr', title: 'Appartement 3 pièces de 100 m² à Malabata, 4e étage', desc: 'Appartement de 100 m² au 4e étage avec ascenseur, à Malabata. Trois pièces, deux chambres, salon, cuisine équipée, une salle de bain. Bon état. Prix : 1 450 000 DH.' },
  { p: 'Mubawab', lang: 'ar', title: 'شقة من 3 غرف، 100 متر مربع، مالاباطا، الطابق الرابع', desc: 'شقة مساحتها 100 متر مربع في الطابق الرابع مع مصعد، بحي مالاباطا. ثلاث غرف، غرفتا نوم، صالون، مطبخ مجهز وحمام. حالة جيدة. الثمن: 1 450 000 درهم.' },
  { p: 'Avito', lang: 'fr', title: 'Malabata : appartement 100 m², 2 chambres, ascenseur', desc: 'À vendre à Malabata, appartement de 100 m² au 4e étage. Deux chambres, salon, cuisine équipée. Bon état, ascenseur. 1 450 000 DH.' },
  { p: 'Avito', lang: 'ar', title: 'مالاباطا: شقة 100 متر مربع، غرفتان، مصعد', desc: 'للبيع بمالاباطا، شقة 100 متر مربع في الطابق الرابع. غرفتا نوم، صالون ومطبخ مجهز. حالة جيدة، مصعد. 1 450 000 درهم.' },
];
S.texts8 = {};
function textsTab() {
  if (!S.ag.syndication.on || S.state === 'eteint') return note('plain', `<strong>${offLine('syndication')}</strong> Aucun texte n’est proposé.`);
  const ro = readOnly();
  const orig = `<div><h4>Texte de l’annonce</h4><p class="strong">Bel appart Malabata 3P</p><p>Appartement 100 m2, 4eme etage, 2 chambres salon cuisine equipee, bon etat, ascenseur. Prix 1450000 dh.</p></div>`;
  return note('plain', 'Atlas propose un titre et une description par portail, en français et en arabe, à côté de votre texte. Rien n’est appliqué sans clic : l’annonce ne change qu’après « Appliquer ». L’arabe de cette maquette est à relire par un locuteur natif.')
    + PORTAL_TEXTS.map((t, i) => { const done = S.texts8[i]; return `<section class="card pad stackv"><div class="row row--between"><h2 style="margin:0">${t.p} · ${t.lang === 'ar' ? 'arabe' : 'français'}</h2>${done ? badge(done === 'ok' ? 'Appliqué' : 'Écarté', done === 'ok' ? 'success' : '') : ''}</div>
      <div class="compare">${orig}<div class="ai" ${t.lang === 'ar' ? 'lang="ar" dir="rtl"' : ''}><h4>${aiTag('Proposition de l’IA')}</h4><p class="strong">${t.title}</p><p>${t.desc}</p></div></div>
      ${ro || done ? '' : `<div class="actions">${btn('Appliquer', 'applyText', { v: i, k: 'copper', sm: true, icon: 'check' })}${btn('Écarter', 'dropText', { v: i, sm: true })}</div>`}</section>`; }).join('');
}

VIEWS.annonce = () => {
  if (S.role === 'comptable') return shell(denied('Le comptable n’a accès ni aux estimations, ni aux alertes de diffusion.'));
  if (S.role === 'owner') return ownerPrice();
  if (S.role === 'agent2') return shell(`<div class="card empty">${ic('megaphone')}<h2>Annonce introuvable</h2><p>Elle n’existe pas ou a été supprimée.</p>${btn('Retour aux annonces', 'go', { v: 'alertes', k: 'marine' })}</div>`);
  const mineAlerts = openAlerts().filter((a) => a.ref === ANNONCE.ref);
  const head = header({ eyebrow: 'Annonces', back: 'alertes', before: 'Appartement 3 pièces,', accent: 'Malabata', desc: `Réf. ${ANNONCE.ref} · ${dh(ANNONCE.prix)} · ${ANNONCE.surface} m² · ${ANNONCE.etage} · Agent : ${ANNONCE.agent}`,
    extra: `<div class="row" style="margin-top:12px">${badge('Publiée', 'success')}<span class="small">Mubawab, Avito</span></div>` });
  const t = tabs('Fiche d’annonce', [['fiche', 'Fiche'], ['estimation', 'Estimation'], ['alertes', `Alertes${mineAlerts.length ? ` (${mineAlerts.length})` : ''}`], ['textes', 'Textes par portail']], S.atab, 'atab');
  const body = S.atab === 'estimation' ? estimationPanel(S.state)
    : S.atab === 'alertes' ? (S.state === 'eteint' || !S.ag.syndication.on ? note('plain', `<strong>${offLine('syndication')}</strong>`) : mineAlerts.length ? `<section class="card">${alertList(mineAlerts)}</section><p class="small">Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même.</p>` : empty('check', 'Aucune alerte de diffusion', 'Cette annonce passe les contrôles de Mubawab et d’Avito.'))
    : textsTab();
  return shell(head + t + body);
};

VIEWS.alertes = () => {
  if (S.role === 'comptable') return shell(denied('Le comptable n’a accès ni aux annonces, ni aux alertes de diffusion.'));
  const list = openAlerts(), off = S.state === 'eteint' || !S.ag.syndication.on;
  const head = header({ eyebrow: 'Immobilier', before: 'Annonces', accent: '', desc: 'Vos annonces, leur diffusion vers les portails et ce qu’il faut corriger avant le prochain flux.', actions: readOnly() ? '' : btn('Nouvelle annonce', 'out', { k: 'marine', icon: 'plus' }) });
  const t = tabs('Annonces', [['toutes', 'Toutes les annonces'], ['alertes', `Alertes de diffusion${list.length ? ` (${list.length})` : ''}`]], 'alertes', 'annTab');
  if (S.state === 'chargement') return shell(head + t + skeleton(4));
  if (off) return shell(head + t + note('plain', `<strong>${offLine('syndication')}</strong> Les annonces ne sont plus contrôlées et les flux ne sont plus surveillés.`, isAdmin() ? btn('Ouvrir Agents IA', 'go', { v: 'agents', sm: true }) : ''));
  const feeds = `<section class="card pad" aria-labelledby="feeds-t"><h2 id="feeds-t">Dernière lecture des flux</h2>${facts([['Mubawab', 'lun. 28 déc. 2026 à 08:12'], ['Avito', S.alertDone[2] || S.state === 'vide' ? 'lun. 28 déc. 2026 à 07:55' : 'sam. 26 déc. 2026 à 09:40 · ' + badge('Plus de 48 heures', 'error')]])}
      <p class="small" style="margin-top:10px">Atlas sait quand un portail a lu votre flux, rien de plus : ce que le portail en a fait se vérifie sur le portail.</p></section>`;
  const scope = isBoss() || readOnly() ? '' : `<p class="small">Vous voyez les alertes de vos annonces. Le manager et l’administrateur voient celles de toute l’agence.</p>`;
  const body = list.length ? `<section class="card" aria-label="Alertes de diffusion">${alertList(list)}</section><p class="small">Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même : chaque action demande votre clic.</p>`
    : `<div class="card empty">${ic('check')}<h2>Aucune alerte de diffusion</h2><p>Chaque annonce publiée passe les contrôles de Mubawab et d’Avito, et les deux flux ont été lus depuis moins de 48 heures.</p></div>`;
  return shell(head + t + feeds + scope + body);
};

Object.assign(act, {
  atab: (v) => { if (v === 'fiche') return act.out(); S.atab = v; render(); },
  annTab: (v) => { if (v === 'toutes') act.out(); },
  estimate: () => { const s = $('#e-surf'); if (!s.value) { S.state = 'surface'; render(); $('#e-surf')?.focus(); return; } if (['surface', 'insuffisant'].includes(S.state)) S.state = 'normal'; render(); toast('Estimation calculée. Ses comparables et la version des règles sont gardés.'); },
  pdf: (st) => {
    const e = EST[estKey(st)], byAi = S.ag.valuation.ai && !['ecarte', 'sansia'].includes(st);
    dialog('Avis de valeur en PDF', `<div class="pdf"><header><b>${AGENCY}</b><span>Avis de valeur · 28 déc. 2026</span></header>
      <h3>Appartement 3 pièces, Malabata</h3><div>100 m² · 4e étage · Bon état · Tanger</div>
      <table><tr><th>Fourchette basse</th><th>Médiane</th><th>Fourchette haute</th><th>Prix au m²</th></tr><tr><td>${dh(e.low)}</td><td><b>${dh(e.mid)}</b></td><td>${dh(e.high)}</td><td>${dh(e.m2)}</td></tr></table>
      <div>${byAi ? PITCH_AI : pitchPlain(e)}</div>
      <table><tr><th>Quartier</th><th>Surface</th><th>Prix au m²</th></tr>${e.comps.slice(0, 5).map(([q, s, p]) => `<tr><td>${q}</td><td>${s} m²</td><td>${dh(p)}</td></tr>`).join('')}</table>
      <small>Calculé sur des prix affichés, pas sur des prix de vente. Fiabilité ${e.rel[0]} : ${e.rel[2]}. Règles version 1. ${AGENCY}, Tanger.</small></div>
      <p class="hint">Le PDF reprend le logo et les couleurs de ${AGENCY}. Il ne cite aucun autre annonceur : ni nom, ni référence, ni lien.</p>`, 'Télécharger le PDF', () => { toast('Maquette : aucun fichier n’est produit.'); }, { cancel: 'Fermer' });
  },
  fixAlert: (id) => { const a = ALERTS.find((x) => x.id === +id); if (a.ref === ANNONCE.ref && S.screen !== 'annonce') return go('annonce', 'normal', { atab: 'alertes' }); dialog(a.fix, `<p>${a.text}</p><p>Ce bouton ouvre l’annonce sur le champ à corriger. L’alerte se ferme d’elle-même au contrôle suivant, quand la cause a disparu.</p>`, 'Marquer comme corrigée', () => { S.alertDone[a.id] = 'fixed'; toast('Alerte fermée : la cause a disparu au contrôle suivant.'); }); },
  unpublish: (id) => { const a = ALERTS.find((x) => x.id === +id); dialog('Dépublier cette annonce ?', `<p><strong>${a.ann}</strong> (${a.ref}) sera retirée du prochain flux vers Mubawab et Avito. Vous pourrez la republier.</p>`, 'Dépublier', () => { S.alertDone[a.id] = 'unpublished'; toast('Annonce dépubliée par ' + me() + '. Elle sort du prochain flux.'); }, { k: 'danger', cancel: 'Laisser publiée' }); },
  ignoreAlert: (id) => { const a = ALERTS.find((x) => x.id === +id); dialog('Ignorer cette alerte ?', `<p>${a.text}</p>${field('ig-why', 'Motif', '<textarea id="ig-why" name="why" rows="3" maxlength="300"></textarea>', 'Le motif est gardé avec l’alerte, avec votre nom.')}`, 'Ignorer l’alerte', (f) => { if (!String(f.get('why')).trim()) return fail('ig-why', 'Indiquez un motif pour ignorer cette alerte.'); S.alertDone[a.id] = 'ignored'; toast('Alerte ignorée. Le motif est gardé.'); }); },
  applyText: (i) => { S.texts8[i] = 'ok'; render(); toast('Texte appliqué à l’annonce pour ce portail.'); },
  dropText: (i) => { S.texts8[i] = 'no'; render(); toast('Proposition écartée. L’annonce ne change pas.'); },
});
