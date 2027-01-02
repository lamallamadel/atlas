/* Console plateforme (UC-AGT7), notifications (§ 10) et plan des écrans. */
S.pf = { on: true, cap: 1500, budget: 4000, log: [['Équipe Atlas', 'a réglé le budget d’IA du mois à 4 000 DH', '1 déc. 2026, 09:00'], ['Équipe Atlas', 'a allumé l’assistant du portail commun', '30 déc. 2025, 18:20']] };
const ORGS = [['Détroit Immobilier', 22, 24, 86, 14, 0, 0], ['Tingis Habitat', 18, 17, 71, 10, 3, 38], ['Cap Nord Immo', 14, 12, 52, 7, 1, 0], ['Rif Patrimoine', 9, 10, 33, 6, 0, 21], ['Autres agences', 6, 7, 28, 4, 1, 12], ['Particuliers', 31, 30, 140, 17, 2, 0]];
const NEUTRAL_LIMIT = 20;

function moderation() {
  const rows = [['Appartement 2 pièces, Iberia', 'Particulier', 'Demande d’argent avant la visite', 'Venu de la conversation', 'lun. 28 déc., 10:12'],
    ['Appartement 2 pièces, Malabata', 'Tingis Habitat', 'Bien déjà vendu ou loué', 'Venu de la fiche', 'dim. 27 déc., 19:40'],
    ['Terrain 600 m², Gzenaya', 'Particulier', 'Annonce trompeuse', 'Venu de la conversation', 'sam. 26 déc., 08:05']];
  if (S.reported) rows.unshift([S.reported.title, S.reported.by, S.reported.why, S.reported.from, 'lun. 28 déc., 10:35']);
  return platformShell(header({ eyebrow: 'Plateforme', before: 'Annonces', accent: 'signalées', desc: 'La file des signalements du portail. Un signalement fait depuis l’assistant y arrive comme les autres, avec son origine.' })
    + `<section class="card">${table(['Annonce', 'Annonceur', 'Motif', 'Origine', 'Reçu', ''], rows.map(([a, by, why, from, at]) => [`<span class="name">${a}</span>`, by, why, badge(from, /conversation/.test(from) ? 'info' : ''), at, btn('Examiner', 'out', { sm: true })]), 'Annonces signalées')}</section>
    <p class="small">Le modérateur lit l’annonce signalée et son motif. Il ne lit ni la conversation du visiteur, ni les chiffres de l’assistant.</p>`);
}

