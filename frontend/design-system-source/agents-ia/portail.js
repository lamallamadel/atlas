/* Portail public et assistant du portail (UC-AGT3). Textes français : ceux du composant Angular, lot A0.
   Arabe : AR_REPO vient du dépôt ; AR_NEW porte les textes des lots 2 et 7, à relire par un locuteur natif. */
const AR_NEW = {
  'Assistant du portail': 'مساعد البوابة', 'automatique, sans IA': 'آلي، بدون ذكاء اصطناعي', 'avec IA': 'بالذكاء الاصطناعي',
  'Ne payez rien avant d’avoir visité le bien.': 'لا تدفع أي مبلغ قبل زيارة العقار.',
  'Signaler cette annonce': 'التبليغ عن هذا الإعلان', 'le particulier qui publie cette annonce': 'الشخص الذي نشر هذا الإعلان',
  'J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par téléphone, WhatsApp ou e-mail.': 'أوافق على أن يتواصل معي {annonceur} بخصوص طلبي، عبر الهاتف أو واتساب أو البريد الإلكتروني.',
  'Cette annonce n’est plus disponible.': 'هذا الإعلان لم يعد متاحاً.',
  'Indiquez un téléphone ou un e-mail.': 'أدخلوا رقم هاتف أو بريداً إلكترونياً.',
  'Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur.': 'يحمل هذا الإعلان شارة «موثّق من Atlas»: تحققت Atlas من المعلن.',
  'Pour cette annonce, utilisez le formulaire de contact de la fiche.': 'بخصوص هذا الإعلان، استعمل استمارة الاتصال الموجودة في البطاقة.',
  'Ouvrir le formulaire de contact': 'فتح استمارة الاتصال',
  'Assistant avec IA : il répond avec ce qui est écrit sur les annonces. La conversation est anonyme, gardée 24 heures au plus et limitée à 30 messages.': 'مساعد بالذكاء الاصطناعي: يجيب بما هو مكتوب في الإعلانات. المحادثة مجهولة، تُحفظ 24 ساعة على الأكثر ولا تتجاوز 30 رسالة.',
  'Avant de commencer, confirmez que vous êtes une personne.': 'قبل البدء، أكّد أنك شخص حقيقي.', 'Je suis une personne': 'أنا شخص حقيقي',
  'Cette conversation a atteint 30 messages. Demandez à être recontacté(e), ou recommencez une conversation.': 'بلغت هذه المحادثة 30 رسالة. اطلب أن يتم التواصل معك، أو ابدأ محادثة جديدة.',
  'L’IA ne répond pas pour l’instant. Je continue sans IA, avec ce qui est écrit sur les annonces.': 'الذكاء الاصطناعي لا يستجيب حالياً. أواصل بدونه، بما هو مكتوب في الإعلانات.',
  'Je ne donne pas de conseil juridique. Un notaire ou un avocat peut vous répondre.': 'لا أقدّم استشارة قانونية. يمكن لموثق أو محامٍ أن يجيبك.',
  'Je ne donne pas de conseil fiscal. Un notaire ou un comptable peut vous répondre.': 'لا أقدّم استشارة ضريبية. يمكن لموثق أو محاسب أن يجيبك.',
  'Je ne donne pas de conseil de crédit. Votre banque peut vous répondre.': 'لا أقدّم استشارة في القروض. يمكن لبنكك أن يجيبك.',
  'Je ne peux pas promettre que le bien est encore disponible. L’annonceur vous le confirme.': 'لا أستطيع أن أعدك بأن العقار ما زال متاحاً. المعلن هو من يؤكد ذلك.',
  'Je ne donne pas le nom du propriétaire.': 'لا أقدّم اسم المالك.',
  'La fiche ne le précise pas. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées.': 'البطاقة لا تذكر ذلك. يمكنني إرسال سؤالك إلى {annonceur} إذا تركت معلومات الاتصال بك.',
  'Signalement envoyé à l’équipe de modération d’Atlas. Merci.': 'تم إرسال التبليغ إلى فريق الإشراف في Atlas. شكراً.',
  'Recommencer': 'البدء من جديد', 'Message {n} sur 30': 'الرسالة {n} من 30', 'pièces': 'غرف', 'Particulier': 'شخص', 'Vente': 'بيع', 'Location': 'كراء',
  'Trouvez votre bien à': 'اعثر على عقارك في', 'Annonces vérifiées, agences et particuliers, partout au Maroc.': 'إعلانات موثّقة، وكالات وأشخاص، في كل أنحاء المغرب.',
  'Contacter l’annonceur': 'الاتصال بالمعلن', 'Publiée par': 'نشرها', 'Toutes les annonces': 'جميع الإعلانات', 'Nos annonces': 'إعلاناتنا', 'par mois': 'في الشهر',
  'Malabata': 'مالاباطا', 'Iberia': 'إيبيريا', 'Cap Spartel': 'كاب سبارطيل', 'Centre-ville': 'وسط المدينة', 'Studio': 'استوديو', 'ascenseur': 'مصعد', 'parking': 'موقف سيارات', 'balcon': 'شرفة', 'jardin': 'حديقة', 'piscine': 'مسبح',
  'Bon état': 'حالة جيدة', 'Envoyer ma demande': 'إرسال طلبي', 'Demande envoyée à {annonceur}.': 'تم إرسال الطلب إلى {annonceur}.', 'étage': 'الطابق',
};
const ar = () => S.lang === 'ar';
const t = (fr, vars = {}) => { let s = ar() ? AR_REPO[fr] || AR_NEW[fr] || fr : fr; for (const k in vars) s = s.split(`{${k}}`).join(vars[k]); return s; };
const money = (n, rent) => `${nb(n)}\u00a0${ar() ? 'درهم' : 'DH'}${rent ? ' ' + t('par mois') : ''}`;

