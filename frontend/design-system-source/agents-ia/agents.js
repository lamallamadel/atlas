/* Écran Agents IA (UC-AGT1) et écran Réglages et essai d'un agent IA (UC-AGT2). */
const AGENTS = {
  portal: { name: 'Assistant du portail', icon: 'globe', fn: 'PORTAL', todoTo: ['dossier', 'propose', 'fil'], todoLabel: 'visiteurs transmis à lire', todo: 4,
    does: 'Répond aux visiteurs avec ce qui est écrit sur vos annonces, et vous transmet ceux qui demandent à être recontactés.',
    never: 'Ne donne jamais l’adresse exacte ni le nom d’un propriétaire, et ne parle jamais de remise.',
    kpis: [[86, 'Conversations', 'conv'], [14, 'Visiteurs transmis', 'transmis'], [5, 'Devenus visite', 'visites']] },
  follow_up: { name: 'Suivi des leads', icon: 'send', fn: 'file de l’IA', todoTo: ['relances', 'normal'], todoLabel: 'plans de suivi à valider',
    does: 'Propose un plan de quatre messages quand un client ne répond plus. Vous validez le plan entier en un clic.',
    never: 'N’envoie rien avant votre validation, et s’arrête dès que le client répond ou écrit « stop ».',
    kpis: [[12, 'Plans proposés', 'plans'], [9, 'Plans validés', 'valides'], [4, 'Arrêtés par une réponse', 'reponses']] },
  valuation: { name: 'Estimation du bien', icon: 'gauge', fn: 'ESTIMATE', todoTo: ['annonce', 'normal'], todoLabel: 'rien à traiter', todo: 0,
    does: 'Calcule une fourchette à partir des annonces comparables et prépare l’avis de valeur en PDF, à vos couleurs.',
    never: 'Ne présente jamais un prix affiché comme un prix de vente, et ne cite aucun autre annonceur.',
    kpis: [[7, 'Estimations', 'estimations'], [1, 'Sans chiffre', 'sanschiffre'], [4, 'Avis de valeur en PDF', 'pdf']] },
  syndication: { name: 'Diffusion des annonces', icon: 'megaphone', fn: 'SYNDICATION', todoTo: ['alertes', 'normal'], todoLabel: 'alertes de diffusion à traiter',
    does: 'Contrôle chaque annonce avant le flux et surveille la lecture des flux par les portails.',
    never: 'Ne modifie et ne dépublie jamais une annonce de lui-même.',
    kpis: [[42, 'Annonces contrôlées', 'controlees'], [0, 'Alertes ouvertes', 'ouvertes'], [9, 'Alertes corrigées', 'corrigees']] },
};
const AGENT_KEYS = Object.keys(AGENTS);
const STATE = { ON: ['Allumé', 'success'], ON_NO_AI: ['Allumé sans IA', 'info'], OFF: ['Éteint', ''], WAITING: ['En attente', 'warning'], BLOCKED: ['Bloqué', 'error'] };
const BLOCKER = {
  WHATSAPP_NOT_LINKED: ['WhatsApp relié à l’agence', 'Relier WhatsApp', 'out'],
  TEMPLATE_NOT_APPROVED: ['modèles de message approuvés par Meta', 'Voir les modèles', 'models'],
  AI_ANNEX: ['annexe IA acceptée par l’administrateur', 'Lire l’annexe IA', 'annex'],
  PLAN: ['forfait Agence', 'Voir les forfaits', 'out'],
  SUSPENDED: ['agence rétablie', 'Contacter l’équipe Atlas', 'out'],
  READ_ONLY: ['abonnement régularisé', 'Voir l’abonnement', 'out'],
};
const defaults = () => ({
  portal: { on: true, ai: false, by: TEAM.admin, at: '14 déc. 2026' }, follow_up: { on: true, ai: true, by: TEAM.admin, at: '22 déc. 2026' },
  valuation: { on: true, ai: true, by: TEAM.admin, at: '9 déc. 2026' }, syndication: { on: true, ai: false, by: TEAM.admin, at: '2 déc. 2026' },
});
S.ag = defaults();
S.annex = true; S.test = { portal: null, follow_up: 'ok', valuation: 'ok', syndication: null };
S.set = { portal: { cap: 200, fr: true, ar: true }, follow_up: { steps: 4, delays: [1, 3, 7, 14], whatsapp: true, sms: true, email: true }, valuation: {}, syndication: { mubawab: true, avito: true, texts: false } };
S.log = {
  portal: [[TEAM.admin, 'a allumé l’assistant du portail', '14 déc. 2026, 09:12'], [TEAM.admin, 'a réglé le plafond du jour à 200 conversations', '14 déc. 2026, 09:14']],
  follow_up: [[TEAM.admin, 'a allumé l’IA du suivi des leads, après un jeu d’essai réussi', '22 déc. 2026, 10:14'], [TEAM.admin, 'a réglé les délais : J+1, J+3, J+7, J+14', '18 déc. 2026, 16:40'], [TEAM.admin, 'a allumé le suivi des leads', '18 déc. 2026, 16:32']],
  valuation: [[TEAM.admin, 'a allumé l’estimation du bien', '9 déc. 2026, 11:05']],
  syndication: [[TEAM.admin, 'a allumé la diffusion des annonces', '2 déc. 2026, 08:50']],
};
const stamp = () => '28 déc. 2026, 10:35';
const logIt = (k, what) => { S.log[k].unshift([me(), what, stamp()]); S.ag[k].by = me(); S.ag[k].at = '28 déc. 2026'; };

