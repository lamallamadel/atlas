/* Relances et visites, dossier (fil et onglet IA) : passage de main (UC-AGT3) et plan de suivi (UC-AGT4). */
S.plans = [
  { id: 1, client: 'Leïla Berrada', dossier: 'Achat · Appartement 3 pièces, Malabata', agent: TEAM.agent, silent: '2 jours', status: 'PROPOSED' },
  { id: 2, client: 'Youssef Amrani', dossier: 'Location · Studio, Centre-ville', agent: TEAM.agent, silent: '3 jours', status: 'PROPOSED' },
  { id: 3, client: 'Hind Lahlou', dossier: 'Achat · Villa 5 pièces, Cap Spartel', agent: TEAM.agent2, silent: '2 jours', status: 'PROPOSED' },
];
const mine = (p) => isBoss() || readOnly() || p.agent === me();
function plansToValidate() {
  if (!S.ag.follow_up.on || (S.screen === 'relances' && ['vide', 'eteint'].includes(S.state))) return [];
  return S.plans.filter((p) => (p.status === 'PROPOSED' || (p.status === 'AWAIT' && isBoss())) && mine(p));
}
const CHANNEL = { whatsapp: ['whatsapp', 'WhatsApp'], sms: ['sms', 'SMS'], email: ['mail', 'E-mail'] };
const STEPS = [
  { pos: 1, d: 1, when: 'mar. 29 déc.', ch: 'whatsapp', cat: 'FOLLOW_UP', tpl: 'lead_follow_up_1', text: 'Bonjour Leïla, je reviens vers vous au sujet de l’appartement de Malabata. Souhaitez-vous que je vous propose un créneau de visite cette semaine ? Salma, Détroit Immobilier' },
  { pos: 2, d: 3, when: 'jeu. 31 déc.', ch: 'whatsapp', cat: 'FOLLOW_UP', tpl: 'lead_follow_up_2', text: 'Bonjour Leïla, avez-vous eu le temps de regarder la fiche de l’appartement de Malabata ? Je réponds à vos questions quand vous voulez.' },
  { pos: 3, d: 7, when: 'lun. 4 janv.', ch: 'whatsapp', cat: 'OTHER_LISTINGS', tpl: 'lead_other_listings', text: 'Bonjour Leïla, deux autres appartements de 3 pièces viennent d’être publiés à Malabata, dans votre budget. Voulez-vous que je vous les envoie ?' },
  { pos: 4, d: 14, when: 'lun. 11 janv.', ch: 'email', cat: 'FOLLOW_UP', tpl: 'lead_follow_up_last', text: 'Bonjour Leïla, je ne vous écrirai plus à ce sujet sans nouvelle de votre part. Vous pouvez me répondre ici à tout moment.' },
];
S.texts = STEPS.map((s) => s.text);
const STOPS = {
  reponse: ['REPLY', 'Plan arrêté : le client a répondu le mer. 30 déc. à 14:12.'],
  stop: ['OPT_OUT', 'Le client a demandé l’arrêt des messages.'],
  visite: ['VISIT', 'Plan arrêté : une visite est prise le sam. 2 janv. à 11 h 00.'],
  membre: ['MANUAL', `Plan arrêté par ${TEAM.manager} le mer. 30 déc. à 16:05.`],
  etape: ['STAGE_CHANGED', 'Plan arrêté : le dossier a changé d’étape le mer. 30 déc.'],
  clos: ['CLOSED', 'Plan arrêté : le dossier est clos.'],
  bloque: ['ORG_BLOCKED', 'Plan arrêté : votre agence est suspendue.'],
};
Object.assign(SCREENS.dossier.states, { etape: 'Arrêté : étape changée', clos: 'Arrêté : dossier clos', bloque: 'Arrêté : agence suspendue' });