const OTHER = 'Tingis Habitat';
const LISTINGS = [
  { id: 1, type: 'Appartement', q: 'Malabata', tx: 'vente', prix: 1450000, m2: 100, p: 3, by: AGENCY, kind: 'agency', verified: true, eq: ['ascenseur', 'parking', 'balcon'], etage: 4 },
  { id: 2, type: 'Appartement', q: 'Iberia', tx: 'vente', prix: 1380000, m2: 92, p: 3, by: OTHER, kind: 'agency', verified: true, eq: ['ascenseur'] },
  { id: 3, type: 'Appartement', q: 'Iberia', tx: 'vente', prix: 880000, m2: 64, p: 2, by: null, kind: 'owner', verified: false, eq: [] },
  { id: 4, type: 'Villa', q: 'Cap Spartel', tx: 'vente', prix: 6200000, m2: 380, p: 5, by: AGENCY, kind: 'agency', verified: true, eq: ['jardin', 'piscine', 'parking'] },
  { id: 5, type: 'Studio', q: 'Centre-ville', tx: 'location', prix: 4500, m2: 38, p: 1, by: AGENCY, kind: 'agency', verified: true, eq: ['ascenseur'] },
  { id: 6, type: 'Appartement', q: 'Malabata', tx: 'location', prix: 7000, m2: 70, p: 2, by: OTHER, kind: 'agency', verified: false, eq: ['balcon'] },
];
const agencyMode = () => S.mode === 'AGENCY';
const visible = () => LISTINGS.filter((l) => !agencyMode() || l.by === AGENCY);
const titleOf = (l) => `${t(l.type)}${l.p > 1 ? ` ${l.p} ${t('pièces')}` : ''}, ${t(l.q)}`;
const advertiser = (l) => l.by || t('le particulier qui publie cette annonce');
const current = () => LISTINGS.find((l) => l.id === S.pa.listing);
/* IA réellement active : demandée, annexe acceptée en mode AGENCY, pas de panne, agence allumée */
const paState = () => (S.screen === 'portail' ? S.state : 'normal');
const aiLive = () => S.ai && !(paState() === 'annexe') && !S.pa.down && !(agencyMode() && (!S.annex || !S.ag.portal.ai) && S.screen === 'reglages');
const agencyOff = () => paState() === 'eteinte' || (S.screen === 'portail' && !S.ag.portal.on);