VIEWS.plateforme = () => {
  if (S.role === 'admin') return shell(denied('La console de la plateforme est réservée à l’équipe Atlas. L’administrateur d’une agence règle ses agents IA dans <strong>Agents IA</strong> ; la mesure de neutralité entre agences ne lui est pas lisible.'));
  if (S.role === 'moderateur') return moderation();
  const st = S.state, on = S.pf.on && st !== 'eteint', over = st === 'budget', gap = st === 'ecart';
  const orgs = ORGS.map((o) => (gap && o[0] === 'Tingis Habitat' ? [o[0], 18, 41, 71, 24, 3, 38] : gap && o[0] === 'Particuliers' ? [o[0], 31, 14, 140, 8, 2, 0] : o));
  const head = header({ eyebrow: 'Plateforme', before: 'Assistant du', accent: 'portail', desc: 'L’assistant du portail commun parle au nom du portail et cherche parmi toutes les annonces publiées. Chaque agence garde son propre interrupteur, dans son espace.',
    extra: `<div class="row" style="margin-top:12px">${badge(on ? (over ? 'Allumé sans IA' : 'Allumé') : 'Éteint', on ? (over ? 'info' : 'success') : '')}<span class="small">Dernier changement : ${S.pf.log[0][0]}, ${S.pf.log[0][2]}</span></div>`,
    actions: sw('sw-pf', on ? 'Allumé' : 'Éteint', on, 'pf') });
  const banner = !on ? note('plain', '<strong>L’assistant du portail commun est éteint.</strong> La fenêtre n’est plus proposée sur le portail commun ; elle reste sur le domaine des agences qui l’ont allumée, et le formulaire de contact de chaque fiche ne change pas.')
    : over ? note('warning', '<strong>Budget d’IA du mois atteint : l’assistant du portail commun continue sans IA.</strong> Il répond avec les champs publiés des annonces, comme avant le lot 7. L’IA reprend le 1er janvier ou après un relèvement du budget.') : '';
  const spent = over ? 4000 : 2310;
  const settings = `<form class="card pad stackv" data-form="pf" novalidate><h2 style="margin:0">Réglages du portail commun</h2>
    <div class="cols">${field('pf-cap', 'Conversations par jour, au plus', `<input id="pf-cap" name="cap" type="number" min="100" max="20000" value="${S.pf.cap}">`, 'Au-delà, la fenêtre n’est plus proposée ; le formulaire de contact reste.')}
    ${field('pf-budget', 'Budget d’IA du mois, en DH', `<input id="pf-budget" name="budget" type="number" min="0" max="100000" value="${S.pf.budget}">`, 'Atteint, l’assistant continue sans IA.')}</div>
    ${progress('Budget d’IA de décembre, en DH', spent, S.pf.budget)}${progress('Conversations ouvertes aujourd’hui', on ? 412 : 0, S.pf.cap)}
    <div class="actions"><button class="ds-btn ds-btn--marine">Enregistrer</button></div></form>`;
  const kpis = `<section aria-labelledby="pf-k"><h2 id="pf-k">30 derniers jours</h2><div class="kpis kpis--fit">${kpi(nb(9840), 'Conversations ouvertes')}${kpi(nb(gap ? 620 : 598), 'Visiteurs transmis')}${kpi(nb(37), 'Échecs')}${kpi(dh(spent), 'Coût de l’IA')}${kpi((spent / (gap ? 620 : 598)).toFixed(2).replace('.', ',') + '\u00a0DH', 'Coût par visiteur transmis')}</div>
    <p class="small" style="margin-top:8px">Une conversation est comptée à l’ouverture de la fenêtre, sans donnée personnelle. Un échec est un passage de main refusé ou une réponse que le modèle n’a pas rendue.</p></section>`;
  const neutral = `<section class="card" aria-labelledby="pf-n"><div class="pad stackv" style="padding-bottom:8px"><div class="row row--between"><h2 id="pf-n" style="margin:0">Neutralité entre annonceurs</h2>${badge(gap ? 'Écart au-delà du seuil' : 'Dans le seuil', gap ? 'error' : 'success')}</div>
      <p class="small">Sur les mêmes recherches, la part des visiteurs transmis à chaque annonceur doit suivre sa part d’annonces. Seuil : ${NEUTRAL_LIMIT} points d’écart, sur 30 jours. Cette mesure n’est lue que par l’équipe Atlas.</p>
      ${gap ? note('error', '<strong>Tingis Habitat reçoit 41 % des visiteurs transmis pour 18 % des annonces : 23 points d’écart.</strong> Une entrée « À traiter » est ouverte. L’ordre de la recherche est à vérifier ; rien n’est corrigé de lui-même.', btn('Voir « À traiter »', 'go', { v: 'notifications:normal:superadmin', sm: true })) : ''}</div>
      ${table(['Annonceur', '#Part des annonces', '#Part des visiteurs transmis', '#Écart', ''], orgs.map(([n, a, v]) => [n, a + ' %', v + ' %', (v - a > 0 ? '+ ' : v - a < 0 ? '− ' : '') + Math.abs(v - a) + ' pts', Math.abs(v - a) > NEUTRAL_LIMIT ? badge('Au-delà du seuil', 'error') : '']), 'Neutralité par annonceur')}</section>`;
  const usage = `<section class="card" aria-labelledby="pf-u"><div class="pad" style="padding-bottom:8px"><h2 id="pf-u" style="margin:0 0 4px">Agences : volumes et coûts</h2><p class="small">L’équipe Atlas lit des volumes et des coûts, jamais le contenu d’une conversation, d’un dossier ou d’un plan. Elle n’allume pas l’agent IA d’une agence et n’accepte pas l’annexe IA à sa place : cette table ne porte aucun interrupteur. Le contenu ne se lit qu’en accès support, en lecture seule.</p></div>
      ${table(['Agence', 'Assistant sur son domaine', '#Conversations', '#Visiteurs transmis', '#Échecs', '#Coût de l’IA', ''], orgs.filter((o) => !/Autres|Particuliers/.test(o[0])).map(([n, , , c, tr, f, cost], i) => [n, badge(['Allumé sans IA', 'Allumé', 'Éteint', 'Allumé'][i], ['info', 'success', '', 'success'][i]), nb(c), nb(tr), f, cost ? dh(cost) : '—', btn('Accès support', 'support', { v: n, sm: true, icon: 'eye' })]), 'Volumes et coûts par agence')}</section>`;
  const log = `<section class="card pad"><h2>Journal de la plateforme</h2><ul class="ds-timeline">${S.pf.log.map(([w, what, at]) => `<li><strong>${esc(w)}</strong> ${esc(what)}<time>${at}</time></li>`).join('')}
      <li data-k="muted"><strong>Appels d’IA du portail commun</strong> : ${nb(over ? 21480 : 12406)} appels en décembre, fonction <span class="code">PORTAL</span>, journalisés au nom de l’organisation de la plateforme, jamais d’une agence, et sans contenu.<time>Décembre 2026</time></li></ul></section>`;
  return platformShell(head + banner + `<div class="split split--even">${settings}<div class="stackv">${kpis}</div></div>` + neutral + usage + log);
};