/* État de chaque étape selon l'état choisi dans la barre */
function planModel() {
  const st = S.state, off = st === 'eteint' || !S.ag.follow_up.on;
  const stopped = STOPS[st];
  let status = st === 'propose' || st === 'modele' || st === 'prospection' ? 'PROPOSED' : st === 'manager' ? 'AWAIT' : st === 'quota' ? 'PAUSED' : st === 'termine' ? 'DONE' : stopped ? 'STOPPED' : 'ACTIVE';
  const plan = S.plans[0];
  if (st === 'propose' && plan.status !== 'PROPOSED') status = plan.status === 'DISMISSED' ? 'DISMISSED' : plan.status === 'AWAIT' ? 'AWAIT' : 'ACTIVE';
  const steps = STEPS.filter((s) => !(st === 'prospection' && s.cat === 'OTHER_LISTINGS')).map((s, i) => {
    let state = 'PLANNED', line = '';
    if (status === 'DONE') state = 'SENT';
    else if (status === 'STOPPED') state = i < (st === 'stop' ? 2 : 1) ? 'SENT' : 'CANCELLED';
    else if (['ACTIVE', 'PAUSED'].includes(status) && st !== 'propose' && i === 0) state = 'SENT';
    if (st === 'retenu' && i === 1) { state = 'POSTPONED'; line = 'WhatsApp a retenu ce message. Nouvel essai le ven. 1er janv. à 9 h 00.'; }
    if (st === 'modele' && s.pos === 3) line = 'Modèle en attente d’approbation par Meta : cette étape partira par SMS ou sera sautée.';
    if (off && state === 'PLANNED') state = 'CANCELLED';
    return { ...s, i, state, line };
  });
  return { status, steps, off, stopped };
}
const PLAN_BADGE = { PROPOSED: ['Proposé', 'warning'], AWAIT: ['Validé, attend le manager', 'warning'], ACTIVE: ['Actif', 'success'], PAUSED: ['En pause', 'warning'], STOPPED: ['Arrêté', ''], DONE: ['Terminé', ''], DISMISSED: ['Écarté', ''] };
const STEP_BADGE = { PLANNED: ['Prévue', 'info'], SENT: ['Envoyée', 'success'], POSTPONED: ['Reportée', 'warning'], SKIPPED: ['Sautée', ''], CANCELLED: ['Non envoyée', ''] };

function stepRow(s, { edit, ai }) {
  const [ci, cl] = CHANNEL[s.ch], [bl, bk] = STEP_BADGE[s.state];
  const sent = s.state === 'SENT' ? `Envoyée le ${s.when} à 9 h 02` : `${s.when}<br>à 9 h 00`;
  const canEdit = edit && ['PLANNED', 'POSTPONED'].includes(s.state);
  return `<div class="step ${s.state === 'CANCELLED' ? 'step--skipped' : ''}"><div class="step__when"><b>J+${s.d}</b><span>${sent}</span></div><div>
    <div class="step__meta">${badge(bl, bk)}<span>${ic(ci)}${cl}${s.line && /SMS/.test(s.line) ? ', sinon SMS' : ''}</span><span>Accord : ${s.cat === 'OTHER_LISTINGS' ? 'prospection' : 'suivi de la demande'}</span><span>Modèle <span class="code">${s.tpl}</span></span>${s.cat === 'OTHER_LISTINGS' ? '<span>Propose d’autres biens</span>' : ''}</div>
    <label class="sr" for="st-${s.pos}">Texte de l’étape J+${s.d}</label><textarea id="st-${s.pos}" data-step="${s.i}" ${canEdit ? '' : 'readonly'}>${esc(S.texts[s.pos - 1])}</textarea>
    ${ai && canEdit ? `<p class="small" style="margin-top:6px">${aiTag('Texte proposé par l’IA à partir du modèle')}</p>` : ''}
    ${s.line ? `<div style="margin-top:8px">${note('warning', s.line + (s.state === 'POSTPONED' ? ' Premier report sur deux : un message retenu ne compte pas dans les quatre ; après deux reports, l’étape est sautée.' : ''))}</div>` : ''}</div></div>`;
}