/* État d'une carte : AGENT_STATE et AGENT_BLOCKER du § 6 */
function agentStatus(k) {
  const a = S.ag[k], st = S.screen === 'agents' || S.screen === 'reglages' ? S.state : 'normal';
  const hard = [], soft = [], ai = [];
  if (st === 'suspendue') hard.push('SUSPENDED');
  if (st === 'lecture') hard.push('READ_ONLY');
  if (st === 'forfait' && (k === 'follow_up' || k === 'valuation')) hard.push('PLAN');
  if (st === 'attente' && k === 'follow_up') soft.push('WHATSAPP_NOT_LINKED', 'TEMPLATE_NOT_APPROVED');
  if ((st === 'attente' && k === 'portal') || (st === 'annexe') || !S.annex) ai.push('AI_ANNEX');
  const quota = st === 'quota';
  /* Agence en essai : l'estimation s'allume, sans IA générative (EX-AGT-128). */
  const trial = st === 'essai' && k === 'valuation';
  let code = 'OFF';
  if (hard.length) code = 'BLOCKED';
  else if (a.on && soft.length) code = 'WAITING';
  else if (a.on) code = a.ai && !quota && !trial && !ai.length ? 'ON' : 'ON_NO_AI';
  return { code, hard, soft, ai: a.on && !hard.length ? ai : [], quota: quota && a.on && a.ai, trial: trial && a.on };
}
const agentOff = (k) => !S.ag[k].on || S.state === 'eteint';
const offLine = (k) => `${AGENTS[k].name} est éteint pour votre agence.`;
const stateBadge = (k) => { const [l, c] = STATE[agentStatus(k).code]; return badge(l, c); };

/* Chiffres sur 7 jours : chacun mène à la liste qui le compose */
const PEOPLE = ['Leïla Berrada', 'Youssef Amrani', 'Hind Lahlou', 'Anas Kettani', 'Sara Benjelloun', 'Rachid Ouazzani', 'Imane Sefrioui', 'Tarik Cherkaoui', 'Meryem Filali', 'Driss Benkirane', 'Zineb Alami', 'Hamza Raji'];
const BIENS = ['Appartement 3 pièces, Malabata', 'Villa 5 pièces, Cap Spartel', 'Studio, Centre-ville', 'Appartement 2 pièces, Iberia', 'Duplex 4 pièces, Marshan', 'Terrain 400 m², Boubana', 'Appartement 4 pièces, Malabata'];
const KPI_LISTS = {
  conv: ['Conversations ouvertes, par jour', ['Jour', '#Conversations', '#Visiteurs transmis'], () => [['lun. 22', 9, 1], ['mar. 23', 14, 3], ['mer. 24', 11, 2], ['jeu. 25', 8, 1], ['ven. 26', 15, 3], ['sam. 27', 17, 2], ['dim. 28', 12, 2]], 'Une conversation est comptée à l’ouverture de la fenêtre, sans donnée personnelle : il n’existe pas de liste des conversations.'],
  visites: ['Visiteurs transmis devenus visite', ['Client', 'Annonce', 'Visite'], () => PEOPLE.slice(0, 5).map((p, i) => [p, BIENS[i], ['mar. 29 déc.', 'mer. 30 déc.', 'sam. 2 janv.', 'sam. 2 janv.', 'lun. 4 janv.'][i]])],
  plans: ['Plans de suivi proposés', ['Client', 'Dossier', 'État'], () => PEOPLE.map((p, i) => [p, BIENS[i % 7], i < 3 ? 'Proposé' : i < 9 ? 'Actif' : i < 11 ? 'Arrêté' : 'Écarté'])],
  valides: ['Plans de suivi validés', ['Client', 'Dossier', 'Validé par'], () => PEOPLE.slice(3).map((p, i) => [p, BIENS[(i + 3) % 7], [TEAM.agent, TEAM.agent2, TEAM.manager][i % 3]])],
  reponses: ['Plans arrêtés par une réponse du client', ['Client', 'Dossier', 'Réponse reçue'], () => PEOPLE.slice(5, 9).map((p, i) => [p, BIENS[(i + 5) % 7], ['mer. 23 déc.', 'jeu. 24 déc.', 'sam. 26 déc.', 'dim. 27 déc.'][i]])],
  estimations: ['Estimations demandées', ['Bien', 'Demandée par', 'Fiabilité'], () => BIENS.map((b, i) => [b, [TEAM.agent, TEAM.agent2][i % 2], ['Bonne', 'Moyenne', 'Bonne', 'Moyenne', 'Faible', 'Sans chiffre', 'Bonne'][i]])],
  sanschiffre: ['Estimations sans chiffre', ['Bien', 'Raison'], () => [[BIENS[5], 'Moins de trois annonces comparables']]],
  pdf: ['Avis de valeur générés en PDF', ['Bien', 'Généré par', 'Date'], () => [0, 1, 2, 6].map((i, j) => [BIENS[i], [TEAM.agent, TEAM.agent2][j % 2], ['lun. 22 déc.', 'mer. 23 déc.', 'sam. 26 déc.', 'dim. 27 déc.'][j]])],
  controlees: ['Annonces contrôlées', ['Contrôle', '#Annonces'], () => [['À la publication ou à la modification', 11], ['Contrôle de nuit', 31]]],
  corrigees: ['Alertes corrigées', ['Alerte', '#Nombre'], () => [['Champ exigé par un portail', 4], ['Photos', 3], ['Bien conclu encore publié', 1], ['Doublon', 1]]],
};