onSwitch.pf = (v, on, input) => {
  if (!on) { input.checked = true; return dialog('Éteindre l’assistant du portail commun ?', '<p>La fenêtre ne sera plus proposée sur le portail commun. Les agences gardent leur assistant sur leur domaine, et le formulaire de contact de chaque fiche reste.</p><p>Le changement est inscrit au journal de la plateforme.</p>', 'Éteindre', () => { S.pf.on = false; S.state = 'eteint'; S.pf.log.unshift([me(), 'a éteint l’assistant du portail commun', stamp()]); toast('Assistant du portail commun éteint.'); }, { k: 'danger', cancel: 'Laisser allumé' }); }
  S.pf.on = true; if (S.state === 'eteint') S.state = 'normal'; S.pf.log.unshift([me(), 'a allumé l’assistant du portail commun', stamp()]); render(); toast('Assistant du portail commun allumé.');
};
FORMS.pf = (f) => {
  const cap = +f.get('cap'), budget = +f.get('budget');
  if (!(cap >= 100)) return fail('pf-cap', 'Indiquez un plafond d’au moins 100 conversations par jour.');
  if (!(budget >= 0) || f.get('budget') === '') return fail('pf-budget', 'Indiquez un budget en DH.');
  S.pf.cap = cap; S.pf.budget = budget; S.pf.log.unshift([me(), `a réglé le plafond du jour à ${nb(cap)} conversations et le budget du mois à ${dh(budget)}`, stamp()]); render(); toast('Réglages enregistrés. Le changement est au journal de la plateforme.');
};
act.support = (org) => dialog('Ouvrir un accès support', `<p>Vous lirez l’espace de <strong>${esc(org)}</strong> en lecture seule pendant 60 minutes. L’agence voit l’ouverture dans son journal.</p>${field('sp-why', 'Motif', '<textarea id="sp-why" name="why" rows="3" maxlength="300"></textarea>', 'Le motif est inscrit au journal de l’agence et à celui de la plateforme.')}`, 'Ouvrir l’accès pour 60 minutes', (f) => {
  if (!String(f.get('why')).trim()) return fail('sp-why', 'Indiquez le motif de l’accès.');
  S.pf.log.unshift([me(), `a ouvert un accès support sur ${org}, en lecture seule, pour 60 minutes`, stamp()]);
  S.screen = 'agents'; S.state = 'normal'; S.role = 'support'; toast('Accès support ouvert, en lecture seule.');
});
act.closeSupport = () => { S.pf.log.unshift(['Équipe Atlas', `a fermé l’accès support sur ${AGENCY}`, stamp()]); go('plateforme', 'normal', { role: 'superadmin' }); toast('Accès support fermé.'); };

