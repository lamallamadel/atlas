import { LEGAL_SLUGS } from '../pages/legal/legal.routes';

/**
 * Traductions arabes de la vitrine (/biz) : en-tête, pied de page, accueil, tarifs, demande de
 * démo et contact. Même principe que {@link PORTAL_AR} : la clé est le texte source français
 * exact, la valeur est en arabe standard moderne, chiffres occidentaux comme au Maroc. Les noms
 * Atlas Immobilier, WhatsApp, Mubawab, Avito et les noms des paliers (Essentiel, Agence, Réseau)
 * restent en lettres latines.
 *
 * Traduction faite sans relecture par une personne de langue maternelle arabe : à faire relire
 * avant de l'annoncer.
 *
 * Les pages qui ne sont pas listées dans {@link VITRINE_AR_PAGES} restent en français ; une note
 * en arabe le dit en haut de la page. Une clé déjà présente dans {@link PORTAL_AR} n'est pas
 * répétée ici.
 */
export const VITRINE_AR: Record<string, string> = {
  'Agences': 'الوكالات',
  'Promoteurs': 'المنعشون العقاريون',
  'Fonctions': 'الوظائف',
  'Intégrations': 'التكاملات',
  'Tarifs': 'الأسعار',
  'Contact': 'اتصل بنا',
  'Portail annonces': 'بوابة الإعلانات',
  'Portail annonces →': 'بوابة الإعلانات ←',
  'Essai gratuit': 'تجربة مجانية',
  'Essai gratuit 14 jours': 'تجربة مجانية لمدة 14 يومًا',
  'Mode clair': 'الوضع الفاتح',
  'Mode sombre': 'الوضع الداكن',
  'Menu mobile': 'قائمة الهاتف',
  'La plateforme digitale de l\'immobilier professionnel au Maroc. CRM, portail, rendez-vous.':
    'المنصة الرقمية للعقار المهني في المغرب: إدارة العملاء، بوابة إعلانات، مواعيد.',
  'Solutions': 'الحلول',
  'Directeur d’agence': 'مدير الوكالة',
  'Agent': 'الوكيل العقاري',
  'Ressources': 'الموارد',
  'Centre d’aide': 'مركز المساعدة',
  'Formation à l’outil': 'التكوين على الأداة',
  'Cours CRM': 'دروس في إدارة العملاء',
  'Nouveautés': 'المستجدات',
  'Changer d’outil': 'تغيير الأداة',
  'Sécurité et données': 'الأمان والبيانات',
  'Conditions d’utilisation': 'شروط الاستخدام',
  'Conditions d’abonnement': 'شروط الاشتراك',
  'Cookies': 'ملفات تعريف الارتباط',
  'Le CRM des agences immobilières au Maroc': 'نظام إدارة العملاء للوكالات العقارية في المغرب',
  'Plus de mandats, moins de leads perdus,': 'تفويضات أكثر، وعملاء محتملون أقل ضياعًا،',
  'toute l\'équipe sur WhatsApp': 'والفريق كله على WhatsApp',
  'Chaque demande devient un dossier, attribué à un agent et relancé à temps. Vos échanges WhatsApp restent dans le dossier, et la bourse aux mandats vous amène les propriétaires de votre ville.':
    'كل طلب يتحول إلى ملف يُسنَد إلى وكيل وتُتابَع مراحله في وقتها. تبقى محادثاتكم على WhatsApp داخل الملف، وتجلب لكم بورصة التفويضات ملاك العقارات في مدينتكم.',
  'Essayer 14 jours gratuitement': 'جرّبوا مجانًا لمدة 14 يومًا',
  'Demander une démo gratuite': 'اطلبوا عرضًا توضيحيًا مجانيًا',
  'Voir les tarifs': 'الاطلاع على الأسعار',
  '14 jours gratuits · Sans carte bancaire · Sans engagement':
    '14 يومًا مجانًا · دون بطاقة بنكية · دون التزام',
  'Démo personnalisée · Sans engagement · Réponse sous 24h': 'عرض توضيحي مخصص · دون التزام · رد خلال 24 ساعة',
  'Profils cibles': 'لمن صُمّم',
  'Fait pour les pros de l\'immo': 'مصمَّم لمهنيي العقار',
  'Atlas Immobilier s\'adapte à votre métier, quelle que soit votre structure.':
    'يتكيّف Atlas Immobilier مع مهنتكم، أيًّا كان حجم مؤسستكم.',
  'Agences immobilières': 'الوكالات العقارية',
  'Centralisez vos annonces, gérez vos agents et suivez vos leads depuis un tableau de bord unifié.':
    'اجمعوا إعلاناتكم في مكان واحد، وسيّروا وكلاءكم، وتابعوا عملاءكم المحتملين من لوحة قيادة موحّدة.',
  'Découvrir →': 'اكتشفوا ←',
  'Gérez vos programmes immobiliers, diffusez vos lots disponibles et collectez les réservations en ligne.':
    'سيّروا مشاريعكم العقارية، وانشروا الوحدات المتاحة، واستقبلوا الحجوزات عبر الإنترنت.',
  'Agents indépendants': 'الوكلاء المستقلون',
  'Publiez vos annonces, gérez vos rendez-vous et développez votre réputation professionnelle en ligne.':
    'انشروا إعلاناتكم، ونظّموا مواعيدكم، وطوّروا سمعتكم المهنية عبر الإنترنت.',
  'Bientôt →': 'قريبًا ←',
  'Vous êtes :': 'أنتم:',
  'Pages par rôle': 'صفحات حسب الدور',
  'Promoteur': 'منعش عقاري',
  'Voir toutes les fonctions': 'عرض جميع الوظائف',
  'Ce que vous y gagnez': 'ما الذي تربحونه',
  'Moins de temps perdu, plus d\'affaires conclues': 'وقت ضائع أقل، وصفقات منجزة أكثر',
  'Toutes ces fonctions sont incluses dans chaque palier.': 'جميع هذه الوظائف مشمولة في كل باقة.',
  'Aucun lead oublié': 'لا عميل محتمل منسي',
  'Chaque demande crée un dossier, attribué automatiquement à un agent, avec ses relances et ses rendez-vous.':
    'كل طلب يُنشئ ملفًا يُسنَد تلقائيًا إلى وكيل، مع تذكيراته ومواعيده.',
  'WhatsApp dans le dossier': 'WhatsApp داخل الملف',
  'Toute l’équipe écrit au client sur WhatsApp Business, et l’historique reste dans son dossier.':
    'يراسل الفريق كله العميل عبر WhatsApp Business، ويبقى سجل المحادثة في ملفه.',
  'Des mandats en plus': 'تفويضات إضافية',
  'La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence.':
    'تعرض عليكم بورصة التفويضات ملاك العقارات في مدينتكم الذين يبحثون عن وكالة.',
  'Des visites sans aller-retour': 'زيارات دون أخذ ورد',
  'Les clients réservent une visite en ligne, et chaque rendez-vous s’exporte vers votre agenda.':
    'يحجز العملاء زيارتهم عبر الإنترنت، ويُصدَّر كل موعد إلى أجندتكم.',
  'Une agence qui inspire confiance': 'وكالة تبعث على الثقة',
  'Badge Pro Vérifié et page de votre agence sur le portail Atlas Immobilier.':
    'شارة «مهني موثَّق» وصفحة لوكالتكم على بوابة Atlas Immobilier.',
  'Une équipe pilotée': 'فريق تحت القيادة',
  'Tableau de bord, rapports envoyés par e-mail et gagnés / perdus, pour voir ce qui marche.':
    'لوحة قيادة، وتقارير تصل بالبريد الإلكتروني، وصفقات رابحة وخاسرة، لتعرفوا ما الذي ينجح.',
  'Commencer': 'ابدؤوا',
  'Voyez ce qu\'Atlas Immobilier change pour votre agence':
    'اكتشفوا ما الذي يغيّره Atlas Immobilier في وكالتكم',
  '14 jours d\'essai gratuit, sans carte bancaire. Ou une démo avec notre équipe, si vous préférez.':
    '14 يومًا من التجربة المجانية دون بطاقة بنكية، أو عرض توضيحي مع فريقنا إن فضّلتم.',
  'Démo gratuite et personnalisée, sans engagement.': 'عرض توضيحي مجاني ومخصص، دون التزام.',
  'Essayer 14 jours': 'جرّبوا 14 يومًا',
  'Demander ma démo': 'اطلبوا عرضكم التوضيحي',
  'Annonces publiées': 'إعلان منشور',
  'Fait pour le Maroc': 'مصمَّم للمغرب',
  'Pensé pour la façon dont on travaille ici': 'مصمَّم على طريقة العمل هنا',
  'WhatsApp officiel': 'WhatsApp الرسمي',
  'WhatsApp Business par l’API officielle de Meta, dans le dossier de chaque client, pour toute l’équipe.':
    'WhatsApp Business عبر الواجهة البرمجية الرسمية لـ Meta، داخل ملف كل عميل، للفريق كله.',
  'Flux Mubawab et Avito': 'تدفق Mubawab وAvito',
  'Atlas Immobilier produit un flux de vos annonces pour Mubawab et Avito, en plus du portail Atlas Immobilier.':
    'يُنتج Atlas Immobilier تدفقًا لإعلاناتكم موجّهًا إلى Mubawab وAvito، إضافة إلى بوابة Atlas Immobilier.',
  'Bourse aux mandats': 'بورصة التفويضات',
  'Les propriétaires de votre ville qui cherchent une agence, et vos propositions, au même endroit.':
    'ملاك العقارات في مدينتكم الباحثون عن وكالة، وعروضكم لهم، في مكان واحد.',
  'Facture en dirhams': 'فاتورة بالدرهم',
  'Prix en MAD hors taxes, facture en dirhams, paiement par carte ou par virement.':
    'أسعار بالدرهم دون احتساب الضرائب، وفاتورة بالدرهم، وأداء بالبطاقة أو بالتحويل البنكي.',
  'Tarification simple': 'تسعير بسيط',
  'Plans et tarifs': 'الباقات والأسعار',
  'Toutes les fonctions dans chaque palier : choisissez selon la taille de votre équipe. Essai gratuit 14 jours · Sans engagement · Prix hors taxes.':
    'جميع الوظائف في كل باقة: اختاروا حسب حجم فريقكم. تجربة مجانية 14 يومًا · دون التزام · الأسعار دون احتساب الضرائب.',
  'Mensuel': 'شهري',
  'Annuel': 'سنوي',
  'Facturation annuelle': 'الفوترة السنوية',
  'Recommandé': 'الموصى به',
  'Sur devis': 'حسب عرض السعر',
  '−20 %': 'خصم 20 %',
  'HT par mois · 3 utilisateurs inclus': 'دون احتساب الضرائب شهريًا · 3 مستخدمين مشمولين',
  'HT par mois · 10 utilisateurs inclus': 'دون احتساب الضرائب شهريًا · 10 مستخدمين مشمولين',
  'HT par mois · 30 utilisateurs inclus': 'دون احتساب الضرائب شهريًا · 30 مستخدمًا مشمولًا',
  '3 utilisateurs inclus': '3 مستخدمين مشمولين',
  '10 utilisateurs inclus': '10 مستخدمين مشمولين',
  '30 utilisateurs inclus': '30 مستخدمًا مشمولًا',
  'Toutes les fonctions incluses': 'جميع الوظائف مشمولة',
  'WhatsApp Business dans le dossier client, pour toute l’équipe':
    'WhatsApp Business داخل ملف العميل، للفريق كله',
  'CRM, pipeline, relances et visites réservées en ligne':
    'إدارة العملاء، مسار الملفات، التذكيرات، والزيارات المحجوزة عبر الإنترنت',
  'Portail Atlas Immobilier et page de l’agence': 'بوابة Atlas Immobilier وصفحة الوكالة',
  'ou demander une démo': 'أو اطلبوا عرضًا توضيحيًا',
  'Aucune commission sur vos ventes · Pas de frais d’installation · Facture en dirhams · Sans engagement':
    'لا عمولة على مبيعاتكم · لا رسوم تركيب · فاتورة بالدرهم · دون التزام',
  'Masquer le détail des fonctions': 'إخفاء تفاصيل الوظائف',
  'Toutes les fonctions sont incluses dans chaque palier ; seuls les utilisateurs inclus changent.':
    'جميع الوظائف مشمولة في كل باقة؛ ولا يتغير إلا عدد المستخدمين المشمولين.',
  'Fonction': 'الوظيفة',
  'Limites': 'الحدود',
  'Inclus': 'مشمول',
  'Utilisateurs inclus': 'المستخدمون المشمولون',
  'Utilisateur en plus': 'مستخدم إضافي',
  '99 MAD HT / mois': '99 درهمًا دون احتساب الضرائب / شهريًا',
  'À savoir': 'معلومات مفيدة',
  'Utilisateurs en plus et paiement': 'المستخدمون الإضافيون والأداء',
  'Utilisateur supplémentaire, sur tous les paliers': 'مستخدم إضافي، في جميع الباقات',
  'Abonnement annuel': 'اشتراك سنوي',
  'Prix fondateur': 'سعر المؤسسين',
  'Moitié prix pendant vos 12 premiers mois, pour toutes les agences qui s’abonnent pendant l’offre de lancement.': 'نصف السعر خلال أول 12 شهرًا، لكل الوكالات التي تشترك خلال عرض الإطلاق.',
  'Prix fondateur les 12 premiers mois, puis': 'سعر المؤسسين خلال أول 12 شهرًا، ثم',
  'Prix fondateur, pour toutes les agences qui s’abonnent pendant l’offre de lancement': 'سعر المؤسسين، لكل الوكالات التي تشترك خلال عرض الإطلاق',
  '−50 % pendant 12 mois': 'خصم 50 % خلال 12 شهرًا',
  'Comment fonctionne le prix fondateur ?': 'كيف يعمل سعر المؤسسين؟',
  "Toute agence qui choisit son palier pendant l'offre de lancement paie moitié prix pendant ses 12 premiers mois payés, à partir de la fin de l'essai. Il n'y a pas de nombre limité d'agences. La remise s'ajoute à celle de l'abonnement annuel. Ensuite, le prix du palier s'applique.": 'كل وكالة تختار باقتها خلال عرض الإطلاق تؤدي نصف السعر خلال أول 12 شهرًا مؤدّى عنها، ابتداءً من نهاية الفترة التجريبية. لا يوجد حد لعدد الوكالات. يُضاف هذا الخصم إلى خصم الاشتراك السنوي. بعد ذلك يُطبَّق سعر الباقة.',
  'Paiement par carte bancaire ou par virement sur facture':
    'الأداء بالبطاقة البنكية أو بالتحويل بناءً على فاتورة',
  'Au choix': 'حسب اختياركم',
  'Plus de 80 utilisateurs ou plusieurs agences': 'أكثر من 80 مستخدمًا أو عدة وكالات',
  'Nous contacter': 'اتصلوا بنا',
  'Foire aux questions': 'الأسئلة الشائعة',
  'Questions fréquentes': 'أسئلة متكررة',
  'Comment fonctionne la période d\'essai ?': 'كيف تعمل فترة التجربة؟',
  'Vous avez 14 jours d\'essai gratuit, toutes fonctions comprises, sans carte bancaire. Choisissez votre palier avant la fin de l\'essai pour continuer sans interruption.':
    'لديكم 14 يومًا من التجربة المجانية بجميع الوظائف ودون بطاقة بنكية. اختاروا باقتكم قبل نهاية التجربة لتواصلوا دون انقطاع.',
  'Que se passe-t-il si je ne paie pas à temps ?': 'ماذا يحدث إذا لم أؤدِّ في الوقت المحدد؟',
  'Vous gardez un accès complet pendant 7 jours après l\'échéance. Ensuite, l\'agence passe en lecture seule : vos données restent visibles, vos annonces en ligne et les demandes de vos clients continuent d\'arriver, mais rien ne peut être créé ni modifié avant le règlement.':
    'تحتفظون بولوج كامل لمدة 7 أيام بعد تاريخ الاستحقاق. بعد ذلك تنتقل الوكالة إلى وضع القراءة فقط: تبقى بياناتكم ظاهرة، وتبقى إعلاناتكم منشورة، وتستمر طلبات عملائكم في الوصول، لكن لا يمكن إنشاء أي شيء أو تعديله قبل الأداء.',
  'Puis-je changer de palier en cours d\'abonnement ?': 'هل يمكنني تغيير الباقة أثناء الاشتراك؟',
  'Oui, à tout moment depuis Paramètres → Abonnement. Le nouveau palier s\'applique à la prochaine échéance.':
    'نعم، في أي وقت من الإعدادات ← الاشتراك. وتُطبَّق الباقة الجديدة عند الاستحقاق القادم.',
  'Comment payer ?': 'كيف أؤدي؟',
  'Par carte bancaire (prélèvement automatique à chaque échéance) ou par virement : une facture en dirhams, TVA comprise, vous est envoyée avant chaque échéance avec le RIB d\'Atlas.':
    'بالبطاقة البنكية (اقتطاع تلقائي عند كل استحقاق) أو بالتحويل البنكي: تصلكم قبل كل استحقاق فاتورة بالدرهم، شاملة للضريبة على القيمة المضافة، مع رقم الحساب البنكي لـ Atlas.',
  'Proposez-vous des tarifs pour les groupes et réseaux ?': 'هل لديكم أسعار للمجموعات والشبكات؟',
  'Le palier Réseau couvre 30 utilisateurs, et chaque utilisateur en plus coûte 99 MAD HT par mois. Au-delà, ou pour plusieurs agences, contactez notre équipe.':
    'تشمل باقة Réseau 30 مستخدمًا، وكل مستخدم إضافي يكلّف 99 درهمًا دون احتساب الضرائب شهريًا. لما يتجاوز ذلك، أو لعدة وكالات، تواصلوا مع فريقنا.',
  'Quel est le délai de mise en service ?': 'ما هي مدة التشغيل؟',
  'Votre espace est opérationnel en moins de 24h. Notre équipe vous accompagne lors de la mise en route.':
    'يصبح فضاؤكم جاهزًا في أقل من 24 ساعة، ويرافقكم فريقنا عند الانطلاق.',
  'Où sont mes données, et qui peut les voir ?': 'أين توجد بياناتي، ومن يمكنه الاطلاع عليها؟',
  'Les données de votre agence n\'appartiennent qu\'à elle. Chaque utilisateur n\'y accède que selon son rôle : un agent ne voit que ses dossiers. La double authentification protège les comptes. L\'hébergeur et le lieu d\'hébergement seront indiqués sur la page Sécurité et données avant l\'ouverture de la plateforme.':
    'بيانات وكالتكم ملك لها وحدها. ولا يصل إليها كل مستخدم إلا حسب دوره: فالوكيل لا يرى إلا ملفاته. وتحمي المصادقة الثنائية الحسابات. وسيُذكر مزوّد الاستضافة ومكانها في صفحة الأمان والبيانات قبل افتتاح المنصة.',
  'Puis-je récupérer mes données et partir ?': 'هل يمكنني استرجاع بياناتي والمغادرة؟',
  'Oui. Depuis Paramètres → Export des données, un administrateur télécharge toutes les données de l\'agence, et la liste des leads s\'exporte en CSV. L\'abonnement mensuel est sans engagement.':
    'نعم. من الإعدادات ← تصدير البيانات، يحمّل المسؤول جميع بيانات الوكالة، وتُصدَّر قائمة العملاء المحتملين بصيغة CSV. والاشتراك الشهري دون التزام.',
  'Abonnement, factures et export des données': 'الاشتراك والفواتير وتصدير البيانات',
  'Comment passer de mon outil actuel à Atlas Immobilier ?':
    'كيف أنتقل من أداتي الحالية إلى Atlas Immobilier؟',
  'Vos leads s\'importent depuis un fichier CSV, et la page Changer d\'outil donne le modèle de fichier et la marche à suivre. L\'import des annonces n\'existe pas encore : écrivez-nous et nous regarderons votre cas avec vous.':
    'يُستورَد عملاؤكم المحتملون من ملف CSV، وتقدّم صفحة «تغيير الأداة» نموذج الملف والخطوات المتبعة. أما استيراد الإعلانات فغير متاح بعد: راسلونا وسندرس حالتكم معكم.',
  'Vos leads s\'importent depuis un fichier CSV, et vos annonces avec leurs propriétaires depuis Excel ou CSV, en gardant vos colonnes. La page Changer d\'outil donne la marche à suivre. Pour l\'historique des échanges et les documents, écrivez-nous : nous regarderons votre cas avec vous.':
    'يُستورَد عملاؤكم المحتملون من ملف CSV، وإعلاناتكم مع ملاكها من Excel أو CSV مع الاحتفاظ بأعمدتكم. وتشرح صفحة «تغيير الأداة» الخطوات المتبعة. أما سجل المراسلات والوثائق، فراسلونا وسندرس حالتكم معكم.',
  'Changer d\'outil': 'تغيير الأداة',
  'Qui m\'aide si je bloque ?': 'من يساعدني إذا واجهت صعوبة؟',
  'Le centre d\'aide et la formation à l\'outil répondent aux questions courantes, pas à pas. Pour le reste, notre équipe vous répond par le formulaire de contact.':
    'يجيب مركز المساعدة والتكوين على الأداة عن الأسئلة الشائعة خطوة بخطوة. ولغير ذلك، يرد عليكم فريقنا عبر استمارة الاتصال.',
  'Ouvrir le centre d\'aide': 'فتح مركز المساعدة',
  'Toujours des questions ?': 'هل لديكم أسئلة أخرى؟',
  'Notre équipe vous répond sous 24h pour vous aider à choisir la solution adaptée.':
    'يرد عليكم فريقنا خلال 24 ساعة لمساعدتكم على اختيار الحل المناسب.',
  'Contacts et dossiers': 'جهات الاتصال والملفات',
  'WhatsApp': 'WhatsApp',
  'Propriétaires et mandats': 'الملاك والتفويضات',
  'Équipe': 'الفريق',
  'Pilotage': 'القيادة',
  'Données et intégrations': 'البيانات والربط بالأدوات',
  'Annonces et page de l’agence sur le portail Atlas Immobilier':
    'الإعلانات وصفحة الوكالة على بوابة Atlas Immobilier',
  'Badge Pro Vérifié': 'شارة «مهني موثَّق»',
  'Dossiers clients, pipeline et fil d’activité': 'ملفات العملاء، مسار الملفات وسجل النشاط',
  'Recherche, tâches et relances': 'البحث والمهام والتذكيرات',
  'Agenda, rendez-vous et export vers votre agenda': 'الأجندة والمواعيد والتصدير إلى أجندتكم',
  'Réservation de visites en ligne': 'حجز الزيارات عبر الإنترنت',
  'Accusé de réception automatique des contacts': 'إشعار تلقائي بالاستلام لجهات الاتصال',
  'Import des leads': 'استيراد العملاء المحتملين',
  'Import des leads et des annonces depuis Excel ou CSV':
    'استيراد العملاء المحتملين والإعلانات من Excel أو CSV',
  'Suggestions d’action sur les dossiers': 'اقتراحات إجراءات على الملفات',
  'WhatsApp Business par l’API officielle de Meta, dans le dossier client':
    'WhatsApp Business عبر الواجهة البرمجية الرسمية لـ Meta، داخل ملف العميل',
  'Bourse aux mandats et profil de l’agence': 'بورصة التفويضات وملف الوكالة التعريفي',
  'Zones couvertes par l’agence': 'المناطق التي تغطيها الوكالة',
  'Espace propriétaire : suivi du mandat et des contacts': 'فضاء المالك: متابعة التفويض وجهات الاتصال',
  'Espace client ouvert par un lien': 'فضاء العميل يُفتح عبر رابط',
  'Rôles et droits par profil': 'الأدوار والصلاحيات حسب الملف',
  'Chaque agent ne voit que ses dossiers': 'كل وكيل لا يرى إلا ملفاته',
  'Distribution automatique des leads': 'توزيع تلقائي للعملاء المحتملين',
  'Validation des changements d’étape par un manager': 'مصادقة مدير على تغيير المراحل',
  'Règles et modèles d’étapes': 'قواعد ونماذج المراحل',
  'Tableau de bord et rapports': 'لوحة القيادة والتقارير',
  'Rapports envoyés par e-mail': 'تقارير تُرسَل بالبريد الإلكتروني',
  'Gagnés / perdus': 'الصفقات الرابحة / الخاسرة',
  'Parcours des dossiers étape par étape': 'مسار الملفات مرحلة بمرحلة',
  'Compromis et conditions suspensives': 'الوعد بالبيع والشروط الواقفة',
  'Export de vos données': 'تصدير بياناتكم',
  'Export des leads': 'تصدير العملاء المحتملين',
  'Demande de démonstration': 'طلب عرض توضيحي',
  'Découvrez Atlas Immobilier en action': 'اكتشفوا Atlas Immobilier أثناء العمل',
  'Remplissez le formulaire ci-dessous. Notre équipe vous contactera sous 24h pour organiser une démo personnalisée, gratuite et sans engagement.':
    'املؤوا الاستمارة أدناه، وسيتواصل معكم فريقنا خلال 24 ساعة لتنظيم عرض توضيحي مخصص ومجاني ودون التزام.',
  'Notre équipe vous contactera dans les prochaines 24h pour planifier votre démo personnalisée.':
    'سيتواصل معكم فريقنا خلال 24 ساعة القادمة لتحديد موعد عرضكم التوضيحي المخصص.',
  'Retour à l\'accueil': 'العودة إلى الصفحة الرئيسية',
  'Informations de contact': 'معلومات الاتصال',
  'Nom & Prénom': 'الاسم الكامل',
  'Email professionnel': 'البريد الإلكتروني المهني',
  'Sélectionner…': 'اختاروا…',
  'Votre activité': 'نشاطكم',
  'Type d\'acteur': 'نوع النشاط',
  'Taille d\'équipe': 'حجم الفريق',
  'Plan souhaité': 'الباقة المرغوبة',
  'Besoins spécifiques': 'احتياجات خاصة',
  'Message complémentaire': 'رسالة إضافية',
  'Décrivez votre situation actuelle ou vos attentes spécifiques…': 'صِفوا وضعكم الحالي أو توقعاتكم الخاصة…',
  'Envoi en cours…': 'جارٍ الإرسال…',
  'Envoyer ma demande de démo': 'إرسال طلب العرض التوضيحي',
  'Réponse sous 24h · Sans engagement · Gratuit': 'رد خلال 24 ساعة · دون التزام · مجانًا',
  'À quoi s\'attendre ?': 'ماذا تنتظرون؟',
  'Prise de contact': 'التواصل الأول',
  'Notre équipe vous appelle ou vous écrit sous 24h en jours ouvrés.':
    'يتصل بكم فريقنا أو يراسلكم خلال 24 ساعة في أيام العمل.',
  'Démo personnalisée': 'عرض توضيحي مخصص',
  '45 min pour découvrir la plateforme avec vos vrais cas d\'usage.':
    '45 دقيقة لاكتشاف المنصة انطلاقًا من حالاتكم الفعلية.',
  'Offre sur mesure': 'عرض على المقاس',
  'Proposition adaptée à votre structure, plan et add-ons inclus.':
    'عرض ملائم لمؤسستكم، يشمل الباقة والخيارات الإضافية.',
  'Inclus dans la démo': 'يشمله العرض التوضيحي',
  '✓ Tour complet de la plateforme': '✓ جولة كاملة في المنصة',
  '✓ Questions & réponses': '✓ أسئلة وأجوبة',
  '✓ Accès à un compte de test': '✓ ولوج إلى حساب تجريبي',
  '✓ Devis personnalisé': '✓ عرض سعر مخصص',
  'Publication d\'annonces': 'نشر الإعلانات',
  'CRM & leads': 'إدارة العملاء والعملاء المحتملون',
  'Agenda & visites': 'الأجندة والزيارات',
  'WhatsApp Business': 'WhatsApp Business',
  'Analytiques': 'التحليلات',
  'Multi-agences': 'تعدد الوكالات',
  'Promoteur / programmes': 'منعش عقاري / مشاريع',
  'Autres villes': 'مدن أخرى',
  'Promoteur immobilier': 'منعش عقاري',
  'Agent indépendant': 'وكيل مستقل',
  'Réseau d\'agences': 'شبكة وكالات',
  'Autre profil': 'نشاط آخر',
  '1–3 personnes': '1 إلى 3 أشخاص',
  '4–10 personnes': '4 إلى 10 أشخاص',
  '11–30 personnes': '11 إلى 30 شخصًا',
  '30+ personnes': 'أكثر من 30 شخصًا',
  'Je ne sais pas encore': 'لا أعرف بعد',
  'Palier Essentiel': 'باقة Essentiel',
  'Palier Agence': 'باقة Agence',
  'Palier Réseau': 'باقة Réseau',
  'Cette annonce n\'est plus disponible.': 'هذا الإعلان لم يعد متاحًا.',
  'Votre demande n\'a pas pu être envoyée. Réessayez dans un instant.':
    'تعذّر إرسال طلبكم. أعيدوا المحاولة بعد لحظة.',
  'Parlons de votre projet': 'لنتحدث عن مشروعكم',
  'Notre équipe est disponible pour répondre à toutes vos questions. Réponse garantie sous 24h.':
    'فريقنا رهن إشارتكم للإجابة عن جميع أسئلتكم، مع ضمان الرد خلال 24 ساعة.',
  'Nous écrire': 'راسلونا',
  'Nom': 'الاسم',
  'Sujet': 'الموضوع',
  'Votre message…': 'رسالتكم…',
  'Envoyer le message': 'إرسال الرسالة',
  'Message envoyé !': 'تم إرسال الرسالة!',
  'Notre équipe a bien reçu votre demande et vous répondra sous 24h.':
    'توصّل فريقنا بطلبكم وسيرد عليكم خلال 24 ساعة.',
  'Envoyer un autre message': 'إرسال رسالة أخرى',
  'Informations': 'معلومات',
  'Siège social': 'المقر الرئيسي',
  'Horaires': 'أوقات العمل',
  'Lun–Ven, 9h–18h (GMT+1)': 'من الاثنين إلى الجمعة، من 9:00 إلى 18:00 (GMT+1)',
  'Planifier une démo': 'تحديد موعد عرض توضيحي',
  'Sélectionner un sujet…': 'اختاروا موضوعًا…',
  'Informations sur les tarifs': 'معلومات حول الأسعار',
  'Support technique': 'الدعم التقني',
  'Partenariat': 'شراكة',
  'Autre sujet': 'موضوع آخر',
};

/**
 * Pages de la vitrine traduites en arabe (chemin sans paramètres). Les pages légales sous /biz y
 * sont comme sur le portail : en-tête et pied de page traduits, texte en français (le pied de page
 * le signale sous « Légal »).
 */
export const VITRINE_AR_PAGES: readonly string[] = [
  '/biz', '/biz/tarifs', '/biz/demo', '/biz/contact',
  ...LEGAL_SLUGS.map(slug => '/biz/' + slug),
];

/** Vrai si l'adresse est une page de la vitrine traduite en arabe. */
export function isVitrineArabicPage(url: string): boolean {
  const path = url.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
  return VITRINE_AR_PAGES.includes(path);
}