function planCard() {
  const m = planModel(), st = S.state, [bl, bk] = PLAN_BADGE[m.status], ro = readOnly() || m.off;
  const ai = S.ag.follow_up.ai && !m.off;
  const stage = (s) => (s.state === 'SENT' ? 'done' : s.state === 'CANCELLED' ? 'skipped' : s.state === 'POSTPONED' || (m.status !== 'PROPOSED' && s.i === m.steps.findIndex((x) => x.state !== 'SENT')) ? 'current' : 'upcoming');
  const top = [];
  if (m.off) top.push(note('plain', `<strong>${offLine('follow_up')}</strong> Ce plan reste lisible ; plus aucune étape ne part.`));
  if (m.stopped) top.push(note(st === 'stop' ? 'error' : 'plain', `<strong>${m.stopped[1]}</strong>${st === 'stop' ? ' Reçu le mer. 30 déc. à 14:12 : « stop ». Tous les plans de ce contact dans votre agence sont arrêtés et son accord WhatsApp est retiré, avec sa trace.' : ' Plus aucune étape ne part.'}`, st === 'stop' ? btn('Voir les accords du contact', 'out', { sm: true }) : ''));
  if (m.status === 'PAUSED') top.push(note('warning', '<strong>Quota de messages du mois atteint : le plan est en pause.</strong> Il reprend le 1er janvier, sans nouvelle validation.', isAdmin() ? btn('Voir la consommation', 'go', { v: 'agents:quota', sm: true }) : ''));
  if (m.status === 'AWAIT') top.push(note('warning', `Validé par ${TEAM.agent} le lun. 28 déc. Votre agence exige la validation du manager : aucun message ne part avant.`, isBoss() ? btn('Valider l’envoi', 'managerOk', { k: 'copper', sm: true }) : ''));
  if (m.status === 'DONE') top.push(note('plain', 'Plan terminé : quatre messages envoyés, sans réponse. Atlas n’en enverra pas d’autre.'));
  if (m.status === 'DISMISSED') top.push(note('plain', `Plan écarté par ${me()}. Rien n’est parti.`));
  if (st === 'prospection') top.push(note('plain', 'Proposer d’autres biens demande l’accord du client pour la prospection. Le plan compte donc trois étapes.', btn('Voir les accords du contact', 'out', { sm: true })));
  if (m.status === 'ACTIVE' && !m.off) top.push(`<p class="small">Tant qu’une étape de ce plan est partie depuis moins de 7 jours, ce contact est écarté des relances de campagne.</p>`);
  const actions = ro ? '' : m.status === 'PROPOSED' ? btn('Valider le plan', 'validate', { v: 1, k: 'copper', icon: 'check' }) + btn('Écarter', 'dismiss', { v: 1 })
    : ['ACTIVE', 'PAUSED', 'AWAIT'].includes(m.status) ? btn('Enregistrer les textes', 'saveTexts') + btn('Arrêter le plan', 'stopPlan', { k: 'danger' }) : '';
  return `<section class="card ${m.status === 'PROPOSED' ? 'card--ai' : ''}" aria-labelledby="plan-t"><div class="pad stackv">
    <div class="row row--between"><div><h2 id="plan-t" style="margin:0 0 6px">Plan de suivi</h2>${badge(bl, bk)}</div><div class="actions">${actions}</div></div>
    <p class="small">Leïla Berrada n’a pas répondu à votre message du sam. 26 déc. Langue : français. Accords : suivi de la demande${st === 'prospection' ? '' : ', prospection'} ; WhatsApp, SMS et e-mail.</p>
    ${top.join('')}
    <ol class="ds-stages" aria-label="Étapes du plan">${m.steps.map((s) => `<li data-s="${stage(s)}">J+${s.d} · ${s.when}</li>`).join('')}</ol>
    <div>${m.steps.map((s) => stepRow(s, { edit: !ro && ['PROPOSED', 'ACTIVE', 'PAUSED', 'AWAIT'].includes(m.status), ai })).join('')}</div>
    <p class="small">${m.status === 'PROPOSED' ? 'Rien ne part avant la validation du plan entier. ' : ''}Chaque message part pendant les heures d’ouverture de l’agence, du lundi au samedi de 9 h à 19 h ; une étape qui tombe un jour de fermeture part à l’ouverture suivante. Quatre messages au plus sans réponse.</p></div></section>`;
}