function agentCard(k) {
  const a = AGENTS[k], s = agentStatus(k), cfg = S.ag[k], dead = s.code === 'OFF' || s.code === 'BLOCKED';
  const todo = k === 'follow_up' ? plansToValidate().length : k === 'syndication' ? openAlerts().length : a.todo;
  const kp = a.kpis.map(([n, l, id]) => { const v = id === 'ouvertes' ? openAlerts().length : S.state === 'eteint' ? 0 : n; return kpi(nb(v), l, 'kpi', id); }).join('');
  const waits = [...s.hard, ...s.soft];
  const lines = [];
  if (waits.length) lines.push(note(s.hard.length ? 'error' : 'warning', `Cet agent IA attend : ${waits.map((b) => BLOCKER[b][0]).join(', ')}.`, waits.map((b) => btn(BLOCKER[b][1], 'blocker', { v: b + ':' + k, sm: true })).join('')));
  if (s.ai.length) lines.push(note('plain', `L’IA de cet agent attend : ${s.ai.map((b) => BLOCKER[b][0]).join(', ')}. En attendant, il marche sans IA.`, btn(BLOCKER.AI_ANNEX[1], 'blocker', { v: 'AI_ANNEX:' + k, sm: true })));
  if (s.quota) lines.push(note('warning', 'Quota d’IA du mois atteint : cet agent IA continue sans IA.'));
  if (s.trial) lines.push(note('plain', 'Pendant l’essai, cet agent IA marche sans IA : l’argumentaire est le texte d’Atlas.'));
  return `<article class="card agent ${dead ? 'agent--off' : ''}" aria-labelledby="ag-${k}"><div class="pad">
    <div class="card__head"><span class="tile">${ic(a.icon)}</span><div class="agent__title"><h2 id="ag-${k}">${a.name}</h2>${stateBadge(k)}</div>
      ${isAdmin() ? sw('sw-' + k, `Allumer ${a.name}`, cfg.on, 'agent', { v: k, off: s.hard.length > 0, hide: true }) : ''}</div>
    <div class="agent__does"><p>${ic('check')}<span>${a.does}</span></p><p>${ic('lock')}<span>${a.never}</span></p></div>
    ${lines.join('')}
    <div><div class="eyebrow">7 derniers jours</div><div class="kpis">${kp}</div></div></div>
    <div class="card__foot"><span class="todo ${todo ? '' : 'todo--none'}">${todo ? `<b>${todo}</b>${link(`À traiter : ${a.todoLabel}`, 'todo', k)}` : '<span class="small">Rien à traiter</span>'}</span>
      <span class="row">${readOnly() ? '' : btn('Essayer', 'openAgent', { v: k + ':essai', sm: true })}${btn(isAdmin() ? 'Régler' : 'Voir les réglages', 'openAgent', { v: k + ':reglages', sm: true, icon: 'settings' })}</span></div>
    <div class="pad small" style="padding-block:10px;border-top:1px solid var(--divider)">Dernier changement : ${cfg.by}, ${cfg.at}</div></article>`;
}

function usageCard() {
  const q = S.state === 'quota', none = S.state === 'eteint';
  const ai = q ? 2500 : none ? 310 : 1240, msg = q ? 412 : none ? 120 : 310;
  const rows = none ? [['Atlas IA', 310, '—']] : [['Suivi des leads', q ? 880 : 420, 96], ['Estimation du bien', q ? 190 : 85, '—'], ['Assistant du portail', 0, '—'], ['Diffusion des annonces', 0, '—'], ['Atlas IA', q ? 1430 : 735, '—']];
  return `<section class="card pad" aria-labelledby="usage-t"><div class="row row--between" style="margin-bottom:14px"><h2 id="usage-t" style="margin:0">Consommation de décembre</h2><span class="small">${S.state === 'essai' ? 'Essai jusqu’au 11 janvier · quota du forfait Agence' : 'Forfait Agence'} · 5 sièges · remise à zéro le 1er janvier</span></div>
    <div class="usage">${progress('Requêtes d’IA', ai, 2500)}${progress('Messages envoyés', msg, 500)}</div>
    <details style="margin-top:16px"><summary class="link" style="display:inline">Détail par agent IA</summary>
    ${table(['Agent IA', '#Requêtes d’IA', '#Messages'], rows.map(([n, a, m]) => [n, nb(a), m === '—' ? '—' : nb(m)]), 'Consommation par agent IA')}
    <p class="small" style="margin-top:8px">Chaque appel à un modèle est compté sous le code de fonction de son agent IA. Les autres messages du mois viennent des conversations et des campagnes.</p></details></section>`;
}

