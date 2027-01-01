/* Bourse aux mandats : estimation du bien d'une demande de mandat (UC-AGT5, lot 4.3). */
const MREQ = { titre: 'Appartement à confier', ref: 'MYDIY5G4', owner: 'Hicham El Amrani', type: 'Appartement', lieu: 'Malabata, Tanger', surface: 100, souhait: 1620000, mandat: 'Mandat exclusif', fin: '15 janvier' };
const MEST = { low: 1350000, mid: 1400000, high: 1450000, n: 3 };
const MENTION = 'Calculé sur des prix affichés, pas sur des prix de vente.';
const mad = (n) => `${nb(n)} MAD`;
S.mreq = { low: '', high: '' };

/* Bloc « Estimation » : posé au-dessus de « Votre proposition », jamais montré au particulier. */
function requestValuation(st) {
  const ro = readOnly();
  if (st === 'forfait') return '';
  const sel = (id, l, opts, v) => field(id, l, `<select id="${id}" ${ro || st === 'eteint' ? 'disabled' : ''}>${opts.map((o) => `<option ${o === v ? 'selected' : ''}>${o}</option>`).join('')}</select>`);
  const none = st === 'vierge', low = st === 'insuffisant', off = st === 'eteint';
  const form = `<div class="cols">${sel('m-et', 'Étage', ['Rez-de-chaussée', '1er à 3e', '4e et plus'], '1er à 3e')}${sel('m-etat', 'État', ['À rénover', 'Bon état', 'Neuf ou refait'], 'Bon état')}</div>
    ${ro || off ? '' : `<div class="actions">${btn(none || low ? 'Estimer ce bien' : 'Estimer à nouveau', 'mEstimate', { k: none || low ? 'marine' : 'ghost', icon: 'gauge' })}</div>`}`;
  const result = none ? ''
    : low ? `<div class="empty" style="padding:28px 16px">${ic('gauge')}<h3 style="margin:0">Pas assez d’annonces comparables pour donner un chiffre.</h3><p>Deux annonces comparables dans le quartier Malabata. Il en faut au moins trois : Atlas ne donne ni fourchette, ni texte.</p>${ro ? '' : btn('Élargir à la ville', 'state', { v: 'normal', k: 'marine' })}</div>`
    : `<div><div class="row row--between" style="margin-bottom:8px"><div class="eyebrow" style="margin:0">Fourchette de prix, en MAD</div>${badge('Fiabilité Moyenne', 'warning')}</div>
        <div class="range">${kpi(nb(MEST.low), 'Basse')}${kpi(nb(MEST.mid), 'Médiane')}${kpi(nb(MEST.high), 'Haute')}</div></div>
      <p class="small">${MEST.n} annonces comparables dans le quartier Malabata · règles version 1${off ? ' · faite le mar. 29 déc. 2026 par ' + TEAM.agent : ''}</p>
      ${note('plain', `${MENTION} Le propriétaire ne lit rien de cette estimation tant que vous n’avez pas envoyé votre proposition.`)}
      ${ro ? '' : `<div class="actions">${btn('Reprendre la fourchette', 'mTake', { k: 'marine', icon: 'chevron-down' })}${btn('Aperçu de l’avis de valeur en PDF', 'mPdf', { icon: 'file-pdf' })}</div>`}
      ${['reprise', 'modifiee'].includes(st) ? '<p class="small" role="status">Fourchette reprise dans votre proposition. Vous pouvez encore changer les montants.</p>' : ''}`;
  return `<section class="card pad stackv" aria-labelledby="m-est"><h2 id="m-est" style="margin:0">Estimation</h2>
    ${off ? note('plain', `<strong>${offLine('valuation')}</strong> Les estimations déjà faites restent lisibles.`, isAdmin() ? btn('Ouvrir Agents IA', 'go', { v: 'agents', sm: true }) : '') : ''}
    ${facts([['Bien', `${MREQ.type} · ${MREQ.surface} m²`], ['Lieu', MREQ.lieu]])}${form}${result}</section>`;
}