function replyCard() {
  if (S.state !== 'reponse' || agentOff('follow_up')) return '';
  const sent = S.replySent;
  return `<section class="card card--ai pad stackv" aria-labelledby="rep-t"><div>${aiTag('Réponse proposée par l’IA')}<h2 id="rep-t" style="margin:6px 0 0">Leïla Berrada a répondu</h2></div>
    <div class="quote quote--visitor"><span class="small">WhatsApp · mer. 30 déc., 14:12</span><br>Bonjour, oui toujours intéressée. Est-ce possible de visiter samedi matin ?</div>
    <p class="small">Intention lue : la cliente veut visiter. Atlas ne répond jamais seul : ce texte part seulement si vous cliquez.</p>
    ${sent ? note('success', 'Réponse envoyée sur WhatsApp par ' + me() + '.') : `<div class="field"><label for="rep">Réponse proposée</label><textarea id="rep" rows="3" ${readOnly() ? 'readonly' : ''}>Bonjour Leïla, avec plaisir. Je peux vous proposer samedi 2 janvier à 10 h ou à 11 h 30. Quel créneau vous convient ?</textarea></div>
    ${readOnly() ? '' : `<div class="actions">${btn('Envoyer sur WhatsApp', 'sendReply', { k: 'copper', icon: 'whatsapp' })}${btn('Écarter', 'dropReply')}</div>`}`}</section>`;
}

/* Passage de main : texte reconstruit par le serveur (EX-AGT-037, 038) */
function handoff({ owner = false } = {}) {
  const who = owner ? 'Karim Zniber' : 'Leïla Berrada', ann = owner ? 'Appartement 2 pièces, Iberia' : 'Appartement 3 pièces, Malabata';
  return `<article class="card card--ai"><div class="pad stackv"><div class="row row--between"><div><span class="ai-tag">${ic('globe')}Assistant du portail</span><h2 style="margin:6px 0 0">Visiteur transmis</h2></div><span class="small">jeu. 24 déc. 2026, 21:42</span></div>
    <p><strong>${who}</strong> cherche à acheter un appartement à Tanger et demande à être recontacté${owner ? '' : 'e'} au sujet de l’annonce « ${ann} ».</p>
    <div class="cols"><div><h3 style="margin-top:0">Critères de sa recherche</h3>${facts([['Transaction', 'Achat'], ['Ville', 'Tanger'], ['Budget maximum', owner ? '900 000 DH' : '1 500 000 DH'], ['Pièces', owner ? '2' : '3']])}</div>
    <div><h3 style="margin-top:0">Coordonnées et accord</h3>${facts([['Téléphone', owner ? '06 61 •• •• 27' : '06 12 •• •• 48'], ['E-mail', '—'], ['Accord', `Suivi de la demande, recueilli le 24 déc. à 21:42. Texte d’accord version 2, qui nomme ${owner ? 'le particulier qui publie cette annonce' : AGENCY}.`]])}</div></div>
    <div><h3 style="margin-top:0">Échanges sur cette annonce</h3><div class="exchange">
      <div><span>Choix du visiteur</span><span>Le prix</span></div><div><span>Assistant</span><span>Prix affiché sur la fiche : ${owner ? '880 000' : '1 450 000'} DH.</span></div>
      <div><span>Choix du visiteur</span><span>L’adresse exacte</span></div><div><span>Assistant</span><span>Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite.</span></div>
      <div><span>${badge('Texte saisi par le visiteur')}</span><span class="quote quote--visitor">Est-ce que le parking est compris ? Je peux visiter samedi matin.</span></div></div></div>
    <p class="small">Ce dossier ne reçoit que les critères et les échanges sur cette annonce. Les autres annonces vues pendant la conversation n’y figurent pas.</p></div></article>`;
}