/* ── Notifications (§ 10) ── */
const NOTIFS = {
  agent: [
    ['sparkle', 'Plan de suivi à valider', 'Leïla Berrada n’a pas répondu depuis 2 jours. Atlas propose un plan de quatre messages.', 'lun. 28 déc., 08:00', 'relances:normal:agent'],
    ['megaphone', 'Alerte de diffusion grave', 'Duplex 4 pièces, Marshan : ce bien est vendu ou loué et son annonce est encore publiée.', 'lun. 28 déc., 07:30', 'alertes:normal:agent'],
    ['alert-circle', 'Plan de suivi arrêté : le client a écrit « stop »', 'Youssef Amrani a demandé l’arrêt des messages. Son accord WhatsApp est retiré.', 'dim. 27 déc., 14:12', 'dossier:stop:agent:ia'],
    ['clock', 'Étape sautée : WhatsApp a retenu le message deux fois', 'Plan de Sara Benjelloun : l’étape J+3 n’est pas partie. Le plan continue à J+7.', 'sam. 26 déc., 09:05', 'dossier:retenu:agent:ia'],
    ['inbox', 'Visiteur transmis par l’assistant du portail', 'Leïla Berrada demande à être recontactée au sujet de « Appartement 3 pièces, Malabata ».', 'jeu. 24 déc., 21:42', 'dossier:propose:agent:fil'],
  ],
  admin: [
    ['send', 'Quota de messages du mois atteint', '500 messages sur 500. Les plans de suivi sont en pause.', 'lun. 28 déc., 10:20', 'dossier:quota:admin:ia'],
    ['gauge', 'Quota d’IA du mois atteint', 'Les agents IA continuent sans IA jusqu’au 1er janvier.', 'lun. 28 déc., 10:02', 'agents:quota:admin'],
    ['megaphone', 'Alerte de diffusion grave', 'Avito n’a pas lu votre flux depuis 48 heures.', 'lun. 28 déc., 09:40', 'alertes:normal:admin'],
    ['inbox', 'Visiteur transmis, annonce sans agent', 'Karim Zniber demande à être recontacté au sujet de « Terrain 400 m², Boubana ». L’annonce n’a pas d’agent : la demande arrive à la direction.', 'dim. 27 déc., 20:15', 'dossier:propose:admin:fil'],
    ['gauge', 'Quota d’IA du mois : 80 % atteint', '2 000 requêtes d’IA sur 2 500. À 100 %, les agents IA continuent sans IA.', 'mer. 23 déc., 17:10', 'agents:normal:admin'],
  ],
  owner: [['inbox', 'Un visiteur demande à être recontacté', 'Karim Zniber, au sujet de votre annonce « Appartement 2 pièces, Iberia ».', 'jeu. 24 déc., 21:42', 'dossier:propose:owner:fil']],
  superadmin: [['alert-circle', 'Écart de neutralité au-delà du seuil', 'Tingis Habitat : 41 % des visiteurs transmis pour 18 % des annonces, soit 23 points d’écart sur 30 jours.', 'lun. 28 déc., 06:00', 'plateforme:ecart:superadmin']],
};
const notifList = (list) => `<section class="card">${list.map(([i, title, text, at, to]) => `<button type="button" class="notif" data-a="go" data-v="${to}"><span class="tile">${ic(i)}</span><span><span class="name">${title}</span><br><span class="small">${text}</span></span><time>${at}</time></button>`).join('')}</section>`;
VIEWS.notifications = () => {
  const r = S.role, table7 = `<p class="small">Canal : dans l’espace ; e-mail selon les préférences de chacun. Aucun accord du destinataire n’est requis pour ces notifications internes.</p>`;
  if (r === 'client') return `<div class="portal"><main class="portal__main" id="main" style="max-width:760px">${header({ eyebrow: 'Ce que reçoit le client', before: 'Étape du plan de', accent: 'suivi', desc: 'Sur WhatsApp, sinon par SMS ou par e-mail, selon ses accords : suivi de la demande, ou prospection pour une étape qui propose d’autres biens.' })}
    <div class="split split--even"><section class="stackv"><h2>WhatsApp de Leïla Berrada</h2><div class="wa"><small>${AGENCY} · compte professionnel</small><p class="me">Bonjour, je suis intéressée par l’appartement de Malabata.<br><small>jeu. 24 déc., 21:42</small></p><p>Bonjour Leïla, merci pour votre demande. Quand puis-je vous appeler ?<br><small>sam. 26 déc., 11:20</small></p>
      <small>mar. 29 déc.</small><p>${esc(STEPS[0].text)}<br><small>09:02 · modèle lead_follow_up_1</small></p><small>jeu. 31 déc.</small><p>${esc(STEPS[1].text)}<br><small>09:01 · modèle lead_follow_up_2</small></p><p class="me">stop<br><small>09:14</small></p><p>C’est noté : vous ne recevrez plus de message de ${AGENCY} sur WhatsApp.<br><small>09:14</small></p></div></section>
      <section class="stackv"><h2>Ce que fait Atlas</h2>${facts([['Accord exigé', 'Suivi de la demande pour J+1, J+3 et J+14 ; prospection pour J+7, qui propose d’autres biens'], ['Heure d’envoi', 'Pendant les heures d’ouverture de l’agence'], ['Hors des 24 heures', 'Seulement un modèle approuvé par Meta, dans la langue du client'], ['« stop »', 'Tous les plans de ce contact dans l’agence sont arrêtés, l’accord WhatsApp est retiré, la trace est gardée'], ['Mots lus', '« stop », « arrêtez », « توقف », « باراكا » et leurs équivalents']])}
      <div class="actions">${btn('Voir le dossier côté agence', 'go', { v: 'dossier:stop:agent:ia', k: 'marine' })}</div></section></div></main></div>`;
  const head = header({ eyebrow: r === 'superadmin' ? 'Plateforme' : 'Accueil', before: r === 'superadmin' ? 'À' : '', accent: r === 'superadmin' ? 'traiter' : 'Notifications', desc: r === 'superadmin' ? 'Ce qui attend une décision de l’équipe Atlas.' : 'Chaque notification mène à l’endroit où l’on traite déjà ce qu’elle annonce.' });
  if (r === 'superadmin') return platformShell(head + notifList(NOTIFS.superadmin) + `<p class="small">L’écart de neutralité n’est signalé qu’à l’équipe Atlas, dans « À traiter ». Aucune agence ne le lit.</p>`);
  if (r === 'owner') return ownerShell(head + notifList(NOTIFS.owner) + table7);
  const mail = r === 'admin' ? `<section class="card pad stackv"><h2 style="margin:0">E-mail envoyé à l’administrateur</h2><div class="quote"><p class="small">De : Atlas · À : ${TEAM.admin} · lun. 28 déc. 2026, 10:02</p><p class="strong">Quota d’IA du mois atteint</p><p>Bonjour Yasmine, ${AGENCY} a utilisé ses 2 500 requêtes d’IA de décembre. Vos agents IA continuent sans IA jusqu’au 1er janvier : les textes viennent des modèles, les contrôles et les calculs ne changent pas.</p></div><p class="small">Le quota d’IA et le quota de messages préviennent à 80 %, puis à 100 %, dans l’espace et par e-mail.</p></section>` : '';
  return shell(head + notifList(NOTIFS[r] || NOTIFS.agent) + table7 + mail);
};