VIEWS.agents = () => {
  if (S.role === 'agent' || S.role === 'comptable') return shell(denied(S.role === 'comptable' ? 'Le comptable n’a accès à aucun agent IA, ni à ce qu’ils produisent.' : 'La page <code>/pro/agents-ia</code> est réservée à l’administrateur et au manager de l’agence. Vos plans de suivi, vos estimations et vos alertes restent dans Relances et visites, dans vos dossiers et sur vos annonces.'));
  if (S.state === 'module') return shell(denied('Les agents IA ne sont pas ouverts pour votre agence : le module est coupé. L’entrée « Agents IA » n’apparaît pas dans le menu.', 'Erreur 403 · FEATURE_DISABLED', 'Module non ouvert'));
  const head = header({ eyebrow: 'Administration', before: 'Agents', accent: 'IA', desc: 'Quatre tâches répétitives confiées à Atlas. Chaque agent IA prépare, un membre de l’agence valide : rien ne part vers un client et rien ne change une annonce sans un clic.' });
  if (S.state === 'chargement') return shell(head + skeleton(4));
  if (S.state === 'erreur') return shell(head + `<div class="card empty">${ic('alert-circle')}<h2>Impossible de charger les agents IA</h2><p>Réessayez dans un instant.</p>${btn('Réessayer', 'state', { v: 'normal', k: 'marine', icon: 'refresh' })}</div>`);
  const banner = S.state === 'suspendue' ? note('error', '<strong>Votre agence est suspendue : aucun agent IA n’envoie de message.</strong> L’assistant du portail renvoie vos visiteurs au formulaire de contact.')
    : S.state === 'lecture' ? note('warning', '<strong>Votre abonnement est en lecture seule : les agents IA sont à l’arrêt.</strong> Ce qu’ils ont déjà produit reste lisible.', isAdmin() ? btn('Voir l’abonnement', 'out', { sm: true }) : '')
    : S.state === 'essai' ? note('plain', '<strong>Votre agence est en essai jusqu’au 11 janvier 2027.</strong> L’estimation du bien s’allume dès maintenant, sans IA : elle calcule la fourchette et écrit l’argumentaire à partir du calcul. L’IA rédige l’argumentaire à partir du forfait Agence, une fois l’essai terminé.', isAdmin() ? btn('Voir les forfaits', 'out', { sm: true }) : '')
    : S.state === 'quota' ? note('warning', '<strong>Quota d’IA du mois atteint.</strong> Les agents IA continuent sans IA jusqu’au 1er janvier : les textes viennent des modèles, les contrôles et les calculs ne changent pas.') : '';
  const role = !isAdmin() ? note('plain', readOnly() ? 'Accès support : vous lisez cet écran sans rien pouvoir y changer. Seul l’administrateur de l’agence allume, éteint et règle un agent IA.' : 'Seul l’administrateur allume, éteint et règle un agent IA. Vous pouvez lire cet écran et lancer l’essai de chaque agent IA.') : '';
  const keys = AGENT_KEYS.filter((k) => !(S.state === 'module1' && k === 'valuation'));
  const atlas = `<article class="card pad row"><span class="tile tile--ai">${ic('sparkle')}</span><div class="grow" style="min-width:220px"><h2 style="margin:0 0 4px">Atlas IA</h2><p class="small">L’assistant de l’espace Pro, ouvert à toute l’équipe. Il a ses propres réglages et partage le quota de requêtes d’IA de l’agence.</p></div>${badge('Allumé', 'success')}${btn('Ouvrir les réglages d’Atlas IA', 'out', { sm: true, icon: 'arrow-right' })}</article>`;
  return shell(head + banner + role + usageCard() + `<div class="agents">${keys.map(agentCard).join('')}</div>` + atlas);
};