function filTab() {
  return `<ul class="ds-timeline">
    ${agentOff('follow_up') ? '' : `<li data-k="ai"><strong>Atlas propose un plan de suivi</strong> : pas de réponse depuis 2 jours. ${link('Ouvrir l’onglet IA', 'dtab', 'ia')}<time>lun. 28 déc. 2026, 08:00</time></li>`}
    <li><strong>${TEAM.agent}</strong> a envoyé un message WhatsApp : « Bonjour Leïla, merci pour votre demande. Quand puis-je vous appeler ? »<time>sam. 26 déc. 2026, 11:20</time></li>
    <li data-k="ai"><strong>Seconde demande sur la même annonce</strong>, ajoutée à ce dossier au lieu d’en créer un autre.<div class="exchange" style="margin-top:8px"><div><span>${badge('Texte saisi par le visiteur')}</span><span class="quote quote--visitor">Toujours intéressée, merci de me rappeler après 18 h.</span></div></div><time>ven. 25 déc. 2026, 18:05</time></li>
    <li data-k="ai" style="padding-bottom:0">${handoff()}</li></ul>`;
}

VIEWS.dossier = () => {
  if (S.role === 'comptable') return shell(denied('Le comptable n’a accès ni aux passages de main, ni aux plans de suivi.'));
  if (S.role === 'owner') return ownerShell(header({ eyebrow: 'Mon espace', before: 'Demandes', accent: 'reçues', desc: 'Les visiteurs qui ont demandé à être recontactés au sujet de vos annonces.' })
    + note('plain', 'Aucun agent IA ne tourne sur votre espace. Vous recevez seulement les visiteurs transmis sur vos annonces : pas de plan de suivi, pas de texte proposé par l’IA.') + handoff({ owner: true }));
  if (S.role === 'agent2') return shell(`<div class="card empty">${ic('folder')}<h2>Dossier introuvable</h2><p>Il n’existe pas, a été supprimé, ou il est attribué à un collègue.</p>${btn('Retour aux dossiers', 'out', { k: 'marine' })}</div>`);
  const head = header({ eyebrow: 'Dossiers', back: 'plan', before: 'Leïla', accent: 'Berrada', desc: `Achat · Appartement 3 pièces, Malabata · Réf. ATL-2041 · Agent : ${TEAM.agent}`,
    actions: btn('Appeler', 'out', { icon: 'phone' }) + btn('WhatsApp', 'out', { icon: 'whatsapp', k: 'marine' }) });
  const t = tabs('Dossier', [['fil', 'Fil'], ['ia', 'IA'], ['infos', 'Informations'], ['docs', 'Documents']], S.dtab, 'dtab');
  return shell(head + t + (S.dtab === 'fil' ? filTab() : replyCard() + planCard()));
};

/* Aperçu du plan dans l'écran de réglages : suit le nombre d'étapes et les délais réglés */
function planPreview() {
  const set = S.set.follow_up, ai = S.ag.follow_up.ai;
  const order = ['whatsapp', 'sms', 'email'].filter((c) => set[c]);
  const steps = set.delays.slice(0, set.steps).map((d, i) => ({ ...STEPS[Math.min(i, 3)], d, i, pos: i + 1, state: 'PLANNED', line: '', when: `J+${d}`, ch: i === set.steps - 1 && set.steps > 1 && set.email ? 'email' : order[0] || 'email' }));
  return `<section class="card pad stackv"><div><h2 style="margin:0 0 4px">Plan qui serait proposé</h2><p class="small">Dossier d’essai, avec vos réglages : ${set.steps} étape${set.steps > 1 ? 's' : ''}, délais ${set.delays.slice(0, set.steps).map((d) => 'J+' + d).join(', ')}. ${ai ? 'Textes proposés par l’IA à partir des modèles.' : 'Textes des modèles, sans IA.'}</p></div>
    <ol class="ds-stages" aria-label="Étapes du plan d’essai">${steps.map((s) => `<li data-s="upcoming">J+${s.d}</li>`).join('')}</ol>
    <div>${steps.map((s) => stepRow({ ...s, when: 'À l’ouverture' }, { edit: false, ai: false })).join('')}</div></section>`;
}