function requestProposalForm(st) {
  const ro = readOnly(), taken = st === 'reprise', changed = st === 'modifiee';
  const low = taken || changed ? MEST.low : S.mreq.low, high = taken ? MEST.high : changed ? 1480000 : S.mreq.high;
  const sel = (id, l, opts) => field(id, l, `<select id="${id}" ${ro ? 'disabled' : ''}>${opts.map((o) => `<option>${o}</option>`).join('')}</select>`);
  const num = (id, l, v) => field(id, l, `<input id="${id}" type="number" inputmode="numeric" value="${v}" ${ro ? 'disabled' : ''}>`);
  const src = taken ? note('plain', `Fourchette reprise du calcul. Le propriétaire lira : « ${MENTION} »`)
    : changed ? note('plain', 'Montants modifiés : la proposition partira avec vos montants, sans la mention du calcul.') : '';
  return `<section class="card pad stackv" aria-labelledby="m-prop"><h2 id="m-prop" style="margin:0">Votre proposition</h2>
    <div class="cols">${sel('m-type', 'Mandat', ['Mandat exclusif', 'Mandat simple'])}${sel('m-duree', 'Durée', ['3 mois', '6 mois', '12 mois'])}</div>
    <div class="cols">${sel('m-kind', 'Commission', ['Pourcentage', 'Montant fixe'])}${num('m-taux', 'Taux (%)', '2.5')}</div>
    <div class="cols">${num('m-low', 'Estimation basse (MAD)', low)}${num('m-high', 'Estimation haute (MAD)', high)}</div>${src}
    ${field('m-msg', 'Message au propriétaire', `<textarea id="m-msg" rows="3" maxlength="2000" ${ro ? 'disabled' : ''} placeholder="Votre connaissance du quartier, votre méthode, vos références"></textarea>`)}
    ${note('plain', 'Téléphones et e-mails écrits dans le message restent masqués jusqu’à son choix.', '', 'lock')}
    ${ro ? '' : `<div class="actions">${btn('Envoyer la proposition', 'mSend', { k: 'copper', icon: 'send' })}${btn('Je ne peux pas', 'out')}</div>`}</section>`;
}

/* Proposition envoyée : mêmes lignes pour l'agence et pour le particulier, la mention ne suit que les montants du calcul. */
function sentProposal(st, { owner = false } = {}) {
  const calc = st !== 'saisie', low = MEST.low, high = calc ? MEST.high : 1480000;
  const rows = [['Mandat', 'Mandat exclusif, 3 mois'], ['Commission', '2,5 % · Propriétaire'],
    ...(owner ? [['Net vendeur', `<strong>${mad(1579500)}</strong><br><span class="small">− ${mad(40500)} de commission à votre charge, sur votre prix souhaité de ${mad(MREQ.souhait)}. Hors impôts et frais de notaire.</span>`]] : []),
    ['Estimation', `${nb(low)} – ${mad(high)}${calc ? `<br><span class="small">${MENTION}</span>` : ''}`], ['Services', 'Négociation, Photos professionnelles, Visites']];
  return `<section class="card pad stackv" aria-labelledby="m-sent"><div class="row row--between"><div><h2 id="m-sent" style="margin:0">${owner ? AGENCY : 'Votre proposition'}</h2>${owner ? `<span class="small">${TEAM.agent} · 5 / 5 · 1 avis</span>` : ''}</div>${badge(owner ? 'Reçue' : 'Envoyée', 'info')}</div>
    ${facts(rows)}
    ${owner ? `<div class="actions">${btn('Échanger', 'out', { icon: 'send', sm: true })}${btn('Présélectionner', 'out', { sm: true })}${btn('Refuser', 'out', { sm: true })}${btn('Accepter', 'mAccept', { v: st, k: 'marine', icon: 'check', sm: true })}</div>` : readOnly() ? '' : `<div class="actions">${btn('Retirer ma proposition', 'out', { sm: true })}</div>`}</section>`;
}

