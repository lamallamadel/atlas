/* Atlas Meeting, maquette cliquable. Données de démonstration, rien n'est envoyé ni enregistré. */
{
  const st = 'stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" fill="none"';
  // Mêmes tracés que src/app/design-system/icons/ds-icon.component.ts
  const ICONS = {
    home: `<path d="M3 9l9-7 9 7v11a2 2 0 01-2 2H5a2 2 0 01-2-2V9z" ${st}/>`,
    sparkle: `<path d="M12 2l2.09 5.26L19.5 9l-5.41 1.74L12 16l-2.09-5.26L4.5 9l5.41-1.74L12 2z" ${st}/>`,
    clock: `<circle cx="12" cy="12" r="10" ${st}/><path d="M12 6v6l4 2" ${st}/>`,
    calendar: `<rect x="3" y="4" width="18" height="18" rx="2" ${st}/><path d="M16 2v4M8 2v4M3 10h18" ${st}/>`,
    tasks: `<path d="M9 11l3 3L22 4M21 12v7a2 2 0 01-2 2H5a2 2 0 01-2-2V5a2 2 0 012-2h11" ${st}/>`,
    folder: `<path d="M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z" ${st}/>`,
    users: `<path d="M17 21v-2a4 4 0 00-4-4H5a4 4 0 00-4 4v2M23 21v-2a4 4 0 00-3-3.87M16 3.13a4 4 0 010 7.75" ${st}/><circle cx="9" cy="7" r="4" ${st}/>`,
    megaphone: `<path d="M3 11l18-5v12L3 14v-3zM11.6 16.8a3 3 0 11-5.8-1.6" ${st}/>`,
    target: `<circle cx="12" cy="12" r="10" ${st}/><circle cx="12" cy="12" r="4" fill="currentColor"/>`,
    bars: `<path d="M4 20V12M10 20V8M16 20V4" ${st}/>`,
    check: `<path d="M20 6L9 17l-5-5" ${st}/>`,
    monitor: `<rect x="2" y="3" width="20" height="14" rx="2" ${st}/><path d="M8 21h8M12 17v4" ${st}/>`,
    alert: `<circle cx="12" cy="12" r="10" ${st}/><path d="M12 8v4M12 16h.01" ${st}/>`,
    leave: `<path d="M9 21H5a2 2 0 01-2-2V5a2 2 0 012-2h4M16 17l5-5-5-5M21 12H9" ${st}/>`,
    plus: `<path d="M12 5v14M5 12h14" ${st}/>`,
    mic: `<path d="M12 2a3 3 0 00-3 3v7a3 3 0 006 0V5a3 3 0 00-3-3zM19 10v2a7 7 0 01-14 0v-2M12 19v3" ${st}/>`,
    'mic-off': `<path d="M2 2l20 20M9 9v3a3 3 0 005 2.24M15 9.34V5a3 3 0 00-5.94-.6M5 10v2a7 7 0 0011.9 5M19 10v2a7 7 0 01-.11 1.23M12 19v3" ${st}/>`,
    video: `<rect x="2" y="6" width="14" height="12" rx="2" ${st}/><path d="M16 10.5l6-3.5v10l-6-3.5" ${st}/>`,
    'video-off': `<path d="M2 2l20 20M10.5 6H14a2 2 0 012 2v2.5l6-3.5v10M16 16a2 2 0 01-2 2H4a2 2 0 01-2-2V8a2 2 0 012-2" ${st}/>`,
    hand: `<path d="M18 11V6a2 2 0 00-4 0M14 10V4a2 2 0 00-4 0v2M10 10.5V6a2 2 0 00-4 0v8M18 8a2 2 0 114 0v6a8 8 0 01-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 012.83-2.82L7 15" ${st}/>`,
  };
  const ic = (n) => `<svg viewBox="0 0 24 24" aria-hidden="true">${ICONS[n]}</svg>`;
  const $ = (s) => document.querySelector(s);
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
  const TEAM = ['Yasmine Alaoui', 'Omar Bennani', 'Salma Idrissi', 'Mehdi Tazi', 'Nadia Chraibi', 'Karim Fassi'];
  const TODAY = '2026-12-28';
  const NOW = '09:35';

  const SCREENS = {
    'a-venir': ['À venir', { normal: 'Normal', vide: 'Aucune réunion', chargement: 'Chargement', erreur: 'Erreur', visio: 'Visio indisponible', lecture: 'Agence en lecture seule' }],
    passees: ['Passées', { normal: 'Normal', vide: 'Aucune réunion' }],
    absences: ['Absences', { normal: 'Normal', vide: 'Aucune absence' }],
    entree: ['Entrée', { normal: 'Ouverte', attente: 'Pas encore ouverte', refus: 'Micro et caméra refusés', visio: 'Visio indisponible', annulee: 'Annulée' }],
    salle: ['Salle', { normal: 'Normal', partage: 'Partage en cours', droits: 'Élément hors de mes droits', seul: 'Seul dans la salle', coupure: 'Connexion perdue' }],
    'compte-rendu': ['Compte rendu', { normal: 'Normal', vide: 'Rien de noté' }],
  };

  const S = {
    screen: 'a-venir', state: 'normal', role: 'hote', id: 1, mic: true, cam: true, hand: false, share: false, muted: ['Salma Idrissi'],
    panel: 'odj', left: false,
    meetings: [
      { id: 1, title: 'Point d’équipe du lundi', date: TODAY, time: '09:30', dur: 30, who: TEAM, host: TEAM[0], status: 'LIVE', no: [],
        link: 'Annonce · Appartement 3 pièces, Malabata',
        agenda: [['Relances en retard', true], ['Visites de la semaine', false], ['Annonces à publier', false]],
        decisions: ['Les visites du samedi sont réparties entre Omar et Salma.'],
        actions: [{ t: 'Rappeler les acheteurs sans réponse', who: TEAM[1], due: '2026-12-30' }], sent: 0, came: TEAM },
      { id: 2, title: 'Revue des mandats', date: '2026-12-30', time: '15:00', dur: 45, who: TEAM.slice(0, 3), host: TEAM[0], status: 'PLANNED', no: [],
        agenda: [['Propositions de la bourse', false], ['Mandats à signer', false]], decisions: [], actions: [], sent: 0, came: [] },
      { id: 3, title: 'Objectifs de janvier', date: '2027-01-04', time: '10:00', dur: 60, who: TEAM, host: TEAM[0], status: 'PLANNED', no: [TEAM[4]],
        agenda: [['Bilan de décembre', false], ['Priorités', false]], decisions: [], actions: [], sent: 0, came: [] },
      { id: 4, title: 'Point d’équipe du lundi', date: '2026-12-21', time: '09:30', dur: 30, who: TEAM, host: TEAM[0], status: 'ENDED', no: [],
        agenda: [['Relances en retard', true], ['Annonces à publier', true], ['Congés de fin d’année', false]],
        decisions: ['Les visites du samedi sont réparties entre Omar et Salma.', 'Les annonces sans photos ne sont pas publiées.'],
        actions: [{ t: 'Compléter les photos de deux annonces', who: TEAM[2], due: '2026-12-23' }, { t: 'Relancer les propriétaires sans mandat', who: TEAM[1], due: '2026-12-24' }],
        sent: 0, came: TEAM.slice(0, 4) },
    ],
    absences: [
      { id: 1, who: TEAM[2], from: '2026-12-30', to: '2026-12-31', why: 'Congé' },
      { id: 2, who: TEAM[3], from: '2027-01-04', to: '2027-01-08', why: 'Formation' },
      { id: 3, who: TEAM[5], from: '2026-12-21', to: '2026-12-21', why: 'Autre' },
    ],
    busy: [{ who: TEAM[1], date: '2026-12-29', from: '09:00', to: '10:30' }],
    chat: [['Omar Bennani', 'Je partage les relances dans un instant.']],
  };

  const me = () => (S.role === 'hote' ? TEAM[0] : TEAM[1]);
  const boss = () => S.role === 'hote';
  const cur = () => S.meetings.find((m) => m.id === S.id);
  const day = (d, o) => new Date(d + 'T12:00').toLocaleDateString('fr-FR', o);
  const when = (d) => (d === TODAY ? 'Aujourd’hui' : day(d, { weekday: 'short', day: 'numeric', month: 'short' }));
  const long = (m) => `${m.date === TODAY ? 'Aujourd’hui' : day(m.date, { weekday: 'long', day: 'numeric', month: 'long' })} à ${m.time} · ${m.dur} min`;
  const absent = (n, d) => S.absences.find((a) => a.who === n && a.from <= d && d <= a.to);
  const plusMin = (t, n) => { const [h, m] = t.split(':').map(Number); const x = h * 60 + m + n; return `${String(Math.floor(x / 60)).padStart(2, '0')}:${String(x % 60).padStart(2, '0')}`; };
  const taken = (n, d, t, dur) => {
    const end = plusMin(t, dur);
    return S.busy.some((b) => b.who === n && b.date === d && b.from < end && t < b.to)
      || S.meetings.some((m) => m.status === 'PLANNED' && m.who.includes(n) && !m.no.includes(n) && m.date === d && m.time < end && t < plusMin(m.time, m.dur));
  };
  // Le motif n'est lu que par l'intéressé et la direction.
  const reason = (a) => (boss() || a.who === me() ? a.why : 'Absent');

  const av = (n, size = '') => `<span class="ds-avatar ${size && 'ds-avatar--' + size}" role="img" aria-label="${esc(n)}">${esc(n.split(' ').map((x) => x[0]).join(''))}</span>`;
  const badge = (t, k = '') => `<span class="ds-badge ${k && 'ds-badge--' + k}">${esc(t)}</span>`;
  const btn = (label, a, { v = '', k = 'ghost', icon, sm, off } = {}) =>
    `<button type="button" class="ds-btn ds-btn--${k} ${sm ? 'ds-btn--sm' : ''}" data-a="${a}" data-v="${esc(v)}" ${off ? `aria-disabled="true" title="${esc(off)}"` : ''}>${icon ? ic(icon) : ''}${label}</button>`;
  const empty = (icon, t, d, cta = '') => `<div class="card empty">${ic(icon)}<h2>${t}</h2><p>${d}</p>${cta}</div>`;
  const note = (kind, text, cta = '') => `<div class="note ${kind && 'note--' + kind}" role="status">${ic('alert')}<p class="grow">${text}</p>${cta}</div>`;
  const NAV = [[null, [['home', 'Accueil'], ['sparkle', 'Atlas IA']]], ['Activité', [['clock', 'Relances et visites'], ['calendar', 'Agenda'], ['video', 'Atlas Meeting'], ['tasks', 'Tâches']]], ['Immobilier', [['folder', 'Dossiers'], ['users', 'Contacts'], ['megaphone', 'Annonces'], ['target', 'Bourse aux mandats']]], ['Pilotage', [['bars', 'Rapports']]]];
  const shell = (body) => `<div class="app"><nav class="side" aria-label="Navigation principale"><div class="brand"><span class="brand-mark" aria-hidden="true">A</span><span class="brand-name">Atlas</span></div>
    ${NAV.map(([g, it]) => (g ? `<h2>${g}</h2>` : '') + it.map(([i, l]) => `<button type="button" class="nav" ${l === 'Atlas Meeting' ? 'aria-current="page" data-a="go" data-v="a-venir"' : 'data-a="out"'}>${ic(i)}${l}</button>`).join('')).join('')}</nav>
    <main class="pro-page">${body}</main></div>`;
  const header = ({ eyebrow, back, before = '', accent = '', after = '', desc, actions = '' }) => `<header class="ds-page-header"><div>
    ${back ? `<button type="button" class="eyebrow" data-a="go" data-v="${back}"><span aria-hidden="true">‹ </span>${eyebrow}</button>` : `<div class="eyebrow">${eyebrow}</div>`}
    <h1>${esc(before)} ${accent ? `<em>${esc(accent)}</em>` : ''} ${esc(after)}</h1><p>${desc}</p></div><div class="actions">${actions}</div></header>`;
  const tabs = (label, list, on, a) => `<div class="ds-tabs" role="tablist" aria-label="${label}">${list.map(([k, l]) => `<button type="button" role="tab" aria-selected="${k === on}" data-a="${a}" data-v="${k}">${l}</button>`).join('')}</div>`;

  /* ── Liste, passées, absences ── */
  const READ_ONLY = 'Abonnement en lecture seule : demandez à votre administrateur de le régulariser.';
  const NO_VIDEO = 'La visio est indisponible pour le moment.';
  function list() {
    const ro = S.state === 'lecture' && READ_ONLY;
    const novideo = S.state === 'visio' && NO_VIDEO;
    const head = header({
      eyebrow: 'Activité', before: 'Atlas', accent: 'Meeting', desc: 'Les réunions de votre équipe, avec l’ordre du jour, les décisions et les actions au même endroit.',
      actions: btn('Rejoindre avec un code', 'code', { off: novideo }) + btn('Planifier', 'plan', { k: 'marine', icon: 'calendar', off: ro }) + btn('Réunion instantanée', 'instant', { k: 'copper', icon: 'video', off: ro || novideo }),
    });
    const t = tabs('Réunions et absences', [['a-venir', 'À venir'], ['passees', 'Passées'], ['absences', 'Absences']], S.screen, 'go');
    return shell(head + t + (S.screen === 'absences' ? absences() : meetings(ro, novideo)));
  }
  function meetings(ro, novideo) {
    if (S.state === 'chargement') return '<div class="card pad" aria-busy="true"><span class="sr">Chargement des réunions</span><div class="sk"></div><div class="sk"></div><div class="sk"></div></div>';
    if (S.state === 'erreur') return note('error', 'Les réunions n’ont pas pu être chargées.', btn('Réessayer', 'state', { v: 'normal', sm: true }));
    const past = S.screen === 'passees';
    const rows = S.state === 'vide' ? [] : S.meetings.filter((m) => (m.status === 'ENDED') === past && m.status !== 'CANCELLED').sort((a, b) => (a.date + a.time).localeCompare(b.date + b.time) * (past ? -1 : 1));
    if (!rows.length) return past
      ? empty('clock', 'Aucune réunion passée', 'Les comptes rendus de vos réunions apparaîtront ici.')
      : empty('calendar', 'Aucune réunion prévue', 'Planifiez le prochain point d’équipe : les participants sont prévenus et leur agenda se met à jour.', btn('Planifier une réunion', 'plan', { k: 'marine' }));
    const warn = ro ? note('warning', ro) : novideo ? note('warning', 'La visio est indisponible pour le moment. Vous pouvez planifier, consulter les réunions et noter les absences.') : '';
    return warn + `<div class="card">${rows.map((m) => {
      const out = m.who.filter((n) => absent(n, m.date)).length;
      const live = m.status === 'LIVE';
      const reply = live || past || m.host === me() ? '' : badge(m.no.includes(me()) ? 'Déclinée' : 'Vous êtes invité', m.no.includes(me()) ? '' : 'info');
      return `<article class="meet"><time>${m.time}<small>${when(m.date)}</small></time>
        <div><h2>${esc(m.title)} ${live ? badge('En cours', 'success') : ''}${!past && out ? badge(`${out} absent${out > 1 ? 's' : ''}`, 'warning') : ''}${reply}</h2>
        <p class="muted">${m.dur} min · ${m.who.length} participant${m.who.length > 1 ? 's' : ''} · organisée par ${m.host === me() ? 'vous' : esc(m.host)}</p></div>
        <span class="stack">${m.who.slice(0, 4).map((n) => av(n, 'sm')).join('')}${m.who.length > 4 ? `<span class="ds-avatar ds-avatar--sm" role="img" aria-label="${m.who.length - 4} autres">+${m.who.length - 4}</span>` : ''}</span>
        <div class="actions">${past ? btn('Compte rendu', 'open', { v: m.id }) : live ? btn('Rejoindre', 'open', { v: m.id, k: 'marine', off: novideo }) : btn('Ouvrir', 'open', { v: m.id })}</div></article>`;
    }).join('')}</div>`;
  }
  function absences() {
    const all = S.state === 'vide' ? [] : [...S.absences].sort((a, b) => a.from.localeCompare(b.from));
    const cta = btn('Déclarer une absence', 'absence', { k: 'marine' });
    if (!all.length) return empty('users', 'Aucune absence déclarée', 'Une absence prévient l’équipe et retire vos créneaux de visite en ligne.', cta);
    const row = (a) => {
      const hit = S.meetings.filter((m) => m.who.includes(a.who) && a.from <= m.date && m.date <= a.to && m.status !== 'CANCELLED');
      const period = a.from === a.to ? `Le ${day(a.from, { day: 'numeric', month: 'long' })}` : `Du ${day(a.from, { day: 'numeric', month: 'long' })} au ${day(a.to, { day: 'numeric', month: 'long' })}`;
      return `<li>${av(a.who)}<div class="grow"><p class="name">${a.who} ${badge(reason(a), 'warning')}</p><p class="muted">${period}${hit.length ? ' · ' + hit.map((m) => esc(m.title)).join(', ') : ''}</p></div>
        ${a.to >= TODAY && (boss() || a.who === me()) ? `<button type="button" class="ds-btn ds-btn--ghost ds-btn--sm" data-a="unabsence" data-v="${a.id}" aria-label="Retirer l’absence de ${a.who}">Retirer</button>` : ''}</li>`;
    };
    const group = (t, l) => (l.length ? `<section class="card pad"><h2>${t}</h2><ul class="list">${l.map(row).join('')}</ul></section>` : '');
    return `<div class="actions"><p class="muted grow">${boss() ? 'Vous lisez les motifs. Vos agents voient seulement « Absent ».' : 'Vos collègues voient seulement « Absent ». Votre motif est lu par vous et la direction.'}</p>${cta}</div>`
      + group('En cours et à venir', all.filter((a) => a.to >= TODAY)) + group('Passées', all.filter((a) => a.to < TODAY));
  }

  /* ── Entrée ── */
  const ctl = (a, icon, label, { v = '', kind = '', pressed, extra = '' } = {}) =>
    `<button type="button" class="call-control ${kind && 'call-control--' + kind} ${extra}" data-a="${a}" data-v="${v}" ${pressed === undefined ? '' : `aria-pressed="${pressed}"`}>${ic(icon)}<span>${label}</span></button>`;
  const media = () => ctl('mic', S.mic ? 'mic' : 'mic-off', 'Micro', { kind: S.mic ? '' : 'off', pressed: S.mic }) + ctl('cam', S.cam ? 'video' : 'video-off', 'Caméra', { kind: S.cam ? '' : 'off', pressed: S.cam });
  function lobby() {
    const m = cur(), st = S.state, mine = m.host === me() || boss();
    const cancelled = st === 'annulee' || m.status === 'CANCELLED';
    const wait = !cancelled && (st === 'attente' || m.status === 'PLANNED');
    const novideo = st === 'visio';
    const denied = st === 'refus';
    const acts = cancelled || m.status === 'LIVE' && !wait ? '' : mine ? btn('Modifier', 'plan', { v: m.id }) + btn('Annuler la réunion', 'cancel') : btn(m.no.includes(me()) ? 'Accepter' : 'Décliner', 'reply');
    const box = denied
      ? `${ic('mic-off').replace('<svg', '<svg width="32" height="32"')}<div><p class="name">Micro et caméra bloqués</p><p class="muted">Autorisez-les dans la barre d’adresse du navigateur, ou entrez sans eux.</p></div>${btn('Réessayer', 'state', { v: 'normal', sm: true })}`
      : `${S.cam ? av(me(), 'xl') : '<p class="muted">Caméra coupée</p>'}<div class="actions">${media()}</div><p class="muted">Aperçu simulé : la maquette n’ouvre ni caméra ni micro.</p>`;
    const enter = cancelled ? '' : novideo ? note('warning', 'La visio est indisponible pour le moment. Réessayez dans quelques minutes.')
      : wait ? `<p class="muted">La salle ouvre 10 minutes avant le début.</p>${btn('Entrer dans la réunion', 'x', { k: 'copper', off: 'La salle ouvre 10 minutes avant le début.' })}`
      : btn(denied ? 'Entrer sans micro ni caméra' : 'Entrer dans la réunion', 'enter', { k: 'copper' });
    const people = m.who.map((n) => {
      const a = absent(n, m.date);
      return `<li>${av(n, 'sm')}<span class="grow">${n}${n === m.host ? ' <span class="muted">(hôte)</span>' : ''}</span>${a ? badge(reason(a), 'warning') : m.no.includes(n) ? badge('A décliné') : ''}</li>`;
    }).join('');
    return shell(header({ eyebrow: 'Atlas Meeting', back: 'a-venir', before: m.title, desc: long(m), actions: acts })
      + (cancelled ? note('error', 'Cette réunion a été annulée. Les participants ont été prévenus et leur créneau est libre.', btn('Retour aux réunions', 'go', { v: 'a-venir', sm: true })) : '')
      + `<div class="${cancelled ? 'cols' : 'lobby'}">${cancelled ? '' : `<div class="preview">${box}</div>`}<div class="${cancelled ? 'flat' : 'column'}"><section class="card pad"><h2>Ordre du jour</h2><ul class="list">${m.agenda.map(([t, ok]) => `<li>${ic(ok ? 'check' : 'clock')}<span class="grow">${esc(t)}</span></li>`).join('') || '<li class="muted">Aucun point prévu.</li>'}</ul>
      ${m.link ? `<h3>Élément lié</h3><p>${esc(m.link)}</p>` : ''}<div style="margin-top:20px;display:grid;gap:10px;justify-items:start">${enter}</div></section>
      <section class="card pad"><h2>Participants</h2><ul class="list">${people}</ul></section></div></div>`);
  }

  /* ── Salle ── */
  const here = (m) => (S.state === 'seul' ? [me()] : [me(), ...m.who.filter((n) => n !== me() && !absent(n, m.date) && !m.no.includes(n))]);
  function tile(n, i) {
    const off = i ? S.muted.includes(n) : !S.mic;
    const talk = i === 1 && !off;
    return `<div class="participant-tile ${talk ? 'participant-tile--speaking' : ''}" role="listitem">${!i && !S.cam ? '<span class="muted">Caméra coupée</span>' : av(n, S.share || S.state === 'partage' || S.state === 'droits' ? '' : 'xl')}
      ${!i && S.hand ? `<span class="hand ds-badge ds-badge--info">${ic('hand')}Main levée</span>` : ''}
      <span class="name">${off ? ic('mic-off') + '<span class="sr">Micro coupé, </span>' : ''}${i ? n.split(' ')[0] : 'Vous'}${talk ? '<span class="sr">, parle</span>' : ''}</span></div>`;
  }
  function room() {
    const m = cur(), p = here(m), host = m.host === me() || boss();
    const sharing = S.share || S.state === 'partage' || S.state === 'droits';
    const denied = S.state === 'droits' && !S.share;
    const screen = denied
      ? `<div class="screen"><h2>Élément hors de vos droits</h2><p class="muted">${esc(m.host)} présente un élément que vous n’avez pas le droit d’ouvrir. Demandez l’accès à votre manager.</p></div>`
      : `<div class="screen"><p class="muted">Présenté par ${S.share ? 'vous' : esc(m.host)}</p><h2>Appartement 3 pièces, Malabata</h2><p>Vente · 1 450 000 MAD · 92 m² · Tanger</p><p class="muted" style="margin-top:10px">Chaque participant ouvre l’annonce avec ses propres droits.</p><div style="margin-top:16px">${btn('Ouvrir l’annonce', 'out')}</div></div>`;
    const grid = `<div class="tiles" style="--cols:${Math.ceil(Math.sqrt(p.length))}" role="list" aria-label="Participants" ${sharing ? 'tabindex="0"' : ''}>${p.map(tile).join('')}</div>`;
    return `<main class="room" data-theme="dark"><header class="room__head"><h1 class="grow">${esc(m.title)}</h1>${badge(`${p.length} présent${p.length > 1 ? 's' : ''}`, 'info')}</header>
      <div class="room__body ${S.panel ? 'room__body--panel' : ''}"><div class="room__stage ${S.state === 'coupure' || p.length === 1 ? 'room__stage--note' : ''}">
      ${S.state === 'coupure' ? note('error', 'Connexion perdue. Nous essayons de vous reconnecter…', btn('Réessayer', 'state', { v: 'normal', sm: true })) : p.length === 1 ? note('', 'Vous êtes seul pour l’instant. Les invités ont été prévenus.') : ''}
      ${sharing ? `<div class="shared">${screen}${grid}</div>` : grid}</div>${S.panel ? panel(m, p, host) : ''}</div>
      <div class="room__bar" role="group" aria-label="Commandes de la réunion">${media()}
      ${ctl('share', 'monitor', 'Partager', { kind: S.share ? 'on' : '', pressed: S.share, extra: 'call-control--desktop' })}${ctl('hand', 'hand', 'Main', { kind: S.hand ? 'on' : '', pressed: S.hand })}
      ${ctl('panel', 'tasks', 'Suivi', { v: S.panel ? '' : 'odj', kind: S.panel ? 'on' : '', pressed: !!S.panel })}${ctl('leave', 'leave', 'Quitter', { kind: 'leave' })}</div></main>`;
  }
  const actionForm = (m) => `<form class="inline inline--action" data-f="action"><input name="t" aria-label="Nouvelle action" placeholder="Nouvelle action" maxlength="200" required><select name="who" aria-label="Responsable">${m.who.map((n) => `<option>${n}</option>`).join('')}</select><input name="due" type="date" aria-label="Échéance" value="2026-12-31" min="${TODAY}" required><button class="ds-btn ds-btn--marine">Ajouter l’action</button></form>`;
  const decisionForm = () => '<form class="inline" data-f="decision"><input name="t" aria-label="Nouvelle décision" placeholder="Nouvelle décision" maxlength="500" required><button class="ds-btn ds-btn--marine">Noter</button></form>';
  const decisions = (m) => (m.decisions.length ? `<ul class="list">${m.decisions.map((d) => `<li>${ic('check')}<span class="grow">${esc(d)}</span></li>`).join('')}</ul>` : '<p class="muted">Aucune décision notée.</p>');
  const actions = (m) => (m.actions.length ? `<ul class="list">${m.actions.map((a, i) => `<li>${av(a.who, 'sm')}<div class="grow"><p>${esc(a.t)}</p><p class="muted">${a.who} · pour le ${day(a.due, { day: 'numeric', month: 'long' })}</p></div>${i < m.sent ? badge('Dans les tâches', 'success') : ''}</li>`).join('')}</ul>` : '<p class="muted">Aucune action notée.</p>');
  function panel(m, p, host) {
    const body = {
      odj: () => `<h2>Ordre du jour</h2>${m.agenda.map(([t, ok], i) => `<label class="check"><input type="checkbox" data-c="${i}" ${ok ? 'checked' : ''}><span>${esc(t)}</span></label>`).join('')}
        ${m.link ? `<h3>Élément lié</h3><p>${esc(m.link)}</p><div style="margin-top:10px">${btn(S.share ? 'Arrêter la présentation' : 'Présenter à l’équipe', 'share', { sm: true })}</div>` : ''}
        <h3>Décisions</h3>${decisions(m)}<div style="margin-top:10px">${decisionForm()}</div><h3>Actions</h3>${actions(m)}<div style="margin-top:10px">${actionForm(m)}</div>`,
      gens: () => `<h2>Présents</h2><ul class="list">${p.map((n, i) => `<li>${av(n, 'sm')}<span class="grow">${n}${i ? '' : ' (vous)'}${n === m.host ? ', hôte' : ''}</span>${host && i && !S.muted.includes(n) ? `<button type="button" class="ds-btn ds-btn--ghost ds-btn--sm" data-a="mute" data-v="${n}" aria-label="Couper le micro de ${n}">Couper</button>` : ''}</li>`).join('')}</ul>
        ${m.who.filter((n) => !p.includes(n)).length ? `<h2 style="margin-top:20px">Pas encore là</h2><ul class="list">${m.who.filter((n) => !p.includes(n)).map((n) => `<li>${av(n, 'sm')}<span class="grow">${n}</span>${absent(n, m.date) ? badge(reason(absent(n, m.date)), 'warning') : ''}</li>`).join('')}</ul>` : ''}`,
      chat: () => `<h2>Discussion</h2><p class="muted" style="margin-bottom:12px">Les messages disparaissent à la fin de la réunion.</p><div class="thread" role="log" aria-label="Messages">${S.chat.map(([n, t]) => `<div class="${n === me() ? 'me' : ''}"><span class="hint">${n === me() ? 'Vous' : n}</span><p>${esc(t)}</p></div>`).join('')}</div><form class="inline" data-f="chat"><input name="t" aria-label="Message" placeholder="Écrire à l’équipe" maxlength="1000" required><button class="ds-btn ds-btn--marine">Envoyer</button></form>`,
    }[S.panel];
    return `<aside class="panel" aria-label="Suivi de la réunion">${tabs('Suivi de la réunion', [['odj', 'Suivi'], ['gens', 'Participants'], ['chat', 'Discussion']], S.panel, 'panel')}<div class="panel__body" tabindex="0" role="region" aria-label="Contenu du suivi">${body()}</div></aside>`;
  }

  /* ── Compte rendu ── */
  function report() {
    const src = cur(), m = S.state === 'vide' ? { ...src, decisions: [], actions: [], sent: 0, agenda: src.agenda.map(([t]) => [t, false]) } : src;
    const edit = m.host === me() || boss();
    const rest = m.who.filter((n) => !m.came.includes(n));
    const group = (t, l, extra = () => '') => (l.length ? `<h3>${t} (${l.length})</h3><ul class="list">${l.map((n) => `<li>${av(n, 'sm')}<span class="grow">${n}</span>${extra(n)}</li>`).join('')}</ul>` : '');
    const left = m.actions.length - m.sent;
    return shell(header({
      eyebrow: 'Réunions passées', back: 'passees', before: 'Compte', accent: 'rendu', desc: `${esc(m.title)} · ${long(m)}`,
      actions: edit ? btn(left ? `Ajouter ${left} action${left > 1 ? 's' : ''} aux tâches` : 'Actions dans les tâches', 'tasks', { k: 'copper', icon: 'tasks', off: left ? '' : m.actions.length ? 'Toutes les actions sont déjà dans les tâches.' : 'Aucune action à ajouter.' }) : '',
    }) + `<div class="cols"><section class="card pad"><h2>Décisions</h2>${decisions(m)}${edit ? `<div style="margin-top:12px">${decisionForm()}</div>` : ''}</section>
      <section class="card pad"><h2>Actions</h2>${actions(m)}${edit ? `<div style="margin-top:12px">${actionForm(m)}</div>` : ''}</section>
      <section class="card pad"><h2>Ordre du jour</h2><ul class="list">${m.agenda.map(([t, ok]) => `<li><span class="grow">${esc(t)}</span>${badge(ok ? 'Traité' : 'Non traité', ok ? 'success' : '')}</li>`).join('')}</ul></section>
      <section class="card pad"><h2>Présences</h2>${group('Présents', m.came)}${group('Excusés', rest.filter((n) => absent(n, m.date) || m.no.includes(n)), (n) => (absent(n, m.date) ? badge(reason(absent(n, m.date)), 'warning') : badge('A décliné')))}${group('Absents', rest.filter((n) => !absent(n, m.date) && !m.no.includes(n)))}</section></div>`);
  }

  const VIEWS = new Map([['a-venir', list], ['passees', list], ['absences', list], ['entree', lobby], ['salle', room], ['compte-rendu', report]]);

  /* ── Rendu : le focus revient sur la commande utilisée ── */
  function render() {
    const f = document.activeElement?.closest?.('[data-a]');
    const key = f && `[data-a="${f.dataset.a}"]`;
    const scroll = $('.panel__body')?.scrollTop;
    const [, states] = SCREENS[S.screen];
    if (!states[S.state]) S.state = 'normal';
    const opt = (o, on) => Object.entries(o).map(([k, l]) => `<option value="${k}" ${k === on ? 'selected' : ''}>${l}</option>`).join('');
    $('#bar').innerHTML = `<div class="mk" role="region" aria-label="Réglages de la maquette"><strong>Maquette, données de démonstration</strong>
      <label>Écran <select id="mk-screen">${opt(Object.fromEntries(Object.entries(SCREENS).map(([k, v]) => [k, v[0]])), S.screen)}</select></label>
      <label>État <select id="mk-state">${opt(states, S.state)}</select></label>
      <label>Vu par <select id="mk-role">${opt({ hote: 'Manager, hôte', agent: 'Agent, invité' }, S.role)}</select></label>
      <button type="button" data-a="theme">${document.documentElement.dataset.theme === 'dark' ? 'Thème clair' : 'Thème sombre'}</button></div>`;
    const view = VIEWS.get(S.screen);
    if (typeof view === 'function') $('#app').innerHTML = view();
    if (key) [...document.querySelectorAll(key)].find((e) => e.dataset.v === f.dataset.v || e.classList.contains('call-control'))?.focus();
    if (scroll && $('.panel__body')) $('.panel__body').scrollTop = scroll;
  }
  let timer;
  const toast = (t) => {
    ($('#dlg').open ? $('#dlg') : document.body).append($('#toast'));
    $('#toast').innerHTML = `<span>${esc(t)}</span>`;
    clearTimeout(timer);
    timer = setTimeout(() => ($('#toast').innerHTML = ''), 4000);
  };
  const go = (screen, state = 'normal') => {
    S.screen = screen; S.state = state;
    if (screen === 'compte-rendu' && cur().status !== 'ENDED') S.id = 4;
    if ((screen === 'entree' || screen === 'salle') && cur().status === 'ENDED') S.id = S.meetings.find((m) => m.status === 'LIVE')?.id ?? 2;
    if (screen === 'salle') { S.panel = innerWidth < 1024 ? '' : 'odj'; S.share = false; }
    try { history.replaceState(null, '', '#' + screen); } catch { /* aperçu sans historique */ }
    render(); scrollTo(0, 0);
  };
  function dialog(title, body, ok, submit, { k = 'marine', cancel = 'Annuler' } = {}) {
    const d = $('#dlg');
    d.innerHTML = `<form novalidate><h2 id="dlg-title">${title}</h2>${body}<footer><button type="button" class="ds-btn ds-btn--ghost" data-a="close">${cancel}</button><button class="ds-btn ds-btn--${k}">${ok}</button></footer></form>`;
    d.querySelector('form').onsubmit = (e) => {
      e.preventDefault();
      if (submit(new FormData(e.target), d) === false) return;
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
  const field = (id, label, control) => `<div class="field"><label for="${id}">${label}</label>${control}</div>`;

  function planDialog(id) {
    const m = S.meetings.find((x) => x.id === +id);
    const others = TEAM.filter((n) => n !== me());
    dialog(m ? 'Modifier la réunion' : 'Planifier une réunion', `
      ${field('p-t', 'Titre', `<input id="p-t" name="t" maxlength="120" value="${esc(m?.title ?? '')}">`)}
      <div class="trio">${field('p-d', 'Date', `<input id="p-d" name="d" type="date" min="${TODAY}" max="2027-03-28" value="${m?.date ?? '2026-12-29'}">`)}
      ${field('p-h', 'Heure', `<input id="p-h" name="h" type="time" value="${m?.time ?? '09:30'}">`)}
      ${field('p-u', 'Durée', `<select id="p-u" name="u">${[15, 30, 45, 60, 90, 120].map((n) => `<option value="${n}" ${n === (m?.dur ?? 30) ? 'selected' : ''}>${n < 60 ? n + ' min' : n === 60 ? '1 h' : n === 90 ? '1 h 30' : '2 h'}</option>`).join('')}</select>`)}</div>
      <fieldset><legend>Participants</legend>${others.map((n) => `<label class="check"><input type="checkbox" name="w" value="${n}" ${!m || m.who.includes(n) ? 'checked' : ''}><span class="grow">${n}</span><span data-n="${n}"></span></label>`).join('')}</fieldset>
      <p class="hint" id="p-hint"></p>
      ${field('p-l', 'Dossier ou annonce lié (facultatif)', `<select id="p-l" name="l"><option value="">Aucun</option>${['Annonce · Appartement 3 pièces, Malabata', 'Dossier · Recherche villa, Achakar'].map((x) => `<option ${m?.link === x ? 'selected' : ''}>${x}</option>`).join('')}</select>`)}
      ${field('p-o', 'Ordre du jour, un point par ligne', `<textarea id="p-o" name="o" rows="3">${esc(m?.agenda.map((a) => a[0]).join('\n') ?? '')}</textarea>`)}`,
    m ? 'Enregistrer' : 'Planifier', (f) => {
      const t = f.get('t').trim();
      if (!t) return fail('p-t', 'Donnez un titre à la réunion.');
      if (!f.get('d') || f.get('d') < TODAY || (f.get('d') === TODAY && f.get('h') < NOW)) return fail('p-d', 'Choisissez une date et une heure à venir.');
      const old = new Map(m?.agenda);
      const v = { title: t, date: f.get('d'), time: f.get('h'), dur: +f.get('u'), who: [me(), ...f.getAll('w')], link: f.get('l'), agenda: f.get('o').split('\n').map((x) => x.trim()).filter(Boolean).map((x) => [x, old.get(x) ?? false]) };
      if (m) Object.assign(m, v);
      else { S.meetings.push({ id: Date.now(), host: me(), status: 'PLANNED', no: [], decisions: [], actions: [], sent: 0, came: [], ...v }); S.screen = 'a-venir'; S.state = 'normal'; }
      toast(m ? 'Réunion modifiée. Les participants sont prévenus.' : 'Réunion planifiée. Les participants sont prévenus.');
    });
    const flags = () => {
      const d = $('#p-d').value, t = $('#p-h').value, dur = +$('#p-u').value;
      let n = 0;
      document.querySelectorAll('#dlg [data-n]').forEach((e) => {
        const a = absent(e.dataset.n, d), b = !a && taken(e.dataset.n, d, t, dur) && !(m && m.date === d);
        e.innerHTML = a ? badge(reason(a), 'warning') : b ? badge('Occupé', 'warning') : '';
        n += a || b ? 1 : 0;
      });
      $('#p-hint').textContent = n ? 'Vous pouvez inviter un collègue occupé ou absent : il sera prévenu et pourra décliner.' : '';
    };
    ['p-d', 'p-h', 'p-u'].forEach((i) => $('#' + i).addEventListener('change', flags));
    flags();
  }
  function absenceDialog() {
    const who = boss() ? field('a-w', 'Membre de l’équipe', `<select id="a-w" name="who">${TEAM.map((n) => `<option>${n}</option>`).join('')}</select>`) : `<input type="hidden" name="who" value="${me()}">`;
    dialog('Déclarer une absence', `${who}<div class="trio" style="grid-template-columns:repeat(2,minmax(0,1fr))">${field('a-f', 'Du', `<input id="a-f" name="from" type="date" min="${TODAY}" value="${TODAY}">`)}${field('a-t', 'Au (inclus)', `<input id="a-t" name="to" type="date" min="${TODAY}" value="${TODAY}">`)}</div>
      ${field('a-y', 'Motif', '<select id="a-y" name="why"><option>Congé</option><option>Formation</option><option>Autre</option></select>')}<p class="hint">Les collègues voient seulement « Absent ». N’indiquez pas de raison médicale : choisissez « Autre ».</p>`, 'Déclarer', (f) => {
      const a = Object.fromEntries(f);
      if (!a.to || a.to < a.from) return fail('a-t', 'La date de fin doit suivre la date de début.');
      if (S.absences.some((x) => x.who === a.who && x.from <= a.to && a.from <= x.to)) return fail('a-f', 'Une absence existe déjà sur cette période.');
      S.absences.push({ id: Date.now(), ...a }); S.state = 'normal';
      toast('Absence déclarée. Les créneaux de visite en ligne sont retirés.');
    });
  }

  const act = {
    go, out: () => toast('Hors maquette : seul Atlas Meeting est cliquable.'),
    x: () => {}, close: closeDialog, state: (v) => { S.state = v; render(); },
    theme: () => { const h = document.documentElement; h.dataset.theme = h.dataset.theme === 'dark' ? 'light' : 'dark'; render(); },
    open: (v) => { S.id = +v; go(cur().status === 'ENDED' ? 'compte-rendu' : 'entree'); },
    plan: planDialog, absence: absenceDialog,
    unabsence: (v) => { S.absences = S.absences.filter((a) => a.id !== +v); render(); toast('Absence retirée. Les créneaux de visite sont de nouveau proposés.'); },
    instant: () => {
      const id = Date.now();
      S.meetings.push({ id, title: 'Réunion instantanée', date: TODAY, time: NOW, dur: 30, who: TEAM, host: me(), status: 'LIVE', no: [], agenda: [], decisions: [], actions: [], sent: 0, came: [] });
      S.id = id; go('entree');
    },
    code: () => dialog('Rejoindre avec un code', field('c-c', 'Code de la réunion', '<input id="c-c" name="c" autocomplete="off" maxlength="12" placeholder="Exemple : K7PM-4XQD">') + '<p class="hint">Le code figure sur la page de la réunion. Il marche seulement pour les membres invités de l’agence.</p>', 'Continuer', (f) => {
      if (f.get('c').trim().toUpperCase().replace(/[\s-]/g, '') !== 'K7PM4XQD') return fail('c-c', 'Aucune réunion ne correspond à ce code. Dans la maquette : K7PM-4XQD.');
      S.id = 1; go('entree');
    }),
    cancel: () => dialog('Annuler la réunion ?', '<p>Les participants sont prévenus et leur créneau se libère. Cette action est définitive.</p>', 'Annuler la réunion', () => { cur().status = 'CANCELLED'; S.state = 'annulee'; }, { k: 'danger', cancel: 'Garder la réunion' }),
    reply: () => { const m = cur(); m.no = m.no.includes(me()) ? m.no.filter((n) => n !== me()) : [...m.no, me()]; render(); toast(m.no.includes(me()) ? 'Réunion déclinée. Votre créneau est libre.' : 'Réunion acceptée.'); },
    enter: () => { if (S.state === 'refus') S.mic = S.cam = false; go('salle'); },
    mic: () => { S.mic = !S.mic; render(); }, cam: () => { S.cam = !S.cam; render(); }, hand: () => { S.hand = !S.hand; render(); },
    share: () => { S.share = !S.share; if (S.share && innerWidth < 1024) S.panel = ''; render(); },
    panel: (v) => { S.panel = v; render(); },
    mute: (v) => { S.muted.push(v); render(); toast(`Le micro de ${v} est coupé. Seule cette personne peut le rouvrir.`); },
    leave: () => {
      const m = cur(), host = m.host === me() || boss();
      const quit = () => { S.hand = S.share = false; };
      dialog('Quitter la réunion ?', `<p>${host ? 'Les autres participants continuent sans vous.' : 'Vous pourrez revenir tant que la réunion est en cours.'}</p>${host ? '<label class="check"><input type="checkbox" name="end"><span>Terminer la réunion pour tous et ouvrir le compte rendu</span></label>' : ''}`, 'Quitter', (f) => {
        quit();
        if (f.get('end')) { m.came = here(m); m.status = 'ENDED'; S.screen = 'compte-rendu'; S.state = 'normal'; } else { S.screen = 'a-venir'; S.state = 'normal'; }
      }, { k: 'danger', cancel: 'Rester' });
    },
    tasks: () => { const m = cur(); m.sent = m.actions.length; render(); toast('Actions ajoutées aux tâches de chaque responsable.'); },
  };
  document.addEventListener('click', (e) => {
    const b = e.target.closest('[data-a]');
    if (b && b.getAttribute('aria-disabled') !== 'true') act[b.dataset.a](b.dataset.v);
  });
  document.addEventListener('change', (e) => {
    const t = e.target;
    if (t.id === 'mk-screen') { if (t.value === 'entree') S.id = 1; go(t.value); $('#mk-screen').focus(); }
    if (t.id === 'mk-state') { S.state = t.value; render(); $('#mk-state').focus(); }
    if (t.id === 'mk-role') { S.role = t.value; if (S.role === 'agent') S.meetings.forEach((m) => m.host === TEAM[1] && (m.host = TEAM[0])); render(); $('#mk-role').focus(); }
    if (t.dataset.c) cur().agenda[+t.dataset.c][1] = t.checked;
  });
  document.addEventListener('submit', (e) => {
    const k = e.target.dataset.f;
    if (!k) return;
    e.preventDefault();
    const f = new FormData(e.target), t = f.get('t').trim(), m = cur();
    if (!t) return;
    if (S.state === 'vide') { m.decisions = []; m.actions = []; m.sent = 0; S.state = 'normal'; }
    if (k === 'chat') S.chat.push([me(), t]);
    if (k === 'decision') m.decisions.push(t);
    if (k === 'action') m.actions.push({ t, who: f.get('who'), due: f.get('due') });
    render();
    $(`[data-f="${k}"] input`)?.focus();
  });
  const start = location.hash.slice(1);
  if (VIEWS.has(start)) go(start); else render();
}