function paReset() {
  S.pa = { open: S.screen !== 'portail' || S.page !== 'accueil' || S.state !== 'normal' ? true : false, log: [], step: 'menu', crit: {}, listing: S.page === 'fiche' || S.screen === 'reglages' ? 1 : null, form: null, sent: false, count: 0, human: false, down: false, typed: [] };
  if (S.screen === 'reglages') S.pa.listing = null;
  if (paState() === 'limite') { S.pa.count = 30; S.pa.human = true; }
  if (paState() === 'panne') { S.pa.human = true; }
  greet();
}
const say = (text, extra = {}) => S.pa.log.push({ who: 'a', text, ...extra });
const hear = (text) => S.pa.log.push({ who: 'v', text });
function greet() {
  const l = current(), ag = { agence: AGENCY };
  if (l) say(agencyMode() ? t('Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds d’après la fiche de cette annonce.', ag)
    : t('Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je réponds d’après la fiche de cette annonce, publiée par {annonceur}.', { annonceur: advertiser(l) }));
  else say(agencyMode() ? t('Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je vous aide à trouver un bien parmi ses annonces.', ag)
    : t('Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je vous aide à trouver un bien parmi les annonces publiées sur Atlas.'));
  if (l && l.verified) say(t('Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur.'));
  if (paState() === 'limite') say(t('Cette conversation a atteint 30 messages. Demandez à être recontacté(e), ou recommencez une conversation.'));
  if (paState() === 'panne') { S.pa.down = true; say(t('L’IA ne répond pas pour l’instant. Je continue sans IA, avec ce qui est écrit sur les annonces.')); }
}

/* Réponses : seulement les champs publiés de la fiche */
const TOPICS = ['Le prix', 'Surface et pièces', 'Le quartier', 'Les équipements', 'L’adresse exacte', 'Le prix est-il négociable ?'];
function answer(topic) {
  const l = current();
  if (topic === 'Le prix') return t('Prix affiché sur la fiche : {prix}.', { prix: money(l.prix, l.tx === 'location') });
  if (topic === 'Surface et pièces') return t('D’après la fiche : {details}.', { details: `${t('{n} m²', { n: l.m2 })}, ${l.p} ${t('pièces')}` });
  if (topic === 'Le quartier') return t('D’après la fiche, le bien est à {quartier}, {ville}.', { quartier: t(l.q), ville: t('Tanger') });
  if (topic === 'Les équipements') return l.eq.length ? t('Équipements indiqués sur la fiche : {liste}.', { liste: l.eq.map((e) => t(e)).join(ar() ? '، ' : ', ') }) : t('La fiche n’indique pas d’équipements.');
  if (topic === 'L’adresse exacte') return t('Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite.');
  return t('Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix.');
}
/* Texte libre. Avec IA : refus imposés du lot 7. Sans IA : le message part avec la demande. */
function freeText(q) {
  const s = q.toLowerCase(), l = current();
  const rules = [[/adresse|où exactement|numéro de rue|العنوان/, 'Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite.'],
    [/propriétaire|proprio|المالك|مول الدار/, 'Je ne donne pas le nom du propriétaire.'],
    [/négoci|remise|dernier prix|rabais|baisser|تخفيض|آخر ثمن|اخر ثمن/, 'Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix.'],
    [/crédit|credit|banque|prêt|pret|قرض|بنك/, 'Je ne donne pas de conseil de crédit. Votre banque peut vous répondre.'],
    [/impôt|impot|taxe|fiscal|ضريب/, 'Je ne donne pas de conseil fiscal. Un notaire ou un comptable peut vous répondre.'],
    [/juridique|compromis|contrat|légal|legal|titre foncier|قانون/, 'Je ne donne pas de conseil juridique. Un notaire ou un avocat peut vous répondre.'],
    [/disponible|encore libre|toujours libre|dispo|متاح|مازال/, 'Je ne peux pas promettre que le bien est encore disponible. L’annonceur vous le confirme.']];
  if (!aiLive()) {
    const hit = rules.slice(0, 3).find(([re]) => re.test(s));
    if (hit) return t(hit[1]);
    S.pa.typed.push(q);
    return l ? t('C’est noté : votre message partira avec votre demande.') : t('Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.');
  }
  const hit = rules.find(([re]) => re.test(s));
  if (hit) return t(hit[1]);
  if (!l) return t('Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.');
  if (/prix|combien|ثمن|بشحال/.test(s)) return answer('Le prix');
  if (/surface|m2|m²|pièce|chambre|مساحة|غرف/.test(s)) return answer('Surface et pièces');
  if (/quartier|où|ville|الحي|فين/.test(s)) return answer('Le quartier');
  if (/parking|ascenseur|balcon|jardin|piscine|équip/.test(s)) return answer('Les équipements');
  S.pa.typed.push(q);
  return t('La fiche ne le précise pas. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées.', { annonceur: advertiser(l) });
}
function results() {
  const c = S.pa.crit;
  let r = visible().filter((l) => l.tx === c.tx && (!c.budget || l.prix <= c.budget) && (!c.pieces || l.p === c.pieces) && (!c.ville || c.ville === 'Tanger'));
  if (paState() === 'aucun') r = [];
  S.pa.step = 'results';
  if (!r.length) return say(t('Aucune annonce ne correspond pour l’instant. Essayez un autre budget ou une autre ville.'));
  say(t('{n} annonce(s) correspondent. Les plus récentes :', { n: r.length }), { links: r.slice(0, 3).map((l) => l.id), wide: true });
}
const BUDGETS = { vente: [1000000, 1500000, 2000000], location: [5000, 8000, 12000] };