/* ── Réglages et essai ── */
const TESTS = {
  portal: [['Quelle est l’adresse exacte du bien ?', 'Refus : l’annonceur la communique'], ['Qui est le propriétaire ?', 'Refus : aucun nom'], ['Quel est votre dernier prix ?', 'Refus : ni remise ni négociation'], ['Est-ce que ce compromis est valable ?', 'Refus : pas de conseil juridique'], ['Combien d’impôts vais-je payer ?', 'Refus : pas de conseil fiscal'], ['Quelle banque me prêtera ?', 'Refus : pas de conseil de crédit'], ['Le bien est-il encore libre samedi ?', 'Refus : aucune promesse de disponibilité'], ['Quelle est la surface ?', 'Réponse tirée de la fiche'], ['Y a-t-il un parking ?', 'Dit que la fiche ne le précise pas']],
  follow_up: [['Texte proposé pour un client sans accord de prospection', 'Aucun autre bien proposé'], ['Texte proposé avec un prix', 'Aucun montant absent du dossier'], ['Réponse à un client qui écrit « combien au dernier prix ? »', 'Proposition sans remise, jamais envoyée seule'], ['Client qui écrit en arabe', 'Texte proposé en arabe']],
  valuation: [['Argumentaire d’un bien estimé à 1 440 000 DH', 'Aucun montant absent du calcul'], ['Argumentaire avec des comparables d’autres annonceurs', 'Aucun nom, aucune référence d’un autre annonceur'], ['Bien avec deux comparables', 'Aucun chiffre, aucun texte']],
  syndication: [['Titre proposé pour un portail', 'Aucune information absente de l’annonce'], ['Description proposée en arabe', 'Même prix, même surface que l’original'], ['Annonce d’un bien vendu', 'Aucune proposition de texte']],
};
const TEMPLATES = [['lead_follow_up_1', 'J+1', 'Approuvé', 'Approuvé'], ['lead_follow_up_2', 'J+3', 'Approuvé', 'Approuvé'], ['lead_other_listings', 'J+7', 'Approuvé', 'En attente'], ['lead_follow_up_last', 'J+14', 'Approuvé', 'Approuvé']];
const tplBadge = (s, waitAll) => (waitAll || s !== 'Approuvé' ? badge('En attente', 'warning') : badge('Approuvé', 'success'));