/* ── Plan des écrans et couverture de SF-33 ── */
const SERVER_ONLY = {
  'EX-AGT-024': 'Le jeu d’essai tourne aussi comme test du dépôt : la maquette le dit sur l’onglet « Jeu d’essai ».',
  'EX-AGT-034': 'La limite de la recherche est imposée par le serveur : la maquette montre son effet, aucune annonce d’une autre agence sur le domaine.',
  'EX-AGT-036': 'Rien n’est gardé avant le passage de main : la fenêtre le dit ; le reste se vérifie côté serveur.',
  'EX-AGT-038': 'Le serveur écarte les lignes sur les autres annonces : la maquette montre le dossier obtenu.',
  'EX-AGT-082': 'Les corrections sont appliquées par le code : la maquette montre leur effet et la version des règles.',
  'EX-AGT-089': 'L’estimation garde ses comparables : la maquette montre la trace.',
  'EX-AGT-094': 'La lecture commune des comparables vit dans le serveur : la maquette montre le repère de prix du particulier et l’estimation de l’agence.',
  'EX-AGT-096': 'Le serveur réduit l’annonce d’un particulier à quartier, surface et prix au m² : la maquette la montre sous « Autre annonceur ».',
  'EX-AGT-097': 'L’ouverture par défaut est un réglage du serveur : la maquette montre la carte à l’état Éteint tant que l’administrateur n’a rien allumé.',
  'EX-AGT-099': 'Rien n’est supprimé quand le module est coupé : la maquette montre l’état « Un module coupé » ; le reste se vérifie côté serveur.',
  'EX-AGT-115': 'La journalisation au nom de la plateforme se lit dans le journal de la console.',
  'EX-AGT-123': 'Le code de fonction se lit dans le détail de la consommation.',
  'EX-AGT-125': 'La route habituelle est côté serveur : la maquette montre l’attente de la validation du manager.',
  'EX-AGT-126': 'Vaut pour chaque écran : clair et sombre, de 390 à 1 280 px.',
};
const NOT_SHOWN = ['Les écrans existants que SF-33 ne change pas : réglages d’Atlas IA, accords du contact, heures de visite, forfaits, WhatsApp de l’agence. Leurs liens répondent « Hors de cette maquette ».',
  'Les contrats d’API, le modèle de données et les tests du § 13 : ils ne se dessinent pas.',
  'La preuve d’humain réelle : la maquette la remplace par une case à cocher.',
  'Les réponses libres de l’IA : la maquette joue des réponses écrites d’avance et les refus imposés.',
  'Les décisions ouvertes (D-AGT) : les forfaits et le nom « Assistant du portail » sont montrés comme des propositions. Le seuil de neutralité de 20 points sur 30 jours est arrêté (D-AGT-17, 2027-01-02).'];