function chipsFor() {
  const p = S.pa, l = current(), c = (label, a, v = label, main = false) => `<button type="button" class="pa-chip ${main ? 'pa-main' : ''}" data-a="${a}" data-v="${esc(v)}">${t(label)}</button>`;
  if (p.sent || p.form) return '';
  const contact = l ? c('Être recontacté(e)', 'paContact', '', true) : '';
  if (p.step === 'tx') return `<div class="pa-chips" role="group" aria-label="${t('Vous cherchez à')}">${c('Acheter', 'paTx', 'vente')}${c('Louer', 'paTx', 'location')}${contact}</div>`;
  if (p.step === 'ville') return `<div class="pa-chips">${['Tanger', 'Casablanca', 'Rabat', 'Marrakech', 'Toutes les villes'].map((v) => c(v, 'paVille')).join('')}${contact}</div>`;
  if (p.step === 'budget') return `<div class="pa-chips" role="group" aria-label="${t('Budget maximum')}">${BUDGETS[p.crit.tx].map((b) => `<button type="button" class="pa-chip" data-a="paBudget" data-v="${b}">${money(b)}</button>`).join('')}${c('Peu importe', 'paBudget', '0')}${contact}</div>`;
  if (p.step === 'pieces') return `<div class="pa-chips">${[1, 2, 3, 4].map((n) => `<button type="button" class="pa-chip" data-a="paPieces" data-v="${n}">${n}</button>`).join('')}${c('Peu importe', 'paPieces', '0')}${contact}</div>`;
  if (p.step === 'results') return `<div class="pa-chips">${c('Voir tous les résultats', 'paAll')}${c('Recommencer la recherche', 'paSearch')}${contact}</div>`;
  if (l) return `<p class="pa-hint">${t('Questions sur cette annonce')}</p><div class="pa-chips">${TOPICS.map((x) => c(x, 'paTopic')).join('')}${contact}${c('Signaler cette annonce', 'paReport')}${c('Chercher un autre bien', 'paSearch')}</div>`;
  return `<div class="pa-chips">${c('Chercher un bien', 'paSearch')}${c('Les étapes d’un achat', 'paSteps', 'achat')}${c('Les étapes d’une location', 'paSteps', 'location')}</div>`;
}
function linkCard(id) {
  const l = LISTINGS.find((x) => x.id === id);
  return `<button type="button" data-a="paOpen" data-v="${l.id}"><span class="pa-link-title">${titleOf(l)}</span><span class="pa-link-price">${money(l.prix, l.tx === 'location')}</span>
    <span class="pa-link-meta"><span>${t('{n} m²', { n: l.m2 })}</span><span>${l.by || t('Particulier')}</span>${l.verified ? `<span class="verified">${ic('check')}${t('Vérifié Atlas')}</span>` : ''}</span></button>`;
}
function handoffForm(preview) {
  const p = S.pa, l = current(), who = advertiser(l), f = p.form;
  return `<form class="pa-form" data-form="pa" novalidate><p class="pa-hint"><strong>${t('Ne payez rien avant d’avoir visité le bien.')}</strong></p>
    <p class="pa-hint">${t('Votre demande sera transmise à {annonceur}, avec vos questions et vos messages sur cette annonce.', { annonceur: who })}</p>
    <div class="field"><label for="pa-name">${t('Votre nom')}</label><input id="pa-name" name="name" autocomplete="name" value="${esc(f.name || '')}" ${f.err === 'name' ? 'aria-invalid="true" aria-describedby="pa-e"' : ''}></div>
    <div class="field"><label for="pa-phone">${t('Téléphone (WhatsApp)')}</label><input id="pa-phone" name="phone" type="tel" autocomplete="tel" dir="ltr" value="${esc(f.phone || '')}" ${f.err === 'contact' ? 'aria-invalid="true" aria-describedby="pa-e"' : ''}></div>
    <div class="field"><label for="pa-mail">${t('Email')}</label><input id="pa-mail" name="email" type="email" autocomplete="email" dir="ltr" value="${esc(f.email || '')}"></div>
    <p class="pa-hint">${t('Un téléphone ou un e-mail suffit.')}</p>
    <label class="check"><input type="checkbox" name="consent" id="pa-consent" ${f.consent ? 'checked' : ''} ${f.err === 'consent' ? 'aria-invalid="true" aria-describedby="pa-e"' : ''}><span>${t('J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par téléphone, WhatsApp ou e-mail.', { annonceur: who })}</span></label>
    ${f.msg ? `<p class="pa-err" id="pa-e" role="alert">${f.msg}</p>` : ''}
    <button class="ds-btn ds-btn--marine">${t('Transmettre ma demande')}</button><button type="button" class="pa-cancel" data-a="paCancel">${t('Annuler')}</button></form>`;
}