function ownerRequest(st) {
  const sent = ['envoyee', 'saisie'].includes(st), gone = st === 'retiree';
  const head = header({ eyebrow: 'Confier à un agent', before: 'Propositions des', accent: 'agences', desc: gone ? `Vous avez annulé la demande pour ${MREQ.titre} ${MREQ.ref}.` : `${sent ? '1 proposition' : 'Aucune proposition'} pour ${MREQ.titre} ${MREQ.ref}. Comparez, échangez, puis choisissez.`, actions: gone ? '' : btn('Annuler la demande', 'out') });
  const side = `<section class="card pad stackv" aria-labelledby="m-mine"><h2 id="m-mine" style="margin:0">Votre demande</h2>${facts([['Statut', badge(gone ? 'Annulée' : 'Ouverte', gone ? '' : 'info')], ['Adressée à', AGENCY], ['Mandat', MREQ.mandat], ['Prix souhaité', mad(MREQ.souhait)], ['Jusqu’au', MREQ.fin]])}</section>`;
  const main = sent ? sentProposal(st, { owner: true })
    : `<div class="card empty">${ic('building')}<h2>${gone ? 'Demande annulée' : 'Aucune proposition pour le moment'}</h2><p>${gone ? 'Les agences ne lisent plus votre demande. Ce qu’une agence a calculé pour elle ne garde rien de vous : ni votre nom, ni vos coordonnées, ni votre titre foncier.' : 'L’agence prépare sa proposition. Vous ne lisez rien de son estimation avant qu’elle ne vous l’envoie.'}</p></div>`;
  return ownerShell(head + `<div class="split">${main}${side}</div>`
    + note('plain', 'D’une estimation d’agence, vous lisez la fourchette de sa proposition et, quand les deux montants viennent du calcul, la mention sur les prix affichés. Les annonces comparables, la fiabilité, l’argumentaire et l’avis de valeur en PDF restent à l’agence, qui peut vous remettre elle-même son avis de valeur.'));
}

VIEWS.mandat = () => {
  const st = S.state;
  if (S.role === 'comptable') return shell(denied('Le comptable n’a accès ni à la bourse aux mandats, ni aux estimations.'));
  if (S.role === 'owner') return ownerRequest(st);
  const gone = st === 'retiree', sent = ['envoyee', 'saisie'].includes(st);
  const head = header({ eyebrow: 'Bourse aux mandats', before: gone ? 'Estimation' : 'Appartement à', accent: gone ? 'gardée' : 'confier', desc: gone ? 'Faite le mar. 29 déc. 2026 sur une demande de mandat qui n’est plus ouverte.' : `Demande ${MREQ.ref} · ${MREQ.type} · ${MREQ.surface} m² · ${MREQ.lieu} · adressée à votre agence jusqu’au ${MREQ.fin}`,
    extra: gone ? '' : `<div class="row" style="margin-top:12px">${badge('Demande directe', 'info')}<span class="small">Le nom et les coordonnées du propriétaire restent masqués jusqu’à son choix.</span></div>` });
  if (gone) return shell(head + `<section class="card pad stackv" aria-labelledby="m-kept"><div class="row row--between"><h2 id="m-kept" style="margin:0">Estimation</h2>${badge('Fiabilité Moyenne', 'warning')}</div>
      ${facts([['Bien', `${MREQ.type} · ${MREQ.surface} m² · 1er à 3e étage · Bon état`], ['Lieu', MREQ.lieu], ['Demande', 'Retirée par le particulier : cette estimation n’y mène plus.']])}
      <div><div class="eyebrow">Fourchette de prix, en MAD</div><div class="range">${kpi(nb(MEST.low), 'Basse')}${kpi(nb(MEST.mid), 'Médiane')}${kpi(nb(MEST.high), 'Haute')}</div></div>
      <p class="small">${MEST.n} annonces comparables dans le quartier Malabata · règles version 1 · ${MENTION}</p></section>`
    + note('plain', 'Cette estimation ne garde du particulier que le bien confirmé : type, lieu, surface. Elle ne porte ni son nom, ni ses coordonnées, ni son numéro de titre foncier, et elle reste lisible si son compte est supprimé.'));
  const side = `<section class="card pad stackv" aria-labelledby="m-req"><h2 id="m-req" style="margin:0">La demande</h2>${facts([['Bien', `${MREQ.type} · ${MREQ.surface} m²`], ['Lieu', MREQ.lieu], ['Mandat souhaité', MREQ.mandat], ['Prix souhaité', mad(MREQ.souhait)], ['Jusqu’au', MREQ.fin]])}</section>`;
  const plan = st === 'forfait' ? note('plain', '<strong>L’estimation du bien fait partie du forfait Agence.</strong> Vous pouvez répondre à cette demande en saisissant vous-même les deux montants.', isAdmin() ? btn('Voir les forfaits', 'out', { sm: true }) : '') : '';
  const main = sent ? sentProposal(st) + (st === 'envoyee' ? note('plain', `Le propriétaire lit la fourchette et la mention « ${MENTION} ». Il ne lit ni les comparables, ni la fiabilité, ni l’argumentaire.`) : note('plain', 'Les montants ont été saisis par votre agence : le propriétaire lit la fourchette, sans mention du calcul.'))
    : plan + requestValuation(st) + requestProposalForm(st);
  return shell(head + `<div class="split"><div class="stackv">${main}</div>${side}</div>`);
};