VIEWS.relances = () => {
  if (S.role === 'comptable') return shell(denied('Le comptable n’a accès ni aux relances, ni aux plans de suivi.'));
  const boss = isBoss(), off = S.state === 'eteint' || !S.ag.follow_up.on, list = plansToValidate();
  const head = header({ eyebrow: 'Activité', before: 'Relances et', accent: 'visites', desc: 'Votre liste du jour : les clients à appeler, les tâches, les réponses à traiter et les rendez-vous de la semaine.' });
  const seg = boss ? tabs('Clients affichés', [['mine', 'Mes clients'], ['all', 'Toute l’agence']], 'all', 'out') : '';
  const row = (p) => `<div class="plan-row"><div class="row" style="flex-wrap:nowrap">${av(p.client)}<div class="grow"><div class="name">${p.client}</div><div class="small">${p.dossier}${boss ? ` · ${p.agent}` : ''}</div></div></div>
      <div class="small">${p.status === 'AWAIT' ? `${badge('Attend le manager', 'warning')} Validé par ${p.agent}` : `Sans réponse depuis ${p.silent}<br>4 messages : J+1 et J+3 par WhatsApp, J+7 par WhatsApp, J+14 par e-mail`}</div>
      <div class="actions">${p.status === 'AWAIT' ? btn('Valider l’envoi', 'managerOk', { v: p.id, k: 'copper', sm: true }) : btn('Valider le plan', 'validate', { v: p.id, k: 'copper', sm: true, icon: 'check' })}${btn('Voir et modifier', 'openPlan', { v: p.id, sm: true })}${p.status === 'AWAIT' ? '' : btn('Écarter', 'dismiss', { v: p.id, sm: true })}</div></div>`;
  const plans = off ? `<section class="card"><div class="pad stackv">${note('plain', `<strong>${offLine('follow_up')}</strong> La file de l’IA propose de nouveau un brouillon de relance par client, comme avant.`, isAdmin() ? btn('Ouvrir Agents IA', 'go', { v: 'agents', sm: true }) : '')}<h2 style="margin:0">Brouillons de relance <span class="small">(2)</span></h2></div>
      ${['Leïla Berrada', 'Youssef Amrani'].map((c) => `<div class="plan-row"><div class="row" style="flex-wrap:nowrap">${av(c)}<div class="grow"><div class="name">${c}</div><div class="small">Brouillon proposé par l’IA, un seul message</div></div></div><div class="small">Sans réponse depuis 2 jours</div><div class="actions">${btn('Relire et envoyer', 'out', { sm: true })}</div></div>`).join('')}</section>`
    : `<section class="card card--ai" aria-labelledby="pl-t"><div class="pad" style="padding-bottom:6px"><div class="row row--between"><div>${aiTag('Proposés par le suivi des leads')}<h2 id="pl-t" style="margin:6px 0 0">Plans de suivi à valider <span class="small">(${list.length})</span></h2></div></div>
      ${S.state === 'manager' ? `<p class="small" style="margin-top:8px">Votre agence exige la validation du manager : un plan validé par un agent attend ce second accord avant le premier envoi.</p>` : ''}</div>
      ${list.length ? list.map(row).join('') : `<div class="empty" style="padding:32px 24px">${ic('check')}<h2 style="font-size:18px">Aucun plan de suivi à valider</h2><p>Atlas propose un plan quand un client n’a pas répondu à votre dernier message.</p></div>`}</section>`;
  const calls = `<section class="card"><div class="pad" style="padding-bottom:6px"><h2 style="margin:0">Clients à rappeler</h2></div>
    ${[['Anas Kettani', 'Achat · Duplex 4 pièces, Marshan', 'Rappel promis aujourd’hui'], ['Sara Benjelloun', 'Location · Appartement 2 pièces, Iberia', 'A demandé un autre créneau']].filter((_, i) => boss || i === 0).map(([c, d, w]) => `<div class="plan-row"><div class="row" style="flex-wrap:nowrap">${av(c)}<div class="grow"><div class="name">${c}</div><div class="small">${d}</div></div></div><div class="small">${w}</div><div class="actions">${btn('C’est fait', 'out', { sm: true })}${btn('Répondu', 'out', { sm: true })}</div></div>`).join('')}</section>`;
  return shell(head + seg + plans + calls);
};