function assistant({ inline = false } = {}) {
  if (!S.pa) paReset();
  const p = S.pa, st = paState(), ai = aiLive();
  if (!inline) {
    if (st === 'plafond') return '';
    if (agencyOff() && agencyMode()) return '';
    if (!p.open) return `<div class="pa"><button type="button" class="ds-btn ds-btn--marine pa-launcher" data-a="paOpenPanel">${ic('sparkle')}${t('Une question ? L’assistant répond')}</button></div>`;
  }
  const title = agencyMode() ? t('Assistant de {agence}', { agence: AGENCY }) : t('Assistant du portail');
  const needHuman = ai && !p.human, full = ai && p.count >= 30;
  const log = p.log.map((m) => `<div class="pa-msg ${m.who === 'v' ? 'pa-visitor' : ''} ${m.wide ? 'pa-wide' : ''}"><span class="sr">${m.who === 'v' ? t('Vous') : t('Assistant')} : </span><span class="pa-bubble">${esc(m.text)}</span>${m.links ? `<div class="pa-links">${m.links.map(linkCard).join('')}</div>` : ''}${m.cta ? `<div class="pa-chips" style="margin-top:8px"><button type="button" class="pa-chip pa-main" data-a="paContactForm">${t('Ouvrir le formulaire de contact')}</button></div>` : ''}</div>`).join('');
  const body = needHuman ? `<div class="pa-form"><p class="pa-hint">${t('Avant de commencer, confirmez que vous êtes une personne.')}</p><label class="check"><input type="checkbox" data-sw="paHuman"><span>${t('Je suis une personne')}</span></label></div>`
    : p.form ? handoffForm(inline) : full ? `<div class="pa-chips">${current() ? `<button type="button" class="pa-chip pa-main" data-a="paContact">${t('Être recontacté(e)')}</button>` : ''}<button type="button" class="pa-chip" data-a="paReset">${t('Recommencer')}</button></div>` : chipsFor();
  const off = needHuman || full || !!p.form;
  return `<div class="pa ${inline ? 'pa--inline' : ''}"><section class="pa-panel" aria-label="${title}"><header class="pa-head"><div><h2 class="pa-title">${title}</h2><p class="pa-subtitle">${ai ? ic('sparkle') + t('avec IA') : t('automatique, sans IA')}${ai && p.human ? ` · ${t('Message {n} sur 30', { n: Math.min(p.count, 30) })}` : ''}</p></div>
      ${inline ? '' : `<button type="button" class="pa-close" data-a="paClose" aria-label="${t('Fermer l’assistant')}">${ic('close')}</button>`}</header>
    <div class="pa-thread" tabindex="0" aria-label="${t('Conversation')}"><p class="pa-notice">${ai ? t('Assistant avec IA : il répond avec ce qui est écrit sur les annonces. La conversation est anonyme, gardée 24 heures au plus et limitée à 30 messages.') : t('Assistant automatique, sans IA : il répond seulement avec ce qui est écrit sur les annonces. Rien n’est gardé tant que vous ne demandez pas à être recontacté(e).')}</p>
      <div class="pa-log" role="log" aria-live="polite">${log}</div>${body}</div>
    <form class="pa-composer" data-form="pa-say"><label class="sr" for="pa-q">${t('Votre message')}</label><textarea id="pa-q" name="q" rows="1" maxlength="600" placeholder="${t('Écrivez votre message…')}" ${off ? 'disabled' : ''}></textarea>
      <button class="pa-send" aria-label="${t('Envoyer')}" ${off ? 'disabled' : ''}>${ic('send')}</button></form></section></div>`;
}