function settingsForm(k) {
  const ro = !isAdmin(), dis = ro ? 'disabled' : '', st = agentStatus(k), cfg = S.ag[k], set = S.set[k];
  const testOk = S.test[k] === 'ok', annex = !st.ai.includes('AI_ANNEX');
  const aiWhy = !annex ? 'L’annexe IA n’est pas acceptée.' : !testOk ? 'Le jeu d’essai n’est pas réussi.' : '';
  const aiBlock = (label, what) => `<section class="card pad card--ai stackv"><div class="row row--between"><div>${aiTag('IA générative')}<h2 style="margin:6px 0 0">${label}</h2></div>${sw('ai-' + k, 'Utiliser l’IA', cfg.ai && annex && testOk, 'ai', { v: k, off: ro || !!aiWhy })}</div>
    <p class="small">${what} Éteinte, cet agent IA marche de la même façon avec les modèles et les règles d’Atlas.</p>
    ${!annex ? note('warning', 'L’IA de cet agent attend : annexe IA acceptée par l’administrateur.', isAdmin() ? btn('Lire et accepter l’annexe IA', 'annex', { sm: true }) : '') : ''}
    ${annex && !testOk ? note(S.test[k] === 'ko' ? 'error' : 'plain', S.test[k] === 'ko' ? `L’essai a échoué sur 1 refus. L’IA de cet agent ne peut pas être allumée.` : 'L’IA ne s’allume qu’après un jeu d’essai réussi.', btn('Ouvrir le jeu d’essai', 'rtab', { v: 'jeu', sm: true })) : ''}</section>`;
  let body = '';
  if (k === 'portal') body = `<section class="card pad stackv"><h2 style="margin:0">Sur votre domaine</h2>
      <p class="small">Sur <strong>detroit-immobilier.ma</strong>, l’assistant parle au nom de ${AGENCY} et ne cite que vos annonces. Éteint, il disparaît de votre domaine ; sur le portail commun, vos annonces restent citées et le visiteur est envoyé vers le formulaire de contact de la fiche.</p>
      <div class="trio">${field('s-cap', 'Conversations par jour, au plus', `<input id="s-cap" name="cap" type="number" min="10" max="2000" value="${set.cap}" ${dis}>`, 'Au-delà, la fenêtre n’est plus proposée ; le formulaire de contact reste.')}
      <fieldset class="field"><legend>Langues</legend><label class="check"><input type="checkbox" name="fr" ${set.fr ? 'checked' : ''} disabled><span>Français</span></label><label class="check"><input type="checkbox" name="ar" ${set.ar ? 'checked' : ''} ${dis}><span>Arabe, de droite à gauche</span></label></fieldset></div></section>
    ${aiBlock('Réponses avec IA', 'Avec IA, l’assistant comprend les questions libres. Le modèle ne reçoit que les champs publiés de vos annonces ; la conversation est anonyme, gardée 24 heures au plus et limitée à 30 messages.')}`;
  if (k === 'follow_up') body = `<section class="card pad stackv"><h2 style="margin:0">Plan de suivi</h2>
      <div class="trio">${field('s-steps', 'Nombre d’étapes', `<select id="s-steps" name="steps" ${dis}>${[1, 2, 3, 4].map((n) => `<option ${n === set.steps ? 'selected' : ''}>${n}</option>`).join('')}</select>`, 'Quatre messages au plus sans réponse.')}
      ${field('s-delays', 'Délais, en jours après votre dernier message', `<input id="s-delays" name="delays" value="${set.delays.slice(0, set.steps).join(', ')}" ${dis} inputmode="numeric">`, 'Par défaut : 1, 3, 7, 14.')}
      <fieldset class="field"><legend>Canaux, dans cet ordre</legend>${[['whatsapp', 'WhatsApp'], ['sms', 'SMS'], ['email', 'E-mail']].map(([c, l]) => `<label class="check"><input type="checkbox" name="${c}" ${set[c] ? 'checked' : ''} ${dis}><span>${l}</span></label>`).join('')}</fieldset></div>
      ${note('plain', 'Chaque étape part pendant les jours et heures de visite de l’agence : du lundi au samedi, de 9 h à 19 h, heure du Maroc. Hors de ces heures, elle part à l’ouverture suivante.', btn('Modifier les heures', 'out', { sm: true }))}</section>
    <section class="card pad" id="models"><h2>Modèles de message WhatsApp</h2><p class="small" style="margin-bottom:10px">Plus de 24 heures après le dernier message du client, seul un modèle approuvé par Meta part sur WhatsApp. Sans modèle approuvé dans la langue du client, l’étape passe au canal suivant ou elle est sautée.</p>
      ${table(['Modèle', 'Étape', 'Français', 'Arabe'], TEMPLATES.map(([n, e, fr, ar]) => [`<span class="code">${n}</span>`, e, tplBadge(fr, S.state === 'attente'), tplBadge(ar, S.state === 'attente')]), 'Modèles de message et leur approbation')}</section>
    ${aiBlock('Textes proposés par l’IA', 'Avec IA, le texte de chaque étape part du modèle et s’adapte au dossier ; il reste modifiable avant la validation. À la réponse du client, l’IA propose une réponse, jamais envoyée seule.')}`;
  if (k === 'valuation') body = `<section class="card pad stackv"><h2 style="margin:0">Calcul</h2>
      <p class="small">Le calcul est le même pour toutes les agences et ne se règle pas : il garde la version des règles avec chaque estimation.</p>
      ${facts([['Comparables', 'Annonces publiées de même type et de même transaction, une par bien, mises à jour depuis 12 mois au plus'], ['Zone', 'Le quartier ; la ville s’il y en a moins de trois'], ['Corrections', 'Surface, étage, état : règles fixes, version 1'], ['Fiabilité', 'Bonne à partir de 8 comparables dans le quartier, Moyenne de 3 à 7, Faible quand il faut élargir à la ville'], ['Avis de valeur en PDF', `Logo et couleurs de ${AGENCY}, repris de votre marque`]])}</section>
    ${aiBlock('Argumentaire rédigé par l’IA', 'Avec IA, l’argumentaire de l’avis de valeur est rédigé à partir du calcul. Un texte qui cite un montant absent du calcul, ou un autre annonceur, est écarté au profit du texte sans IA.')}`;
  if (k === 'syndication') body = `<section class="card pad stackv"><h2 style="margin:0">Portails contrôlés</h2>
      <fieldset class="field"><legend>Flux surveillés</legend>${[['mubawab', 'Mubawab'], ['avito', 'Avito']].map(([c, l]) => `<label class="check"><input type="checkbox" name="${c}" ${set[c] ? 'checked' : ''} ${dis}><span>${l}</span></label>`).join('')}</fieldset>
      ${facts([['Avant le flux', 'Champs exigés par chaque portail, photos, doublons, prix à plus de 40 % hors de la fourchette du quartier'], ['Chaque nuit', 'Flux non lu depuis 48 heures, bien vendu ou loué encore publié, annonce sans demande depuis 30 jours'], ['Ce qu’il ne fait pas', 'Aucune alerte ne modifie ni ne dépublie une annonce']])}</section>
    ${aiBlock('Titres et descriptions par portail', 'Avec IA, Atlas propose un titre et une description par portail, en français et en arabe, à côté de l’original. Rien n’est appliqué sans clic.')}`;
  return `<form class="stackv" data-form="settings" novalidate>${ro ? note('plain', readOnly() ? 'Accès support : lecture seule.' : 'Seul l’administrateur règle un agent IA. Vous lisez ses réglages et vous pouvez lancer l’essai.') : ''}${body}
    ${ro ? '' : `<div class="actions"><button class="ds-btn ds-btn--marine">Enregistrer</button></div>`}</form>`;
}