Object.assign(act, {
  dtab: (v) => { if (v === 'infos' || v === 'docs') return act.out(); S.dtab = v; render(); },
  openPlan: (id) => { if (+id !== 1) return toast('Dans la maquette, seul le dossier de Leïla Berrada est détaillé.'); go('dossier', S.state === 'manager' ? 'propose' : 'propose', { dtab: 'ia' }); },
  validate: (id) => {
    const p = S.plans.find((x) => x.id === +id), needs = (S.state === 'manager' || p.needsManager) && !isBoss();
    p.status = needs ? 'AWAIT' : 'ACTIVE';
    if (S.screen === 'relances' && S.state === 'manager' && !isBoss()) p.status = 'AWAIT';
    render();
    toast(p.status === 'AWAIT' ? 'Plan validé. Le premier envoi attend la validation du manager.' : 'Plan validé : les messages partiront aux dates prévues, pendant les heures d’ouverture.');
  },
  managerOk: (id) => { const p = S.plans.find((x) => x.id === +(id || 1)); p.status = 'ACTIVE'; if (S.screen === 'dossier') S.state = 'actif'; render(); toast('Envoi validé : le plan est actif.'); },
  dismiss: (id) => dialog('Écarter ce plan de suivi ?', '<p>Rien ne partira. Atlas ne proposera pas d’autre plan pour ce dossier tant que le client n’a pas reçu de nouveau message de votre part.</p>', 'Écarter le plan', () => { S.plans.find((x) => x.id === +id).status = 'DISMISSED'; toast('Plan écarté. Rien n’est parti.'); }, { k: 'danger', cancel: 'Garder le plan' }),
  stopPlan: () => dialog('Arrêter le plan de suivi ?', '<p>Les étapes à venir ne partiront pas. La cause de l’arrêt est écrite dans le dossier, avec votre nom.</p>', 'Arrêter le plan', () => { STOPS.membre[1] = `Plan arrêté par ${me()} le lun. 28 déc. à 10:35.`; S.state = 'membre'; toast('Plan arrêté. Plus aucune étape ne part.'); }, { k: 'danger', cancel: 'Laisser le plan' }),
  saveTexts: () => { document.querySelectorAll('[data-step]').forEach((t) => { if (!t.readOnly) S.texts[STEPS[+t.dataset.step] ? planModel().steps[+t.dataset.step].pos - 1 : 0] = t.value; }); render(); toast('Textes enregistrés. Une étape déjà partie ne se modifie plus.'); },
  sendReply: () => { S.replySent = true; render(); toast('Réponse envoyée sur WhatsApp.'); },
  dropReply: () => { S.replySent = false; S.state = 'membre'; STOPS.membre[1] = 'Plan arrêté : le client a répondu le mer. 30 déc. à 14:12.'; render(); toast('Proposition écartée. Rien n’est parti.'); },
});