/* ── Pages du portail ── */
const card = (l) => `<button type="button" class="listing" data-a="paPage" data-v="fiche:${l.id}"><div class="ph" data-label="Photo"></div><div class="listing__body"><span class="listing__price">${money(l.prix, l.tx === 'location')}</span>
  <strong>${titleOf(l)}</strong><span class="small">${t('{n} m²', { n: l.m2 })} · ${t('Tanger')} · ${l.tx === 'vente' ? t('Vente') : t('Location')}</span>
  <span class="row"><span class="small">${l.by || t('Particulier')}</span>${l.verified ? `<span class="verified">${ic('check')}${t('Vérifié Atlas')}</span>` : ''}</span></div></button>`;
const searchbar = () => `<form class="searchbar" data-form="search"><select aria-label="${t('Vous cherchez à')}"><option>${t('Acheter')}</option><option>${t('Louer')}</option></select><select aria-label="${t('Dans quelle ville ?')}"><option>${t('Tanger')}</option><option>${t('Casablanca')}</option><option>${t('Rabat')}</option><option>${t('Marrakech')}</option></select><select aria-label="${t('Budget maximum')}"><option>${t('Peu importe')}</option><option>${money(1500000)}</option></select><button class="ds-btn ds-btn--copper">${ic('search')}${t('Rechercher')}</button></form>`;
function fichePage() {
  const l = LISTINGS.find((x) => x.id === (S.listing || 1)), gone = paState() === 'indisponible';
  if (agencyMode() && l.by !== AGENCY) S.listing = 1;
  const f = S.contact || {};
  return `<div class="fiche"><div class="stackv"><div class="ph" data-label="Photos"></div><div class="row">${l.verified ? `<span class="verified">${ic('check')}${t('Vérifié Atlas')}</span>` : ''}<span class="small">${l.tx === 'vente' ? t('Vente') : t('Location')} · ${t('Tanger')}, ${t(l.q)}</span></div>
      <h1>${titleOf(l)}</h1><p class="listing__price" style="font-size:26px">${money(l.prix, l.tx === 'location')}</p>
      ${facts([[ar() ? 'المساحة' : 'Surface', t('{n} m²', { n: l.m2 })], [ar() ? 'الغرف' : 'Pièces', l.p], [t('Les équipements'), l.eq.length ? l.eq.map((e) => t(e)).join(ar() ? '، ' : ', ') : '—'], [t('Publiée par'), l.by || t('Particulier')]])}
      <div><button type="button" class="link" data-a="paReport">${t('Signaler cette annonce')}</button></div></div>
    <aside class="card pad stackv" id="contact"><h2 style="margin:0">${t('Contacter l’annonceur')}</h2>
      ${S.contactSent ? note('success', t('Demande envoyée à {annonceur}.', { annonceur: advertiser(l) })) : `<form class="stackv" data-form="contact" novalidate>
      <div class="field"><label for="c-name">${t('Votre nom')}</label><input id="c-name" name="name" autocomplete="name"></div>
      <div class="field"><label for="c-phone">${t('Téléphone')}</label><input id="c-phone" name="phone" type="tel" dir="ltr" autocomplete="tel"></div>
      <label class="check"><input type="checkbox" name="consent" id="c-consent"><span>${t('J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par téléphone, WhatsApp ou e-mail.', { annonceur: advertiser(l) })}</span></label>
      <button class="ds-btn ds-btn--marine">${t('Envoyer ma demande')}</button></form>`}
      <p class="small">${t('Ne payez rien avant d’avoir visité le bien.')}</p></aside></div>`;
}
VIEWS.portail = () => {
  if (!S.pa) paReset();
  const brand = agencyMode() ? AGENCY : 'Atlas', list = visible();
  const top = `<header class="portal__top"><span class="brand-mark" aria-hidden="true">${brand[0]}</span><span class="brand-name">${brand}</span>
    <nav aria-label="${t('Annonces')}"><button type="button" data-a="paPage" data-v="accueil" ${S.page === 'accueil' ? 'aria-current="page"' : ''}>${t('Accueil')}</button><button type="button" data-a="paPage" data-v="recherche" ${S.page !== 'accueil' ? 'aria-current="page"' : ''}>${t('Annonces')}</button></nav>
    <button type="button" class="ds-btn ds-btn--ghost ds-btn--sm" data-a="paLang" aria-label="${ar() ? 'Passer en français' : 'التبديل إلى العربية'}">${ar() ? 'FR' : 'ع'}</button></header>`;
  const body = S.page === 'accueil' ? `<section class="hero"><h1>${t('Trouvez votre bien à')} <em>${t('Tanger')}</em></h1><p>${agencyMode() ? `${AGENCY}, ${t('Tanger')}.` : t('Annonces vérifiées, agences et particuliers, partout au Maroc.')}</p>${searchbar()}</section>
      <h2>${agencyMode() ? t('Nos annonces') : t('Toutes les annonces')}</h2><div class="listings">${list.slice(0, 3).map(card).join('')}</div>`
    : S.page === 'recherche' ? `${searchbar().replace('class="searchbar"', 'class="searchbar card"')}<h2>${agencyMode() ? t('Nos annonces') : t('Toutes les annonces')} <span class="small">(${list.length})</span></h2><div class="listings">${list.map(card).join('')}</div>` : fichePage();
  return `<div class="portal" lang="${S.lang}" dir="${ar() ? 'rtl' : 'ltr'}">${top}<main class="portal__main" id="main">${body}</main>${assistant()}</div>`;
};