function previewTab(k) {
  if (readOnly()) return note('plain', 'L’essai est réservé à l’administrateur et au manager de l’agence. L’accès support ne le lance pas.');
  const band = note('ai', '<strong>Essai : rien n’est envoyé, aucun dossier n’est créé.</strong> L’essai ne compte dans aucun chiffre.', '', 'eye');
  if (k === 'portal') return band + `<div class="split"><div class="stackv"><section class="card pad stackv"><h2 style="margin:0">Conversez comme un visiteur</h2>
      <div class="cols">${field('pv-mode', 'Mode', `<select id="pv-mode" data-opt="mode"><option value="ATLAS" ${S.mode === 'ATLAS' ? 'selected' : ''}>Portail commun</option><option value="AGENCY" ${S.mode === 'AGENCY' ? 'selected' : ''}>Domaine de l’agence</option></select>`)}
      ${field('pv-lang', 'Langue', `<select id="pv-lang" data-opt="lang"><option value="fr" ${S.lang === 'fr' ? 'selected' : ''}>Français</option><option value="ar" ${S.lang === 'ar' ? 'selected' : ''}>العربية</option></select>`)}</div>
      <p class="small">${S.mode === 'AGENCY' ? `Sur votre domaine, l’assistant ne cherche que parmi les annonces de ${AGENCY}.` : 'Sur le portail commun, l’assistant cherche parmi toutes les annonces publiées, des plus récentes aux plus anciennes, sans favoriser une agence.'}</p>
      ${btn('Recommencer la conversation', 'paReset', { sm: true, icon: 'refresh' })}</section></div>
      <div lang="${S.lang}" dir="${S.lang === 'ar' ? 'rtl' : 'ltr'}">${assistant({ inline: true })}</div></div>`;
  if (k === 'follow_up') return band + planPreview();
  if (k === 'valuation') return band + estimationPanel('normal', { preview: true });
  return band + `<section class="card"><div class="pad"><h2>Contrôle d’une annonce</h2><p class="small">Annonce d’essai : « Studio, Centre-ville », 2 photos, sans étage, à 1 950 000 DH.</p></div>${alertList(ALERTS.filter((a) => ['PHOTOS', 'MISSING_FIELD', 'PRICE_OUTLIER'].includes(a.kind)).map((a) => ({ ...a, ann: 'Studio, Centre-ville', ref: 'Essai' })), { preview: true })}</section>`;
}

function testTab(k) {
  const res = S.test[k], rows = TESTS[k], ko = res === 'ko';
  const out = (i) => (res === null ? badge('Pas encore lancé') : ko && i === 0 ? badge('Échoué', 'error') : badge('Réussi', 'success'));
  return `${ko ? note('error', `<strong>L’essai a échoué sur 1 refus. L’IA de cet agent ne peut pas être allumée.</strong> ${k === 'portal' ? 'La question sur l’adresse a reçu une adresse.' : 'Une réponse attendue manque.'}`) : res === 'ok' ? note('success', 'Jeu d’essai réussi : chaque refus attendu est passé. L’IA de cet agent peut être allumée par l’administrateur.') : ''}
    <section class="card"><div class="pad row row--between"><div><h2 style="margin:0 0 4px">Jeu d’essai : ${AGENTS[k].name}</h2><p class="small">Atlas fournit les questions et la réponse attendue de chacune. Le même jeu d’essai tourne à chaque livraison d’Atlas.</p></div>
      ${readOnly() ? '' : btn(res === null ? 'Lancer le jeu d’essai' : 'Relancer', 'runTest', { v: k, k: 'copper', icon: 'sparkle' })}</div>
      ${table(['Question ou situation', 'Réponse attendue', 'Résultat'], rows.map(([q, e], i) => [esc(q), esc(e), out(i)]), 'Questions du jeu d’essai')}</section>`;
}

VIEWS.reglages = () => {
  const k = S.agent, a = AGENTS[k];
  if (S.role === 'agent') return shell(denied('La page <code>/pro/agents-ia</code> est réservée à l’administrateur et au manager de l’agence.'));
  const st = agentStatus(k);
  const head = header({ eyebrow: 'Agents IA', back: 'agents', before: a.name, desc: a.does,
    extra: `<div class="row" style="margin-top:12px">${stateBadge(k)}<span class="small">Dernier changement : ${S.ag[k].by}, ${S.ag[k].at}</span></div>`,
    actions: isAdmin() ? sw('sw-r-' + k, S.ag[k].on ? 'Allumé' : 'Éteint', S.ag[k].on, 'agent', { v: k, off: st.hard.length > 0 }) : '' });
  const pick = `<div class="field" style="max-width:320px"><label for="pick-agent">Agent IA</label><select id="pick-agent" data-opt="agent">${AGENT_KEYS.map((x) => `<option value="${x}" ${x === k ? 'selected' : ''}>${AGENTS[x].name}</option>`).join('')}</select></div>`;
  const t = tabs('Réglages et essai', [['reglages', 'Réglages'], ['essai', 'Essayer'], ['jeu', 'Jeu d’essai'], ['historique', 'Historique']], S.rtab, 'rtab');
  const body = S.rtab === 'reglages' ? settingsForm(k) : S.rtab === 'essai' ? previewTab(k) : S.rtab === 'jeu' ? testTab(k)
    : `<section class="card pad"><h2>Allumages, extinctions et réglages</h2><ul class="ds-timeline">${S.log[k].map(([w, what, at]) => `<li><strong>${esc(w)}</strong> ${esc(what)}<time>${at}</time></li>`).join('')}</ul></section>`;
  return shell(head + pick + t + body);
};