Object.assign(act, {
  mEstimate: () => { S.state = 'normal'; render(); toast('Estimation calculée. Ses comparables et la version des règles sont gardés.'); },
  mTake: () => { S.state = 'reprise'; render(); $('#m-low')?.focus(); },
  mSend: () => { const st = S.state; S.state = st === 'reprise' ? 'envoyee' : 'saisie'; render(); toast(st === 'reprise' ? 'Proposition envoyée avec la fourchette du calcul.' : 'Proposition envoyée avec vos montants.'); },
  mPdf: () => dialog('Avis de valeur en PDF', `<div class="pdf"><header><b>${AGENCY}</b><span>Avis de valeur · 1 janv. 2027</span></header>
      <h3>${MREQ.type}, Malabata</h3><div>${MREQ.surface} m² · 1er à 3e étage · Bon état · Tanger</div>
      <table><tr><th>Fourchette basse</th><th>Médiane</th><th>Fourchette haute</th><th>Prix au m²</th></tr><tr><td>${mad(MEST.low)}</td><td><b>${mad(MEST.mid)}</b></td><td>${mad(MEST.high)}</td><td>${mad(14000)}</td></tr></table>
      <small>${MENTION} Fiabilité Moyenne : ${MEST.n} comparables dans le quartier. Règles version 1. ${AGENCY}, Tanger.</small></div>
      <p class="hint">Ce document reste à votre agence : Atlas ne le remet pas au particulier. Il ne porte ni son nom, ni ses coordonnées.</p>`, 'Télécharger le PDF', () => { toast('Maquette : aucun fichier n’est produit.'); }, { cancel: 'Fermer' }),
  mAccept: (st) => dialog('Confier mon bien à cette agence', `<p>Vous confiez <strong>${MREQ.titre} ${MREQ.ref}</strong> à <strong>${AGENCY}</strong> : mandat exclusif de 3 mois, commission de 2,5 % à votre charge.</p>
      <p>Estimation de l’agence : <strong>${nb(MEST.low)} – ${mad(st === 'saisie' ? 1480000 : MEST.high)}</strong>${st === 'saisie' ? '' : `<br><span class="small">${MENTION}</span>`}</p>
      <p class="hint">En acceptant, vous partagez votre nom et vos coordonnées avec cette agence seulement.</p>`, 'Confier mon bien', () => { toast('Maquette : la suite du mandat est hors de cet écran.'); }, { cancel: 'Pas maintenant' }),
});