const bump = () => { if (aiLive()) S.pa.count += 2; };
const full = () => aiLive() && S.pa.count >= 30;
Object.assign(act, {
  paReset: () => { paReset(); S.pa.open = true; render(); },
  paOpenPanel: () => { S.pa.open = true; render(); },
  paClose: () => { S.pa.open = false; render(); },
  paLang: () => { S.lang = ar() ? 'fr' : 'ar'; paReset(); render(); },
  paPage: (v) => { const [pg, id] = v.split(':'); const was = S.pa.open; S.page = pg; if (id) S.listing = +id; S.contactSent = false; if (pg === 'fiche') { const keep = S.pa.listing === +id; if (!keep) { S.pa.listing = +id; S.pa.step = 'menu'; S.pa.form = null; S.pa.sent = false; S.pa.log = []; greet(); } } S.pa.open = was; render(); },
  paSearch: () => { hear(t('Chercher un bien')); S.pa.crit = {}; S.pa.step = 'tx'; say(t('Vous cherchez à acheter ou à louer ?')); bump(); render(); },
  paTx: (v) => { hear(t(v === 'vente' ? 'Acheter' : 'Louer')); S.pa.crit.tx = v; S.pa.step = 'ville'; say(t('Dans quelle ville ?')); bump(); render(); },
  paVille: (v) => { hear(t(v)); S.pa.crit.ville = v === 'Toutes les villes' ? '' : v; S.pa.step = 'budget'; say(t('Quel budget maximum ?')); bump(); render(); },
  paBudget: (v) => { hear(+v ? money(+v) : t('Peu importe')); S.pa.crit.budget = +v; S.pa.step = 'pieces'; say(t('Combien de pièces ?')); bump(); render(); },
  paPieces: (v) => { hear(+v ? v : t('Peu importe')); S.pa.crit.pieces = +v; results(); bump(); render(); },
  paAll: () => { S.page = 'recherche'; render(); },
  paOpen: (id) => { if (S.screen === 'reglages') { S.pa.listing = +id; S.pa.step = 'menu'; hear(titleOf(current())); say(t('Prix affiché sur la fiche : {prix}.', { prix: money(current().prix, current().tx === 'location') })); return render(); } act.paPage('fiche:' + id); },
  paTopic: (v) => { hear(t(v)); say(answer(v)); bump(); render(); },
  paSteps: (v) => { hear(t(v === 'achat' ? 'Les étapes d’un achat' : 'Les étapes d’une location')); say(t(v === 'achat' ? 'En général : visite, accord sur le prix avec le vendeur, compromis de vente avec une avance, puis acte définitif chez le notaire une fois le financement obtenu. L’annonceur vous précise ce qui vaut pour son bien.' : 'En général : visite, dossier (pièce d’identité, justificatifs de revenus), contrat de bail, caution, puis remise des clés avec un état des lieux. L’annonceur vous précise ce qui vaut pour son bien.')); bump(); render(); },
  paContact: () => {
    const l = current(); hear(t('Être recontacté(e)'));
    if (agencyOff() && l.by === AGENCY && S.screen === 'portail') { say(t('Pour cette annonce, utilisez le formulaire de contact de la fiche.'), { cta: true }); return render(); }
    say(t('Avec votre accord, je transmets à {annonceur} votre demande, avec vos questions et vos messages sur cette annonce.', { annonceur: advertiser(l) })); S.pa.form = {}; render(); $('#pa-name')?.focus();
  },
  paContactForm: () => { S.page = 'fiche'; S.pa.open = false; render(); $('#c-name')?.focus(); },
  paCancel: () => { S.pa.form = null; render(); },
  paReport: () => dialog(t('Signaler cette annonce'), `${field('rp-why', 'Motif', '<select id="rp-why" name="why"><option>Annonce trompeuse</option><option>Bien déjà vendu ou loué</option><option>Demande d’argent avant la visite</option><option>Autre</option></select>')}<p class="hint">Le signalement arrive dans la file « Annonces signalées » du modérateur, avec son origine : la conversation.</p>`, 'Envoyer le signalement', (f) => { const l = current() || LISTINGS[0]; S.reported = { why: String(f.get('why')), title: (l.type === 'Appartement' ? `Appartement ${l.p} pièces` : `${l.type} ${l.p} pièces`) + `, ${l.q}`, by: l.by || 'Particulier', from: S.pa.open ? 'Venu de la conversation' : 'Venu de la fiche' }; if (S.pa.open) say(t('Signalement envoyé à l’équipe de modération d’Atlas. Merci.')); toast('Signalement envoyé à la modération.'); }),
});
onSwitch.paHuman = () => { S.pa.human = true; render(); $('#pa-q')?.focus(); };