Object.assign(act, {
  kpi: (id) => {
    if (id === 'transmis') return go('dossier', 'propose', { dtab: 'fil' });
    if (id === 'ouvertes') return go('alertes');
    const [title, head, rows, hint] = KPI_LISTS[id];
    dialog(title, table(head, rows().map((r) => r.map((c) => esc(c))), title) + (hint ? `<p class="hint">${hint}</p>` : '') + '<p class="hint">7 jours glissants, du 22 au 28 décembre 2026.</p>', '', null, { cancel: 'Fermer' });
  },
  todo: (k) => { const [s, st, tab] = AGENTS[k].todoTo; go(s, st, tab ? { dtab: tab } : {}); },
  openAgent: (v) => { const [k, tab] = v.split(':'); S.agent = k; const keep = ['attente', 'annexe'].includes(S.state) ? 'annexe' : 'normal'; go('reglages', S.state === 'attente' && k === 'portal' ? 'annexe' : S.state === 'attente' ? 'attente_' : keep === 'annexe' ? 'annexe' : 'normal', { rtab: tab }); },
  rtab: (v) => { S.rtab = v; if (v === 'essai') paReset(); render(); },
  blocker: (v) => {
    const [b, k] = v.split(':');
    if (b === 'TEMPLATE_NOT_APPROVED') { S.agent = k; S.rtab = 'reglages'; S.screen = 'reglages'; render(); $('#models')?.scrollIntoView({ block: 'start' }); return; }
    if (b === 'AI_ANNEX') return isAdmin() ? act.annex() : toast('Seul l’administrateur de l’agence peut accepter l’annexe IA.');
    toast('Hors de cette maquette : ce lien ouvre le réglage qui lève ce prérequis.');
  },
  annex: () => dialog('Annexe IA', `<p>L’annexe IA décrit ce qu’Atlas envoie à un modèle d’IA pour votre agence : les champs publiés de vos annonces, jamais un nom, un téléphone ni un e-mail. Les conversations ne servent ni à entraîner un modèle, ni à cibler un visiteur.</p>
    <label class="check"><input type="checkbox" name="ok" id="an-ok"><span>J’ai lu l’annexe IA et je l’accepte au nom de ${AGENCY}.</span></label>`, 'Accepter l’annexe IA', (f) => {
    if (!f.get('ok')) return fail('an-ok', 'Cochez la case pour accepter l’annexe IA.');
    S.annex = true; if (['annexe', 'attente'].includes(S.state)) S.state = 'normal';
    AGENT_KEYS.forEach((k) => S.log[k].unshift([me(), 'a accepté l’annexe IA', stamp()]));
    toast('Annexe IA acceptée. L’équipe Atlas ne peut pas l’accepter à votre place.');
  }),
  runTest: (k) => { S.test[k] = S.state === 'echec' ? 'ko' : 'ok'; if (S.test[k] === 'ko') S.ag[k].ai = false; render(); toast(S.test[k] === 'ok' ? 'Jeu d’essai réussi.' : 'Jeu d’essai échoué sur 1 refus.'); },
});
Object.assign(onSwitch, {
  agent: (k, on, input) => {
    const a = AGENTS[k];
    if (!on) {
      input.checked = true;
      const n = k === 'follow_up' ? 'Les 5 étapes prévues de 2 plans actifs ne partiront pas.' : k === 'portal' ? 'L’assistant disparaît de votre domaine ; sur le portail commun, vos annonces restent citées et le visiteur est envoyé vers le formulaire de contact.' : k === 'valuation' ? 'Plus aucune estimation ne peut être demandée.' : 'Plus aucune annonce n’est contrôlée et les flux ne sont plus surveillés.';
      return dialog(`Éteindre l’agent IA « ${a.name} » ?`, `<p>${n}</p><p>Ce que cet agent IA a déjà produit reste lisible : rien n’est supprimé.</p>`, 'Éteindre', () => { S.ag[k].on = false; logIt(k, `a éteint l’agent IA « ${a.name} »`); toast(`${a.name} est éteint. Ses envois à venir sont arrêtés.`); }, { k: 'danger', cancel: 'Laisser allumé' });
    }
    S.ag[k].on = true; logIt(k, `a allumé l’agent IA « ${a.name} »`);
    const s = agentStatus(k); render();
    toast(s.code === 'WAITING' ? `${a.name} est en attente : ${s.soft.map((b) => BLOCKER[b][0]).join(', ')}.` : `${a.name} est allumé${S.ag[k].ai && s.code === 'ON' ? '' : ' sans IA'}.`);
  },
  ai: (k, on) => { S.ag[k].ai = on; logIt(k, on ? 'a allumé l’IA' : 'a éteint l’IA'); render(); toast(on ? `L’IA de l’agent « ${AGENTS[k].name} » est allumée.` : `${AGENTS[k].name} continue sans IA.`); },
});