VIEWS.plan = () => {
  const keys = Object.keys(SCREENS).filter((k) => k !== 'plan'), all = Object.keys(SF33_EX);
  const where = (id) => keys.filter((k) => SCREENS[k].ex.includes(id));
  const missing = all.filter((id) => !where(id).length);
  const rows = keys.map((k) => { const s = SCREENS[k]; return [link(s.label, 'go', k), `<span class="code">${s.route}</span>`, s.uc, s.lot, Object.keys(s.states).length, s.roles.map((r) => ROLES[r][0]).join(', '), s.ex.length]; });
  const cov = all.map((id) => [`<span class="code">${id}</span>`, esc(SF33_EX[id][0]), SF33_EX[id][1], where(id).map((k) => link(SCREENS[k].label, 'go', k)).join(', ') || badge('Sans écran', 'error'), SERVER_ONLY[id] || '']);
  return `<main class="pro-page" id="main" style="max-width:1280px;margin:0 auto">${header({ eyebrow: 'SF-33 Agents IA', before: 'Maquettes', accent: 'fonctionnelles', desc: 'Dix écrans cliquables, avec leurs états, leurs rôles et leurs messages. La barre du haut choisit l’écran, l’état et le rôle ; « Repères SF-33 » liste les exigences que l’écran porte. Données de démonstration : rien n’est envoyé ni enregistré.' })}
    <div class="kpis kpis--4">${kpi(keys.length, 'Écrans')}${kpi(keys.reduce((n, k) => n + Object.keys(SCREENS[k].states).length, 0), 'États')}${kpi(Object.keys(ROLES).length, 'Rôles')}${kpi(`${all.length - missing.length} / ${all.length}`, 'Exigences EX-AGT portées')}</div>
    <section class="card"><div class="pad" style="padding-bottom:8px"><h2 style="margin:0">Écrans</h2></div>${table(['Écran', 'Route', 'Cas d’utilisation', 'Lot', '#États', 'Rôles', '#Exigences'], rows, 'Écrans de la maquette')}</section>
    <section class="card pad stackv"><h2 style="margin:0">Parcours à suivre</h2><ol class="tour">
      <li>${link('L’administrateur allume un agent IA', 'go', 'agents:normal:admin')}, lit un prérequis manquant ${link('en attente', 'go', 'agents:attente:admin')}, puis ${link('essaie l’assistant', 'go', 'reglages:normal:admin:essai')}.</li>
      <li>${link('Un visiteur cherche un bien sur le portail', 'go', 'portail:normal:visiteur')} et demande à être recontacté ; ${link('l’agent lit le passage de main', 'go', 'dossier:propose:agent:fil')}.</li>
      <li>${link('L’agent valide un plan de suivi', 'go', 'relances:normal:agent')} ; ${link('le client répond « stop »', 'go', 'notifications:normal:client')} et ${link('le plan s’arrête', 'go', 'dossier:stop:agent:ia')}.</li>
      <li>${link('L’agent estime un bien', 'go', 'annonce:normal:agent')} et ${link('traite ses alertes de diffusion', 'go', 'alertes:normal:agent')}.</li>
      <li>${link('L’agent estime le bien d’une demande de mandat', 'go', 'mandat:normal:agent')}, ${link('reprend la fourchette', 'go', 'mandat:reprise:agent')} et ${link('le particulier lit la mention', 'go', 'mandat:envoyee:owner')}.</li>
      <li>${link('L’équipe Atlas pilote le portail commun', 'go', 'plateforme:normal:superadmin')}, lit ${link('un écart de neutralité', 'go', 'plateforme:ecart:superadmin')} et ouvre un accès support.</li>
      <li>Les frontières : ${link('le comptable', 'go', 'agents:normal:comptable')}, ${link('un agent d’un autre portefeuille', 'go', 'dossier:propose:agent2')}, ${link('le particulier', 'go', 'dossier:propose:owner')}, ${link('l’administrateur d’agence sur la console plateforme', 'go', 'plateforme:normal:admin')}, ${link('le modérateur', 'go', 'plateforme:normal:moderateur')}.</li></ol></section>
    <section class="card"><div class="pad" style="padding-bottom:8px"><h2 style="margin:0 0 4px">Couverture des exigences</h2><p class="small">${all.length} exigences EX-AGT de SF-33. ${missing.length ? `${missing.length} sans écran.` : 'Chacune est portée par au moins un écran.'} Quand la règle vit dans le serveur, la dernière colonne dit ce que la maquette en montre.</p></div>
      ${table(['Exigence', 'Texte', 'Lot', 'Écrans', 'Ce que montre la maquette'], cov, 'Couverture des exigences')}</section>
    <section class="card pad"><h2>Ce que la maquette ne montre pas</h2><ul class="tour">${NOT_SHOWN.map((x) => `<li>${x}</li>`).join('')}</ul></section></main>`;
};