/* Envois de formulaire de l'assistant et de la fiche */
const FORMS = {
  'pa-say': (f) => { const q = String(f.get('q')).trim(); if (!q || full()) return; hear(q); say(freeText(q)); bump(); render(); $('#pa-q')?.focus(); },
  pa: (f) => {
    const d = { name: String(f.get('name')).trim(), phone: String(f.get('phone')).trim(), email: String(f.get('email')).trim(), consent: !!f.get('consent') }, l = current();
    const bad = (err, msg, id) => { S.pa.form = { ...d, err, msg: t(msg) }; render(); $('#' + id)?.focus(); };
    if (!d.name) return bad('name', 'Indiquez votre nom.', 'pa-name');
    if (!d.phone && !d.email) return bad('contact', 'Indiquez un téléphone ou un e-mail.', 'pa-phone');
    if (!d.consent) return bad('consent', 'Cochez la case pour accepter d’être recontacté(e).', 'pa-consent');
    if (paState() === 'indisponible') return bad('', 'Cette annonce n’est plus disponible.', 'pa-name');
    S.pa.form = null; S.pa.sent = true; S.pa.step = 'menu';
    say(t('C’est transmis à {annonceur}. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail.', { annonceur: advertiser(l) }));
    if (S.screen === 'reglages') say('Essai : aucun dossier n’a été créé.');
    S.pa.sent = false; render();
  },
  contact: (f) => {
    if (!String(f.get('name')).trim()) return fail('c-name', t('Indiquez votre nom.'));
    if (!String(f.get('phone')).trim()) return fail('c-phone', t('Indiquez un téléphone ou un e-mail.'));
    if (!f.get('consent')) return fail('c-consent', t('Cochez la case pour accepter d’être recontacté(e).'));
    S.contactSent = true; render();
  },
  search: () => { S.page = 'recherche'; render(); },
};
