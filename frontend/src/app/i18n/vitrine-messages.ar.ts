import { LEGAL_SLUGS } from '../pages/legal/legal.routes';
import { VITRINE_RESSOURCES_AR } from './vitrine-ressources.ar';

/**
 * Traductions arabes de la vitrine (/biz) : en-tête, pied de page et toutes les pages, sauf les
 * pages légales. Même principe que {@link PORTAL_AR} : la clé est le texte source français
 * exact, la valeur est en arabe standard moderne, chiffres occidentaux comme au Maroc. Les noms
 * Atlas Immobilier, WhatsApp, Mubawab, Avito et les noms des niveaux (Essentiel, Agence, Premium, Réseau)
 * restent en lettres latines. Les libellés de l'application pro (menus, boutons) restent en
 * français, entre isolateurs Unicode, puisque l'application n'est pas traduite.
 *
 * Termes retenus : docs/atlas-immobilier/01_cadrage/06_glossaire_arabe.md.
 *
 * Traduction faite sans relecture par une personne de langue maternelle arabe : à faire relire
 * avant de l'annoncer.
 *
 * Une clé déjà présente dans {@link PORTAL_AR} n'est pas répétée ici. Les textes du centre
 * d'aide, de la formation et des cours CRM sont dans {@link VITRINE_RESSOURCES_AR} ; {@link VITRINE_AR}
 * réunit les deux.
 */
export const VITRINE_PAGES_AR: Record<string, string> = {
  'Agences': 'الوكالات',
  'Promoteurs': 'المنعشون العقاريون',
  'Fonctions': 'الميزات',
  'Intégrations': 'الربط بالأدوات',
  'Tarifs': 'الأسعار',
  'Contact': 'اتصل بنا',
  'Portail annonces': 'بوابة الإعلانات',
  'Portail annonces →': 'بوابة الإعلانات ←',
  'Essai gratuit': 'تجربة مجانية',
  'Essai gratuit 14 jours': 'تجربة مجانية لمدة 14 يومًا',
  'Mode clair': 'الوضع الفاتح',
  'Mode sombre': 'الوضع الداكن',
  'Menu mobile': 'القائمة',
  'Le CRM des agences immobilières au Maroc : dossiers, WhatsApp, visites et bourse aux mandats.':
    'نظام إدارة العملاء لوكالات العقار في المغرب: الملفات، WhatsApp، الزيارات وسوق التفويضات.',
  'Pour qui': 'لمن',
  'Directeur d’agence': 'مدير الوكالة',
  'Agent': 'الوكيل العقاري',
  'Ressources': 'الموارد',
  'Centre d’aide': 'مركز المساعدة',
  'Formation à l’outil': 'التكوين على المنصة',
  'Cours CRM': 'دروس CRM',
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
    'كل طلب يتحول إلى ملف يُسنَد إلى وكيل وتُتابَع مراحله في وقتها. تبقى محادثاتكم على WhatsApp داخل الملف، ويجلب لكم سوق التفويضات ملاك العقارات في مدينتكم.',
  'Essayer 14 jours gratuitement': 'جرّبوا مجانًا لمدة 14 يومًا',
  'Réserver une démo': 'احجزوا عرضًا توضيحيًا',
  'Voir les tarifs': 'الاطلاع على الأسعار',
  '14 jours gratuits · Sans carte bancaire · Sans engagement':
    '14 يومًا مجانًا · دون بطاقة بنكية · دون التزام',
  'Démo personnalisée · Sans engagement · Réponse sous 24h': 'عرض توضيحي مخصص · دون التزام · رد خلال 24 ساعة',
  'Profils cibles': 'الفئات المستهدفة',
  'Fait pour les pros de l\'immo': 'مصمَّم لمهنيي العقار',
  'Atlas Immobilier s\'adapte à votre métier, quelle que soit votre structure.':
    'يتكيّف Atlas Immobilier مع مهنتكم، أيًّا كان حجم مؤسستكم.',
  'Agences immobilières': 'الوكالات العقارية',
  'Centralisez vos annonces, gérez vos agents et suivez vos leads depuis un tableau de bord unifié.':
    'اجمعوا إعلاناتكم في مكان واحد، وسيّروا وكلاءكم، وتابعوا عملاءكم المحتملين من لوحة تحكم موحّدة.',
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
  'Voir toutes les fonctions': 'عرض جميع الميزات',
  'Ce que vous y gagnez': 'ما الذي تربحونه',
  'Moins de temps perdu, plus d\'affaires conclues': 'وقت ضائع أقل، وصفقات منجزة أكثر',
  'Le détail de chaque niveau, avec ses quotas, est sur la page Tarifs.': 'تفاصيل كل باقة، مع حصصها، في صفحة الأسعار.',
  'Aucun lead oublié': 'لا عميل محتمل منسي',
  'Chaque demande crée un dossier, attribué automatiquement à un agent, avec ses relances et ses rendez-vous.':
    'كل طلب يُنشئ ملفًا يُسنَد تلقائيًا إلى وكيل، مع تذكيراته ومواعيده.',
  'WhatsApp dans le dossier': 'WhatsApp داخل الملف',
  'Toute l’équipe écrit au client sur WhatsApp Business, et l’historique reste dans son dossier.':
    'يراسل الفريق كله العميل عبر WhatsApp Business، ويبقى سجل المحادثة في ملفه.',
  'Des mandats en plus': 'تفويضات إضافية',
  'La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence.':
    'يعرض عليكم سوق التفويضات ملاك العقارات في مدينتكم الذين يبحثون عن وكالة.',
  'Des visites sans aller-retour': 'زيارات تُحجَز دون اتصالات متكررة',
  'Les clients réservent une visite en ligne, et chaque rendez-vous s’exporte vers votre agenda.':
    'يحجز العملاء زيارتهم عبر الإنترنت، ويُصدَّر كل موعد إلى تقويمكم.',
  'Une agence qui inspire confiance': 'وكالة تبعث على الثقة',
  'Badge Pro Vérifié et page de votre agence sur le portail Atlas Immobilier.':
    'شارة «مهني موثَّق» وصفحة لوكالتكم على بوابة Atlas Immobilier.',
  'Une équipe pilotée': 'فريق تقودونه بالأرقام',
  'Tableau de bord, rapports envoyés par e-mail et gagnés / perdus, pour voir ce qui marche.':
    'لوحة التحكم، وتقارير تصل بالبريد الإلكتروني، والملفات الناجحة والخاسرة، لتعرفوا ما الذي ينجح.',
  'Commencer': 'ابدؤوا',
  'Voyez ce qu\'Atlas Immobilier change pour votre agence':
    'اكتشفوا ما الذي يغيّره Atlas Immobilier في وكالتكم',
  '14 jours d\'essai gratuit, sans carte bancaire. Ou une démo avec notre équipe, si vous préférez.':
    '14 يومًا من التجربة المجانية دون بطاقة بنكية، أو عرض توضيحي مع فريقنا إن فضّلتم.',
  'Démo gratuite et personnalisée, sans engagement.': 'عرض توضيحي مجاني ومخصص، دون التزام.',
  'Essayer 14 jours': 'جرّبوا 14 يومًا',
  'Demander ma démo': 'اطلبوا عرضكم التوضيحي',
  'Annonces publiées': 'إعلانات منشورة',
  'Fait pour le Maroc': 'مصمَّم للمغرب',
  'Pensé pour la façon dont on travaille ici': 'مصمَّم على طريقة العمل هنا',
  'WhatsApp officiel': 'WhatsApp الرسمي',
  'WhatsApp Business par l’API officielle de Meta, dans le dossier de chaque client, pour toute l’équipe.':
    'WhatsApp Business عبر الواجهة البرمجية الرسمية لـ Meta، داخل ملف كل عميل، للفريق كله.',
  'Flux Mubawab et Avito': 'تدفق Mubawab وAvito',
  'Atlas Immobilier produit un flux de vos annonces pour Mubawab et Avito, en plus du portail Atlas Immobilier.':
    'يُنتج Atlas Immobilier تدفقًا لإعلاناتكم موجّهًا إلى Mubawab وAvito، إضافة إلى بوابة Atlas Immobilier.',
  'Bourse aux mandats': 'سوق التفويضات',
  'Les propriétaires de votre ville qui cherchent une agence, et vos propositions, au même endroit.':
    'ملاك العقارات في مدينتكم الباحثون عن وكالة، وعروضكم لهم، في مكان واحد.',
  'Facture en dirhams': 'فاتورة بالدرهم',
  'Prix en MAD hors taxes, facture en dirhams, paiement par carte ou par virement.':
    'أسعار بالدرهم دون احتساب الضرائب، وفاتورة بالدرهم، وأداء بالبطاقة أو بالتحويل البنكي.',
  'Tarification simple': 'تسعير بسيط',
  'Plans et tarifs': 'الباقات والأسعار',
  'Un prix par utilisateur, quatre niveaux : chaque agence choisit son niveau et son nombre d’utilisateurs. Essai gratuit 14 jours · Sans engagement · Prix hors taxes.':
    'سعر لكل مستخدم وأربع باقات: تختار كل وكالة باقتها وعدد مستخدميها. تجربة مجانية 14 يومًا · دون التزام · الأسعار دون احتساب الضرائب.',
  'Mensuel': 'شهري',
  'Annuel': 'سنوي',
  'Facturation annuelle': 'الفوترة السنوية',
  'Recommandé': 'الموصى به',
  'Sur devis': 'حسب عرض سعر خاص',
  '−20 %': 'خصم 20 %',
  'HT par utilisateur et par mois': 'دون احتساب الضرائب، لكل مستخدم شهريًا',
  'Pour gagner des clients et des biens': 'لكسب العملاء والعقارات',
  'Pour les agences avec une équipe': 'للوكالات التي لديها فريق',
  'Pour analyser finement et se démarquer': 'لتحليل أدق والتميّز',
  'Pour les réseaux et plusieurs équipes': 'للشبكات وعدة فرق',
  'CRM, relances, agenda et visites': 'CRM، التذكيرات، الأجندة والزيارات',
  'Annonces sur le portail Atlas Immobilier': 'إعلانات على بوابة Atlas Immobilier',
  'WhatsApp Business dans le dossier client': 'WhatsApp Business داخل ملف العميل',
  'Assistant Atlas IA rapide': 'مساعد Atlas IA السريع',
  '50 messages WhatsApp par utilisateur et par mois': '50 رسالة WhatsApp لكل مستخدم شهريًا',
  'Tout Essentiel, plus :': 'كل ما في Essentiel، بالإضافة إلى:',
  'Photos et pièces jointes lues par l’IA': 'صور ومرفقات يقرؤها الذكاء الاصطناعي',
  'Espace client, logo et couleurs de l’agence': 'فضاء العميل، وشعار الوكالة وألوانها',
  'Réservation de visites en ligne, compromis': 'حجز الزيارات عبر الإنترنت، والوعد بالبيع',
  'Gagnés / perdus, accès API et webhooks': 'الملفات الرابحة والخاسرة، والولوج إلى API و webhooks',
  '100 messages WhatsApp par utilisateur et par mois': '100 رسالة WhatsApp لكل مستخدم شهريًا',
  'Tout Agence, plus :': 'كل ما في Agence، بالإضافة إلى:',
  'IA avancée : un dossier entier, les clauses du compromis': 'ذكاء اصطناعي متقدم: ملف كامل، وبنود الوعد بالبيع',
  'Programmes neufs et lots': 'المشاريع الجديدة والوحدات',
  'Assistance prioritaire': 'دعم ذو أولوية',
  '150 messages WhatsApp par utilisateur et par mois': '150 رسالة WhatsApp لكل مستخدم شهريًا',
  'Tout Premium, plus :': 'كل ما في Premium، بالإضافة إلى:',
  'IA avancée avec une réflexion plus poussée': 'ذكاء اصطناعي متقدم بتفكير أعمق',
  'Applications de l’agence reliées à l’API': 'تطبيقات الوكالة المرتبطة بـ API',
  'Interlocuteur dédié et mise en route accompagnée': 'محاور مخصص وانطلاقة بمرافقة',
  '200 messages WhatsApp par utilisateur et par mois': '200 رسالة WhatsApp لكل مستخدم شهريًا',
  'ou demander une démo': 'أو اطلبوا عرضًا توضيحيًا',
  'Aucune commission sur vos ventes · Pas de frais d’installation · Facture en dirhams · Sans engagement':
    'لا عمولة على مبيعاتكم · لا رسوم تركيب · فاتورة بالدرهم · دون التزام',
  'Masquer le détail des fonctions': 'إخفاء تفاصيل الميزات',
  'Chaque niveau contient tout le niveau précédent. Les quotas se multiplient par le nombre d’utilisateurs.':
    'تضم كل باقة كل ما في الباقة التي قبلها. وتتضاعف الحصص بعدد المستخدمين.',
  'Fonction': 'الميزة',
  'Prix et quotas': 'الأسعار والحصص',
  'Inclus': 'مشمول',
  'Non inclus': 'غير مشمول',
  'Prix par utilisateur et par mois': 'السعر لكل مستخدم شهريًا',
  'Messages WhatsApp inclus, par utilisateur et par mois': 'رسائل WhatsApp المشمولة، لكل مستخدم شهريًا',
  'Demandes à Atlas IA, par utilisateur et par mois': 'طلبات Atlas IA، لكل مستخدم شهريًا',
  'Stockage des photos et documents, par utilisateur': 'تخزين الصور والوثائق، لكل مستخدم',
  'Annonces en ligne, par utilisateur': 'الإعلانات المنشورة، لكل مستخدم',
  'Propositions depuis la bourse aux mandats, par utilisateur et par mois': 'العروض المرسلة من سوق التفويضات، لكل مستخدم شهريًا',
  'Campagnes actives': 'الحملات النشطة',
  'Accès API': 'الولوج إلى API',
  '119 MAD HT': '119 درهمًا دون احتساب الضرائب',
  '189 MAD HT': '189 درهمًا دون احتساب الضرائب',
  '249 MAD HT': '249 درهمًا دون احتساب الضرائب',
  '299 MAD HT': '299 درهمًا دون احتساب الضرائب',
  '1 500, dont 100 avancées': '1.500، منها 100 متقدمة',
  '3 000, dont 150 avancées': '3.000، منها 150 متقدمة',
  '2 Go': '2 جيغابايت',
  '5 Go': '5 جيغابايت',
  '10 Go': '10 جيغابايت',
  '20 Go': '20 جيغابايت',
  'Sans limite': 'دون حد',
  '60 requêtes par minute': '60 طلبًا في الدقيقة',
  '600 requêtes par minute': '600 طلب في الدقيقة',
  'À savoir': 'معلومات مفيدة',
  'Prix par utilisateur et paiement': 'السعر لكل مستخدم والأداء',
  'Prix par utilisateur : le prix du niveau multiplié par vos utilisateurs, sans minimum':
    'سعر لكل مستخدم: سعر الباقة مضروبًا في عدد مستخدميكم، دون حد أدنى',
  'Par utilisateur': 'لكل مستخدم',
  'Pack de 500 messages WhatsApp en plus, valable le mois où il est ajouté':
    'حزمة إضافية من 500 رسالة WhatsApp، صالحة خلال الشهر الذي تُضاف فيه',
  '250 MAD HT': '250 درهمًا دون احتساب الضرائب',
  'Abonnement annuel': 'اشتراك سنوي',
  'Prix fondateur': 'سعر المؤسسين',
  'Moitié prix pendant vos 12 premiers mois, pour les 20 premières agences qui s’abonnent.':
    'نصف السعر خلال أول 12 شهرًا، لأول 20 وكالة تشترك.',
  'Prix fondateur les 12 premiers mois, puis': 'سعر المؤسسين خلال أول 12 شهرًا، ثم',
  'Prix fondateur, réservé aux 20 premières agences qui s’abonnent':
    'سعر المؤسسين، مخصص لأول 20 وكالة تشترك',
  '−50 % pendant 12 mois': 'خصم 50 % خلال 12 شهرًا',
  'Comment fonctionne le prix fondateur ?': 'كيف يعمل سعر المؤسسين؟',
  'Les 20 premières agences qui choisissent leur niveau paient moitié prix pendant leurs 12 premiers mois payés, à partir de la fin de l\'essai. La remise s\'ajoute à celle de l\'abonnement annuel. Ensuite, le prix du niveau s\'applique. Une fois les 20 places prises, l\'offre se ferme.':
    'تؤدي أول 20 وكالة تختار باقتها نصف السعر خلال أول 12 شهرًا مؤدّى عنها، ابتداءً من نهاية الفترة التجريبية. يُضاف هذا الخصم إلى خصم الاشتراك السنوي. بعد ذلك يُطبَّق سعر الباقة. وعند امتلاء الأماكن العشرين يُغلَق العرض.',
  'Paiement par carte bancaire ou par virement sur facture':
    'الأداء بالبطاقة البنكية أو بالتحويل بناءً على فاتورة',
  'Au choix': 'حسب اختياركم',
  'Nous contacter': 'اتصلوا بنا',
  'Foire aux questions': 'الأسئلة الشائعة',
  'Questions fréquentes': 'أسئلة متكررة',
  'Comment fonctionne la période d\'essai ?': 'كيف تعمل فترة التجربة؟',
  'Vous avez 14 jours d\'essai gratuit, toutes fonctions comprises, sans carte bancaire. Choisissez votre niveau et votre nombre d\'utilisateurs avant la fin de l\'essai pour continuer sans interruption.':
    'لديكم 14 يومًا من التجربة المجانية بجميع الميزات ودون بطاقة بنكية. اختاروا باقتكم وعدد مستخدميكم قبل نهاية التجربة لتواصلوا دون انقطاع.',
  'Comment est calculé le prix ?': 'كيف يُحتسب السعر؟',
  'Vous payez le prix du niveau multiplié par le nombre d\'utilisateurs de l\'agence. Par exemple, 5 utilisateurs en Agence paient 945 MAD HT par mois. Chaque niveau est ouvert à toutes les agences, quel que soit leur nombre d\'agents, et les quotas inclus se multiplient avec les utilisateurs.':
    'تؤدون سعر الباقة مضروبًا في عدد مستخدمي الوكالة. مثلًا، 5 مستخدمين في Agence يؤدون 945 درهمًا دون احتساب الضرائب شهريًا. كل باقة مفتوحة لجميع الوكالات مهما كان عدد وكلائها، وتتضاعف الحصص المشمولة مع عدد المستخدمين.',
  'Que se passe-t-il si je ne paie pas à temps ?': 'ماذا يحدث إذا لم أؤدِّ في الوقت المحدد؟',
  'Vous gardez un accès complet pendant 7 jours après l\'échéance. Ensuite, l\'agence passe en lecture seule : vos données restent visibles, vos annonces en ligne et les demandes de vos clients continuent d\'arriver, mais rien ne peut être créé ni modifié avant le règlement.':
    'تحتفظون بولوج كامل لمدة 7 أيام بعد تاريخ الاستحقاق. بعد ذلك تنتقل الوكالة إلى وضع القراءة فقط: تبقى بياناتكم ظاهرة، وتبقى إعلاناتكم منشورة، وتستمر طلبات عملائكم في الوصول، لكن لا يمكن إنشاء أي شيء أو تعديله قبل الأداء.',
  'Puis-je changer de niveau ou d\'utilisateurs en cours d\'abonnement ?': 'هل يمكنني تغيير الباقة أو عدد المستخدمين أثناء الاشتراك؟',
  'Oui, à tout moment depuis Paramètres → Abonnement. Le nouveau niveau ou le nouveau nombre d\'utilisateurs s\'applique à la prochaine échéance.':
    'نعم، في أي وقت من \u2068Paramètres → Abonnement\u2069. وتُطبَّق الباقة الجديدة أو العدد الجديد للمستخدمين عند الاستحقاق القادم.',
  'Comment payer ?': 'كيف أؤدي؟',
  'Par carte bancaire (prélèvement automatique à chaque échéance) ou par virement : une facture en dirhams, TVA comprise, vous est envoyée avant chaque échéance avec le RIB d\'Atlas.':
    'بالبطاقة البنكية (اقتطاع تلقائي عند كل استحقاق) أو بالتحويل البنكي: تصلكم قبل كل استحقاق فاتورة بالدرهم، شاملة للضريبة على القيمة المضافة، مع رقم الحساب البنكي لـ Atlas.',
  'Proposez-vous des tarifs pour les groupes et réseaux ?': 'هل لديكم أسعار للمجموعات والشبكات؟',
  'Le prix reste par utilisateur, sans plafond : un réseau prend le niveau qu\'il veut pour tous ses utilisateurs. Pour plusieurs agences dans un même compte, contactez notre équipe.':
    'يبقى السعر لكل مستخدم ودون سقف: تختار الشبكة الباقة التي تريدها لجميع مستخدميها. ولعدة وكالات في حساب واحد، تواصلوا مع فريقنا.',
  'Quel est le délai de mise en service ?': 'ما هي مدة التشغيل؟',
  'Votre espace est opérationnel en moins de 24h. Notre équipe vous accompagne lors de la mise en route.':
    'يصبح فضاؤكم جاهزًا في أقل من 24 ساعة، ويرافقكم فريقنا عند الانطلاق.',
  'Où sont mes données, et qui peut les voir ?': 'أين توجد بياناتي، ومن يمكنه الاطلاع عليها؟',
  'Les données de votre agence n\'appartiennent qu\'à elle. Chaque utilisateur n\'y accède que selon son rôle : un agent ne voit que ses dossiers. La double authentification protège les comptes. L\'hébergeur et le lieu d\'hébergement seront indiqués sur la page Sécurité et données avant l\'ouverture de la plateforme.':
    'بيانات وكالتكم ملك لها وحدها. ولا يصل إليها كل مستخدم إلا حسب دوره: فالوكيل لا يرى إلا ملفاته. وتحمي المصادقة الثنائية الحسابات. وسيُذكر مزوّد الاستضافة ومكانها في صفحة الأمان والبيانات قبل افتتاح المنصة.',
  'Puis-je récupérer mes données et partir ?': 'هل يمكنني استرجاع بياناتي والمغادرة؟',
  'Oui. Depuis Paramètres → Export des données, un administrateur télécharge toutes les données de l\'agence, et la liste des leads s\'exporte en CSV. L\'abonnement mensuel est sans engagement.':
    'نعم. من \u2068Paramètres → Export des données\u2069، يحمّل المسؤول جميع بيانات الوكالة، وتُصدَّر قائمة العملاء المحتملين بصيغة CSV. والاشتراك الشهري دون التزام.',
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
    'يجيب مركز المساعدة والتكوين على المنصة عن الأسئلة الشائعة خطوة بخطوة. ولغير ذلك، يرد عليكم فريقنا عبر استمارة الاتصال.',
  'Ouvrir le centre d\'aide': 'فتح مركز المساعدة',
  'Toujours des questions ?': 'هل لديكم أسئلة أخرى؟',
  'Notre équipe vous répond sous 24h pour vous aider à choisir la solution adaptée.':
    'يرد عليكم فريقنا خلال 24 ساعة لمساعدتكم على اختيار الحل المناسب.',
  'Contacts et dossiers': 'جهات الاتصال والملفات',
  'WhatsApp': 'WhatsApp',
  'Propriétaires et mandats': 'الملاك والتفويضات',
  'Équipe': 'الفريق',
  'Pilotage': 'التتبع والتقارير',
  'Données et intégrations': 'البيانات والربط بالأدوات',
  'Annonces et page de l’agence sur le portail Atlas Immobilier':
    'الإعلانات وصفحة الوكالة على بوابة Atlas Immobilier',
  'Badge Pro Vérifié': 'شارة «مهني موثَّق»',
  'Dossiers clients, pipeline et fil d’activité': 'ملفات العملاء، مسار الملفات وسجل النشاط',
  'Recherche, tâches et relances': 'البحث والمهام والتذكيرات',
  'Agenda, rendez-vous et export vers votre agenda': 'التقويم والمواعيد والتصدير إلى تقويمكم',
  'Réservation de visites en ligne': 'حجز الزيارات عبر الإنترنت',
  'Accusé de réception automatique des contacts': 'رد تلقائي يؤكد استلام طلبات الاتصال',
  'Import des leads': 'استيراد العملاء المحتملين',
  'Import des leads et des annonces depuis Excel ou CSV':
    'استيراد العملاء المحتملين والإعلانات من Excel أو CSV',
  'Fiche dossier : projet du client, échanges et biens qui lui correspondent':
    'بطاقة الملف: مشروع العميل، والمراسلات، والعقارات التي تناسبه',
  'Appels notés dans le dossier': 'مكالمات تُسجَّل في الملف',
  'Appels avec le numéro de l’agence': 'مكالمات برقم الوكالة',
  'Création d’une annonce en cinq étapes, liste avec aperçu ou cartes':
    'إنشاء الإعلان في خمس مراحل، وعرض في قائمة مع معاينة أو في بطاقات',
  'Logo et couleurs de l’agence sur sa page, ses e-mails et ses documents':
    'شعار الوكالة وألوانها على صفحتها ورسائلها الإلكترونية ووثائقها',
  'Applications de l’agence reliées à l’API, autorisations retirables':
    'تطبيقات الوكالة مربوطة بالواجهة البرمجية، مع أذونات يمكن سحبها',
  'WhatsApp Business par l’API officielle de Meta, dans le dossier client':
    'WhatsApp Business عبر الواجهة البرمجية الرسمية لـ Meta، داخل ملف العميل',
  'Bourse aux mandats et profil de l’agence': 'سوق التفويضات وملف الوكالة التعريفي',
  'Zones couvertes par l’agence': 'المناطق التي تغطيها الوكالة',
  'Espace propriétaire : suivi du mandat et des contacts': 'فضاء المالك: متابعة التفويض وجهات الاتصال',
  'Espace client ouvert par un lien': 'فضاء العميل يُفتح عبر رابط',
  'Rôles et droits par profil': 'الأدوار والصلاحيات حسب الملف',
  'Chaque agent ne voit que ses dossiers': 'كل وكيل لا يرى إلا ملفاته',
  'Distribution automatique des leads': 'توزيع تلقائي للعملاء المحتملين',
  'Validation des changements d’étape par un manager': 'مصادقة مدير على تغيير المراحل',
  'Règles et modèles d’étapes': 'قواعد ونماذج المراحل',
  'Tableau de bord et rapports, export CSV et PDF': 'لوحة التحكم والتقارير، مع التصدير بصيغتي CSV وPDF',
  'Rapports envoyés par e-mail': 'تقارير تُرسَل بالبريد الإلكتروني',
  'Gagnés / perdus': 'الملفات الناجحة / الخاسرة',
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
  'Offre sur mesure': 'باقة حسب الطلب',
  'Proposition adaptée à votre structure, plan et add-ons inclus.':
    'عرض ملائم لمؤسستكم، يشمل الباقة والخيارات الإضافية.',
  'Inclus dans la démo': 'يشمله العرض التوضيحي',
  '✓ Tour complet de la plateforme': '✓ جولة كاملة في المنصة',
  '✓ Questions & réponses': '✓ أسئلة وأجوبة',
  '✓ Accès à un compte de test': '✓ ولوج إلى حساب تجريبي',
  '✓ Devis personnalisé': '✓ عرض سعر مخصص',
  'Publication d\'annonces': 'نشر الإعلانات',
  'CRM & leads': 'إدارة العملاء والعملاء المحتملون',
  'Agenda & visites': 'التقويم والزيارات',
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
  'Palier Premium': 'باقة Premium',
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

  // Pages ajoutées : agences, promoteurs, pages par rôle, fonctions, changer d'outil, sécurité,
  // nouveautés, intégrations, captures, vidéos et gabarits des ressources.
  '→': '←',
  ' :': ':',
  'Oui': 'نعم',
  'Non': 'لا',
  'Karim Alaoui': 'كريم العلوي',
  'Casablanca, Maroc': 'الدار البيضاء، المغرب',
  'Le produit en images': 'المنصة بالصور',
  'Le produit en vidéo': 'المنصة بالفيديو',
  'Capture à venir': 'لقطة شاشة قادمة',
  'Capture à venir : {titre}': 'لقطة شاشة قادمة: {titre}',
  'Vidéo à venir': 'فيديو قادم',
  'Vidéo à venir : {titre}': 'فيديو قادم: {titre}',
  'Voyez Atlas Immobilier avant de l’essayer': 'شاهدوا Atlas Immobilier قبل تجربته',
  'Voyez Atlas Immobilier en action': 'شاهدوا Atlas Immobilier وهو يعمل',
  'Toutes les fonctions': 'جميع الميزات',
  'Pas encore disponible': 'غير متاح بعد',
  'Nous écrire →': 'راسلونا ←',
  'Solution Agences': 'حل الوكالات',
  'Atlas Immobilier pour les agences': 'Atlas Immobilier للوكالات العقارية',
  'Plus de mandats grâce à la bourse aux mandats, des leads suivis jusqu\'à la signature et toute l\'équipe sur WhatsApp : un CRM pensé pour les agences marocaines.':
    'تفويضات أكثر بفضل سوق التفويضات، وعملاء محتملون تُتابَع ملفاتهم حتى التوقيع، والفريق كله على WhatsApp: نظام CRM صُمّم للوكالات المغربية.',
  'Demander une démo agences': 'اطلبوا عرضًا توضيحيًا للوكالات',
  'Ce que vos agents verront chaque jour': 'ما سيراه وكلاؤكم كل يوم',
  'Une journée d’agence dans Atlas Immobilier': 'يوم عمل في وكالة على Atlas Immobilier',
  'Une page pour chaque rôle :': 'صفحة لكل دور:',
  'Directeur d’agence →': 'مدير الوكالة ←',
  'Agent →': 'الوكيل العقاري ←',
  'Venir d’Excel ou d’un autre outil →': 'الانتقال من Excel أو من أداة أخرى ←',
  'La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence ; vous leur faites votre proposition.':
    'يعرض عليكم سوق التفويضات ملاك العقارات في مدينتكم الذين يبحثون عن وكالة، فتقدّمون لهم عرضكم.',
  'Toute l’équipe sur WhatsApp': 'الفريق كله على WhatsApp',
  'WhatsApp Business dans le dossier de chaque client : l’historique reste dans le dossier, visible par l’équipe.':
    'WhatsApp Business داخل ملف كل عميل: يبقى سجل المحادثة في الملف، ويطّلع عليه الفريق.',
  'Des leads distribués et suivis': 'عملاء محتملون يُوزَّعون ويُتابَعون',
  'Chaque lead est attribué à un agent, avec ses relances ; chaque agent ne voit que ses dossiers.':
    'يُسنَد كل عميل محتمل إلى وكيل مع متابعاته، ولا يرى كل وكيل إلا ملفاته.',
  'Vos annonces partout': 'إعلاناتكم في كل مكان',
  'Portail Atlas Immobilier avec la page de l’agence, et un flux de vos annonces pour Mubawab et Avito.':
    'بوابة Atlas Immobilier مع صفحة الوكالة، وتدفق لإعلاناتكم موجّه إلى Mubawab وAvito.',
  'La confiance des acheteurs': 'ثقة المشترين',
  'Le badge Pro Vérifié, visible par tous les acheteurs sur le portail.':
    'شارة «مهني موثَّق»، يراها جميع المشترين على البوابة.',
  'Une agence pilotée': 'وكالة تقودونها بالأرقام',
  'Tableau de bord et rapports hebdomadaires envoyés par e-mail, pour voir ce qui marche.':
    'لوحة التحكم وتقارير أسبوعية تصل بالبريد الإلكتروني، لتعرفوا ما الذي ينجح.',
  'Solution Promoteurs': 'حل المنعشين العقاريين',
  'Atlas Immobilier pour les promoteurs': 'Atlas Immobilier للمنعشين العقاريين',
  'Publiez vos programmes avec leur visite 3D, laissez les acheteurs simuler leur crédit et réserver un lot en ligne, et suivez chaque programme depuis le même CRM.':
    'انشروا مشاريعكم مع جولتها الافتراضية ثلاثية الأبعاد، ودعوا المشترين يحاكون قروضهم ويحجزون وحدة عبر الإنترنت، وتابعوا كل مشروع من نظام CRM نفسه.',
  'Demander une démo promoteurs': 'اطلبوا عرضًا توضيحيًا للمنعشين العقاريين',
  'Voir les programmes en ligne': 'عرض المشاريع المنشورة',
  'Ce que voient vos acheteurs': 'ما يراه مشتروكم',
  'Un programme neuf dans Atlas Immobilier': 'مشروع سكني جديد على Atlas Immobilier',
  'Ajoutez la visite 3D du programme et de chaque lot (Matterport, Kuula, Momento360, CloudPano, YouTube, Vimeo) : elle s’affiche sur la page publique du programme.':
    'أضيفوا الجولة الافتراضية ثلاثية الأبعاد للمشروع ولكل وحدة (Matterport وKuula وMomento360 وCloudPano وYouTube وVimeo): تظهر في الصفحة العمومية للمشروع.',
  'Sur la page du programme, l’acheteur calcule sa mensualité à partir du prix du lot, de son apport, du taux de sa banque et de la durée.':
    'في صفحة المشروع، يحسب المشتري قسطه الشهري انطلاقًا من ثمن الوحدة ومساهمته الشخصية وسعر الفائدة لدى بنكه والمدة.',
  'Réservation en ligne par l’acheteur': 'الحجز عبر الإنترنت من طرف المشتري',
  'L’acheteur réserve un lot disponible depuis le portail : le lot est bloqué 7 jours, le dossier arrive dans votre CRM et l’agence est alertée pour confirmer la vente.':
    'يحجز المشتري وحدة متاحة من البوابة: تُجمَّد الوحدة 7 أيام، ويصل الملف إلى نظام CRM لديكم، وتتوصل الوكالة بتنبيه لتأكيد البيع.',
  'Statistiques par programme': 'إحصاءات كل مشروع',
  'Consultations de la page publique, réservations en ligne et par l’agence, ventes confirmées, lots vendus et montant des ventes.':
    'مشاهدات الصفحة العمومية، والحجوزات عبر الإنترنت ومن طرف الوكالة، والمبيعات المؤكدة، والوحدات المبيعة، وقيمة المبيعات.',
  'Programmes et lots': 'المشاريع والوحدات',
  'Chaque programme avec ses lots : type, surface, étage, prix, et ce qui reste disponible.':
    'كل مشروع بوحداته: النوع والمساحة والطابق والثمن، وما بقي متاحًا.',
  'Réservations suivies': 'حجوزات تحت المتابعة',
  'Réservez un lot pour un acheteur, notez l’acompte, confirmez la vente ; sans confirmation sous 7 jours, le lot se libère.':
    'احجزوا وحدة لمشترٍ، وسجّلوا التسبيق، وأكّدوا البيع؛ وإذا لم يُؤكَّد خلال 7 أيام، تعود الوحدة متاحة.',
  'Vos acheteurs dans le CRM': 'مشتروكم في نظام CRM',
  'Chaque acheteur est un dossier : relances, rendez-vous, appels et messages WhatsApp au même endroit.':
    'لكل مشترٍ ملف: المتابعات والمواعيد والمكالمات ورسائل WhatsApp في مكان واحد.',
  'Diffusion des annonces': 'نشر الإعلانات',
  'Publiez sur le portail Atlas Immobilier, avec un flux d’annonces pour Mubawab et Avito.':
    'انشروا على بوابة Atlas Immobilier، مع تدفق إعلانات موجّه إلى Mubawab وAvito.',
  'Autres rôles': 'أدوار أخرى',
  'Pour le directeur d’agence': 'لمدير الوكالة',
  'Sachez où en est chaque dossier, sans le demander à l’équipe':
    'اعرفوا أين وصل كل ملف، دون أن تسألوا الفريق',
  'Les leads vont au bon agent selon vos règles, les étapes importantes passent par un manager, et les rapports montrent ce qui avance et ce qui se perd.':
    'يصل كل عميل محتمل إلى الوكيل المناسب وفق قواعدكم، وتمر المراحل المهمة عبر المدير، وتُظهر التقارير ما يتقدم وما يضيع.',
  'Atlas Immobilier pour le directeur d’agence : distribution des leads, validation par un manager, rapports par e-mail, gagnés et perdus, rôles et export des données.':
    'Atlas Immobilier لمدير الوكالة: توزيع العملاء المحتملين، ومصادقة المدير، وتقارير بالبريد الإلكتروني، والملفات الناجحة والخاسرة، والأدوار وتصدير البيانات.',
  'Des leads distribués selon vos règles': 'عملاء محتملون يُوزَّعون وفق قواعدكم',
  'File partagée, agent de l’annonce ou tour de rôle : vous choisissez qui reçoit chaque nouveau contact.':
    'قائمة مشتركة، أو وكيل الإعلان، أو التناوب: أنتم من يختار من يتلقى كل طلب جديد.',
  'Choisir la distribution des leads': 'اختيار طريقة توزيع العملاء المحتملين',
  'Les étapes clés validées': 'مصادقة على المراحل الأساسية',
  'Les passages de statut que vous décidez attendent l’accord d’un manager avant d’être appliqués.':
    'تنتظر تغييرات الحالة التي تحددونها موافقة المدير قبل تطبيقها.',
  'Suivre un dossier et ses passages à valider': 'متابعة الملف والتغييرات التي تنتظر المصادقة',
  'Une équipe pilotée avec des chiffres': 'فريق تقودونه بالأرقام',
  'Tableau de bord, rapports envoyés par e-mail, dossiers gagnés et perdus avec leur raison, parcours des dossiers étape par étape.':
    'لوحة التحكم، وتقارير تصل بالبريد الإلكتروني، والملفات الناجحة والخاسرة مع أسبابها، ومسار الملفات مرحلة بمرحلة.',
  'Formation : piloter l’agence': 'التكوين: قيادة الوكالة',
  'Chacun ses dossiers, l’agence garde tout': 'لكلٍّ ملفاته، والوكالة تحتفظ بكل شيء',
  'Rôles Administrateur, Manager et Agent ; chaque agent peut ne voir que ses dossiers. Quand un agent part, vous désactivez son compte : ses dossiers restent dans l’agence et vous les réattribuez.':
    'أدوار المسؤول والمدير والوكيل، ويمكن أن يقتصر كل وكيل على رؤية ملفاته. وحين يغادر وكيل، تعطّلون حسابه: تبقى ملفاته في الوكالة وتسندونها إلى غيره.',
  'Une fois l’agence vérifiée, la bourse aux mandats vous montre les propriétaires de vos villes qui cherchent une agence.':
    'بعد توثيق الوكالة، يعرض عليكم سوق التفويضات ملاك العقارات في مدنكم الذين يبحثون عن وكالة.',
  'Recevoir des mandats par la bourse': 'تلقّي تفويضات عبر السوق',
  'Vos données à vous': 'بياناتكم ملك لكم',
  'L’administrateur exporte toutes les données de l’agence quand il le veut, et la liste des leads s’exporte en CSV.':
    'يصدّر المسؤول جميع بيانات الوكالة متى شاء، وتُصدَّر قائمة العملاء المحتملين بصيغة CSV.',
  'Ce que vous verrez chaque matin': 'ما سترونه كل صباح',
  'Pour l’agent immobilier': 'للوكيل العقاري',
  'Vos clients, vos messages et vos visites au même endroit': 'عملاؤكم ورسائلكم وزياراتكم في مكان واحد',
  'Chaque client a son dossier, avec ses messages WhatsApp et ses rendez-vous. Une page vous dit qui attend une réponse, et vos visites arrivent dans votre agenda.':
    'لكل عميل ملفه، برسائل WhatsApp ومواعيده. وتخبركم صفحة واحدة بمن ينتظر ردًا، وتصل زياراتكم إلى تقويمكم.',
  'Atlas Immobilier pour l’agent : dossiers clients, WhatsApp dans le dossier, relances et visites, visites réservées en ligne et agenda exporté.':
    'Atlas Immobilier للوكيل العقاري: ملفات العملاء، وWhatsApp داخل الملف، والمتابعات والزيارات، والزيارات المحجوزة عبر الإنترنت، وتصدير المواعيد إلى التقويم.',
  'Un dossier par client': 'ملف لكل عميل',
  'Coordonnées, échanges, rendez-vous et biens proposés : tout l’historique du client, de Nouveau à Gagné.':
    'معلومات الاتصال والمراسلات والمواعيد والعقارات المقترحة: سجل العميل كاملًا، من «جديد» إلى «ناجح».',
  'Suivre un dossier': 'متابعة الملف',
  'WhatsApp depuis le dossier': 'WhatsApp من داخل الملف',
  'Vous écrivez au client sur WhatsApp Business depuis son dossier ; si un collègue reprend le client, il voit toute la conversation.':
    'تراسلون العميل عبر WhatsApp Business من ملفه؛ وإذا تسلّم زميل العميل، يرى المحادثة كلها.',
  'Écrire au client sur WhatsApp': 'مراسلة العميل عبر WhatsApp',
  'Personne sans réponse': 'لا أحد دون رد',
  'Relances et visites liste les clients qui attendent une réponse et les visites à planifier. Quand elle affiche « Rien ne vous attend », vous êtes à jour.':
    'تعرض صفحة \u2068Relances et visites\u2069 العملاء الذين ينتظرون ردًا والزيارات التي يجب برمجتها. وحين تعرض «\u2068Rien ne vous attend\u2069»، فأنتم على اطلاع بكل شيء.',
  'Les clients réservent une visite en ligne, et vos rendez-vous Atlas s’affichent dans Google Agenda, Outlook ou Apple Calendrier.':
    'يحجز العملاء زيارتهم عبر الإنترنت، وتظهر مواعيدكم في Atlas داخل Google Agenda أو Outlook أو Apple Calendrier.',
  'Voir vos rendez-vous dans votre agenda': 'عرض مواعيدكم في تقويمكم',
  'Vos annonces publiées vite': 'إعلاناتكم تُنشر بسرعة',
  'Vous publiez vos biens sur le portail Atlas Immobilier, sur la page de votre agence.':
    'تنشرون عقاراتكم على بوابة Atlas Immobilier، في صفحة وكالتكم.',
  'Formation : publier et diffuser une annonce': 'التكوين: نشر الإعلان وتوزيعه',
  'Une journée type, pas à pas': 'يوم نموذجي، خطوة بخطوة',
  'La formation montre comment enchaîner nouveaux leads, relances et visites dans la journée.':
    'يبيّن التكوين كيف تتعاقب خلال اليوم معالجة العملاء المحتملين الجدد والمتابعات والزيارات.',
  'Formation : la journée type d’un agent': 'التكوين: يوم نموذجي للوكيل',
  'Ce que vous verrez chaque jour': 'ما سترونه كل يوم',
  'Tout ce que fait Atlas Immobilier': 'كل ما يقدّمه Atlas Immobilier',
  'Les fonctions d’Atlas Immobilier, de l’Essentiel au Réseau : la page Tarifs dit à partir de quel niveau chacune est incluse.': 
    'ميزات Atlas Immobilier، من Essentiel إلى Réseau: تبيّن صفحة الأسعار ابتداءً من أي باقة تُشمل كل ميزة.',
  'Catégories de fonctions': 'فئات الميزات',
  'Pour aller plus loin': 'للمزيد',
  'Voyez-les sur vos propres cas': 'شاهدوها على حالاتكم الفعلية',
  'Vos biens en ligne sur le portail Atlas Immobilier, avec la page de votre agence.':
    'عقاراتكم منشورة على بوابة Atlas Immobilier، مع صفحة وكالتكم.',
  'Diffuser vos annonces sur Mubawab et Avito (flux)': 'نشر إعلاناتكم على Mubawab وAvito (تدفق)',
  'Chaque demande devient un dossier qui avance d’étape en étape, avec ses relances et ses visites.':
    'كل طلب يتحول إلى ملف يتقدم من مرحلة إلى أخرى، مع متابعاته وزياراته.',
  'Toute l’équipe écrit au client depuis son dossier, et l’historique reste dans l’agence.':
    'يراسل الفريق كله العميل من ملفه، ويبقى السجل في الوكالة.',
  'Des propriétaires de votre ville qui cherchent une agence, et un espace pour suivre leur mandat.':
    'ملاك من مدينتكم يبحثون عن وكالة، وفضاء لمتابعة تفويضهم.',
  'Des rôles clairs, des leads distribués selon vos règles et des étapes validées par un manager.':
    'أدوار واضحة، وعملاء محتملون يُوزَّعون وفق قواعدكم، ومراحل يصادق عليها المدير.',
  'Ce qui marche, ce qui bloque et où se perdent les dossiers, sans tableur.':
    'ما ينجح، وما يتعثر، وأين تضيع الملفات، دون جداول بيانات.',
  'Le compromis et ses conditions suspensives suivis dans le dossier, jusqu’à la signature.':
    'الوعد بالبيع وشروطه الواقفة تحت المتابعة داخل الملف، حتى التوقيع.',
  'Formation : traiter un lead de bout en bout': 'التكوين: معالجة عميل محتمل من البداية إلى النهاية',
  'Vos données restent les vôtres : vous les exportez quand vous voulez.':
    'بياناتكم تبقى ملكًا لكم: تصدّرونها متى شئتم.',
  'Pages légales en arabe : elles restent en français tant que leur texte n’est pas validé.':
    'الصفحات القانونية بالعربية: تبقى بالفرنسية إلى أن يُعتمد نصها.',
  'Application mobile publiée dans les stores.': 'تطبيق الهاتف منشورًا في متاجر التطبيقات.',
  'Les fonctions d’Atlas Immobilier : dossiers et relances, WhatsApp, bourse aux mandats, équipe, pilotage et export des données, avec leur niveau sur la page Tarifs.': 
    'ميزات Atlas Immobilier: الملفات والمتابعات، وWhatsApp، وسوق التفويضات، والفريق، وقيادة الوكالة وتصدير البيانات، مع باقة كل ميزة في صفحة الأسعار.',
  'Le pipeline des dossiers': 'مسار الملفات',
  'Chaque demande devient un dossier qui avance d’étape en étape, de Nouveau à Gagné.':
    'كل طلب يتحول إلى ملف يتقدم من مرحلة إلى أخرى، من «جديد» إلى «ناجح».',
  'Une colonne par étape': 'عمود لكل مرحلة',
  'Le filtre par agent': 'التصفية حسب الوكيل',
  'La source de chaque prospect': 'مصدر كل عميل محتمل',
  'Pipeline des dossiers dans Atlas Immobilier, une colonne par étape':
    'مسار الملفات في Atlas Immobilier، عمود لكل مرحلة',
  'Le dossier client, avec WhatsApp': 'ملف العميل، مع WhatsApp',
  'Messages WhatsApp, appels, rendez-vous et notes dans le fil du dossier, visibles par l’équipe.':
    'رسائل WhatsApp والمكالمات والمواعيد والملاحظات في سجل الملف، ويطّلع عليها الفريق.',
  'Les messages WhatsApp dans le fil': 'رسائل WhatsApp في السجل',
  'Le prochain rendez-vous': 'الموعد القادم',
  'L’étape du dossier': 'مرحلة الملف',
  'Dossier client dans Atlas Immobilier avec la conversation WhatsApp':
    'ملف عميل في Atlas Immobilier مع محادثة WhatsApp',
  'La bourse aux mandats': 'سوق التفويضات',
  'Les propriétaires de votre ville qui cherchent une agence, et les propositions que vous leur faites.':
    'ملاك العقارات في مدينتكم الذين يبحثون عن وكالة، والعروض التي تقدّمونها لهم.',
  'Les demandes des propriétaires': 'طلبات الملاك',
  'Votre proposition et sa commission': 'عرضكم وعمولته',
  'Le suivi de la réponse': 'متابعة الرد',
  'Bourse aux mandats dans Atlas Immobilier': 'سوق التفويضات في Atlas Immobilier',
  'L’agenda de l’équipe': 'تقويم الفريق',
  'Visites et rappels de toute l’équipe, avec l’export vers votre agenda habituel.':
    'زيارات الفريق كله وتذكيراته، مع التصدير إلى تقويمكم المعتاد.',
  'Les visites réservées en ligne': 'الزيارات المحجوزة عبر الإنترنت',
  'Les rappels de relance': 'تذكيرات المتابعة',
  'L’export vers votre agenda': 'التصدير إلى تقويمكم',
  'Agenda des visites dans Atlas Immobilier': 'تقويم الزيارات في Atlas Immobilier',
  'Le tableau de bord': 'لوحة التحكم',
  'Indicateurs clés, derniers dossiers et annonces récentes : l’activité de l’agence en un écran.':
    'المؤشرات الأساسية وآخر الملفات وأحدث الإعلانات: نشاط الوكالة في شاشة واحدة.',
  'Les indicateurs clés': 'المؤشرات الأساسية',
  'Les derniers dossiers': 'آخر الملفات',
  'Les annonces récentes': 'أحدث الإعلانات',
  'Tableau de bord de l’agence dans Atlas Immobilier': 'لوحة تحكم الوكالة في Atlas Immobilier',
  'La page publique d’un programme': 'الصفحة العمومية لمشروع عقاري',
  'Visite 3D, lots disponibles, simulateur de crédit et réservation en ligne par l’acheteur.':
    'جولة افتراضية ثلاثية الأبعاد، ووحدات متاحة، ومحاكي القرض، والحجز عبر الإنترنت من طرف المشتري.',
  'La visite 3D': 'الجولة الافتراضية ثلاثية الأبعاد',
  'Les lots encore disponibles': 'الوحدات التي ما تزال متاحة',
  'Le simulateur de crédit': 'محاكي القرض',
  'Page publique d’un programme neuf sur le portail Atlas Immobilier':
    'الصفحة العمومية لمشروع سكني جديد على بوابة Atlas Immobilier',
  'Atlas Immobilier en 3 minutes': 'Atlas Immobilier في 3 دقائق',
  'Un lead qui arrive, son dossier, WhatsApp, la visite, puis le pilotage de l’agence.':
    'عميل محتمل يصل، وملفه، وWhatsApp، والزيارة، ثم قيادة الوكالة.',
  '3 min': '3 د',
  '6 min': '6 د',
  '8 min': '8 د',
  'Atlas Immobilier en 3 minutes, en darija': 'Atlas Immobilier في 3 دقائق، بالدارجة',
  'La même présentation, en darija, sous-titrée en français.':
    'التقديم نفسه بالدارجة، مع ترجمة مكتوبة بالفرنسية.',
  'Démo enregistrée : une journée d’agence': 'عرض توضيحي مسجَّل: يوم في وكالة',
  'Distribution des leads, relances, bourse aux mandats et rapports, sur les données d’exemple.':
    'توزيع العملاء المحتملين، والمتابعات، وسوق التفويضات، والتقارير، على بيانات تجريبية.',
  'Démo enregistrée : un programme neuf': 'عرض توضيحي مسجَّل: مشروع سكني جديد',
  'Programme et lots, visite 3D, simulateur de crédit, réservation en ligne et statistiques.':
    'المشروع والوحدات، والجولة الافتراضية ثلاثية الأبعاد، ومحاكي القرض، والحجز عبر الإنترنت، والإحصاءات.',
  'Venez avec vos clients, pas avec une page blanche': 'انتقلوا مع عملائكم، لا مع صفحة فارغة',
  'Vos leads et vos annonces, qu’ils soient dans Excel, Google Sheets ou un autre CRM, s’importent dans Atlas Immobilier depuis un fichier. Chaque lead devient un dossier, chaque annonce un brouillon, attribués à la personne qui importe.':
    'يُستورَد عملاؤكم المحتملون وإعلاناتكم إلى Atlas Immobilier من ملف، سواء كانت في Excel أو Google Sheets أو في نظام CRM آخر. يصبح كل عميل محتمل ملفًا، وكل إعلان مسودة، ويُسنَدان إلى الشخص الذي يستورد.',
  'Télécharger le modèle CSV': 'تحميل نموذج CSV',
  'Nous envoyer votre fichier': 'أرسلوا إلينا ملفكم',
  'Vos leads, en quatre étapes': 'عملاؤكم المحتملون، في أربع خطوات',
  'Téléchargez le modèle.': 'حمّلوا النموذج.',
  'Il contient la ligne d’en-tête attendue, avec les noms de colonnes en anglais : ne les traduisez pas.':
    'يحتوي على سطر العناوين المطلوب، بأسماء أعمدة بالإنجليزية: لا تترجموها.',
  'Remplissez-le': 'املؤوه',
  'dans Excel ou Google Sheets : une ligne par client, en copiant vos colonnes sous celles du modèle.':
    'في Excel أو Google Sheets: سطر لكل عميل، بنسخ أعمدتكم تحت أعمدة النموذج.',
  'Enregistrez en CSV.': 'احفظوه بصيغة CSV.',
  'Virgules ou points-virgules, les deux sont lus : le CSV d’Excel en français, avec ses accents, s’importe tel quel.':
    'تُقرأ الفواصل والفواصل المنقوطة معًا: يُستورَد ملف CSV الصادر عن Excel بالفرنسية، بحروفه المشكولة، كما هو.',
  'Importez-le': 'استوردوه',
  'depuis Dossiers → Importer, puis choisissez quoi faire des doublons. Atlas affiche le nombre de lignes réussies, ignorées et en erreur, avec la ligne et la colonne de chaque erreur.':
    'من \u2068Dossiers → Importer\u2069، ثم اختاروا ما يُفعل بالملفات المكررة. يعرض Atlas عدد الأسطر الناجحة والمتجاهَلة والخاطئة، مع سطر كل خطأ وعموده.',
  'Les colonnes du fichier': 'أعمدة الملف',
  'Une colonne obligatoire vide rend la ligne invalide : elle est signalée et n’est pas importée.':
    'العمود الإلزامي الفارغ يجعل السطر غير صالح: يُشار إليه ولا يُستورَد.',
  'Colonne': 'العمود',
  'Obligatoire': 'إلزامي',
  'Contenu': 'المحتوى',
  'Valeurs possibles pour': 'القيم الممكنة لـ',
  'Les doublons': 'الملفات المكررة',
  'Un client déjà présent avec le même téléphone est un doublon. Vous choisissez au moment de l’import :':
    'العميل الموجود سلفًا برقم الهاتف نفسه يُعدّ مكررًا. وتختارون عند الاستيراد:',
  'Vos annonces et leurs propriétaires': 'إعلاناتكم وملاكها',
  'Pas de modèle à suivre : gardez les colonnes de votre fichier Excel (.xlsx) ou CSV, avec une ligne d’en-têtes et une ligne par annonce. Depuis Annonces → Importer depuis Excel :':
    'لا نموذج يجب اتباعه: احتفظوا بأعمدة ملف Excel (.xlsx) أو CSV الخاص بكم، مع سطر للعناوين وسطر لكل إعلان. ومن \u2068Annonces → Importer depuis Excel\u2069:',
  'Choisissez le fichier.': 'اختاروا الملف.',
  '10 Mo et 2 000 annonces au plus par fichier. Un ancien fichier .xls s’enregistre d’abord en .xlsx.':
    '10 ميغابايت و2.000 إعلان كحد أقصى لكل ملف. ويُحفظ الملف القديم بصيغة .xls أولًا بصيغة .xlsx.',
  'Vérifiez la correspondance des colonnes.': 'تحققوا من مطابقة الأعمدة.',
  'Atlas propose un champ pour chaque colonne d’après son titre et en montre des exemples ; vous corrigez ce qui ne va pas et ignorez le reste.':
    'يقترح Atlas حقلًا لكل عمود حسب عنوانه ويعرض أمثلة منه؛ فتصحّحون ما لا يناسب وتتجاهلون الباقي.',
  'Choisissez vente ou location': 'اختاروا البيع أو الكراء',
  'pour les lignes dont le fichier ne le dit pas, puis importez. Atlas affiche les annonces créées et, pour chaque ligne refusée ou incomplète, sa ligne, sa colonne et la raison.':
    'للأسطر التي لا يحدد فيها الملف ذلك، ثم استوردوا. يعرض Atlas الإعلانات المُنشأة، ولكل سطر مرفوض أو ناقص رقمه وعموده والسبب.',
  'Seule la ville est obligatoire. Une ligne sans ville, ou avec un prix ou une surface illisible, est signalée et n’est pas importée.':
    'المدينة وحدها إلزامية. والسطر الذي لا مدينة فيه، أو الذي يتضمن ثمنًا أو مساحة غير مقروءة، يُشار إليه ولا يُستورَد.',
  'Champ': 'الحقل',
  'Ce qu’Atlas lit': 'ما يقرؤه Atlas',
  'Ce qui ne s’importe pas encore': 'ما لا يُستورَد بعد',
  'Envoyez-nous votre fichier par le formulaire de contact : nous regardons avec vous comment reprendre le reste.':
    'أرسلوا إلينا ملفكم عبر استمارة الاتصال: ندرس معكم كيفية نقل الباقي.',
  'Et si vous partez un jour ?': 'وإذا قررتم المغادرة يومًا ما؟',
  'L’administrateur exporte toutes les données de l’agence depuis Paramètres → Export des données, et la liste des leads s’exporte en CSV. L’abonnement mensuel est sans engagement.':
    'يصدّر المسؤول جميع بيانات الوكالة من \u2068Paramètres → Export des données\u2069، وتُصدَّر قائمة العملاء المحتملين بصيغة CSV. والاشتراك الشهري دون التزام.',
  'Sécurité et données →': 'الأمان والبيانات ←',
  'Voyez vos propres clients dans Atlas Immobilier': 'شاهدوا عملاءكم أنتم في Atlas Immobilier',
  'Nom du client, 255 caractères au plus.': 'اسم العميل، 255 حرفًا كحد أقصى.',
  'Téléphone du client. Il sert aussi à repérer les doublons.':
    'هاتف العميل. ويُستعمل أيضًا لرصد الملفات المكررة.',
  'E-mail du client.': 'البريد الإلكتروني للعميل.',
  'Par où le client est arrivé, avec l’une des valeurs ci-dessous.': 'من أين جاء العميل، بإحدى القيم أدناه.',
  'Précision libre sur la source, par exemple le nom du portail ou de la campagne.':
    'توضيح حر عن المصدر، مثل اسم البوابة أو الحملة.',
  'Vos notes sur le client.': 'ملاحظاتكم عن العميل.',
  'Nombre entier de 0 à 100, si votre ancien outil en donnait un.':
    'عدد صحيح من 0 إلى 100، إذا كانت أداتكم السابقة تعطيه.',
  'site web ou portail': 'موقع إلكتروني أو بوابة',
  'téléphone': 'هاتف',
  'e-mail': 'بريد إلكتروني',
  'réseaux sociaux': 'شبكات التواصل الاجتماعي',
  'recommandation': 'توصية',
  'visite à l’agence': 'زيارة إلى الوكالة',
  'application mobile': 'تطبيق الهاتف',
  'inconnue': 'غير معروف',
  'Ignorer les doublons': 'تجاهل المكرر',
  'Le client déjà présent avec ce téléphone est laissé tel quel.': 'يبقى العميل الموجود بهذا الهاتف كما هو.',
  'Écraser les doublons': 'استبدال المكرر',
  'Ses informations sont mises à jour avec celles du fichier.': 'تُحدَّث معلوماته بمعلومات الملف.',
  'Créer de nouveaux prospects': 'إنشاء عملاء محتملين جدد',
  'Un nouveau dossier est créé même si le téléphone existe déjà.':
    'يُنشأ ملف جديد حتى لو كان الهاتف موجودًا.',
  'Titre': 'العنوان',
  'Repris tel quel. S’il manque, Atlas écrit « Appartement à Casablanca » d’après le type de bien et la ville.':
    'يُنقل كما هو. وإذا غاب، يكتب Atlas عنوانًا مثل «\u2068Appartement à Casablanca\u2069» حسب نوع العقار والمدينة.',
  'Vente, location, bail ou échange, en toutes lettres (« à vendre », « à louer » aussi).':
    'بيع أو كراء أو إيجار أو مبادلة، مكتوبة بالحروف (وتُقبل أيضًا «\u2068à vendre\u2069» و«\u2068à louer\u2069»).',
  'Appartement, maison (villa, riad, duplex), studio ou local commercial (bureau, magasin). Un autre type est laissé vide et signalé.':
    'شقة، أو منزل (فيلا، رياض، دوبليكس)، أو استوديو، أو محل تجاري (مكتب، متجر). وأي نوع آخر يُترك فارغًا ويُشار إليه.',
  'Obligatoire.': 'إلزامي.',
  'Adresse': 'العنوان البريدي',
  'Adresse ou quartier.': 'العنوان أو الحي.',
  'Surface et prix': 'المساحة والثمن',
  'Des nombres, avec ou sans espaces, « m² », « DH » ou « MAD » : « 1 850 000 DH » se lit 1850000.':
    'أعداد، بفراغات أو دونها، مع «m²» أو «DH» أو «MAD»: تُقرأ «\u20681 850 000 DH\u2069» على أنها 1850000.',
  'Devise': 'العملة',
  'MAD par défaut ; EUR et USD aussi.': 'MAD افتراضيًا، وكذلك EUR وUSD.',
  'Reprise telle quelle.': 'يُنقل كما هو.',
  'Propriétaire': 'المالك',
  'Nom, téléphone et e-mail. Avec un téléphone, il devient un dossier de mandat (vente ou location) lié à son annonce.':
    'الاسم والهاتف والبريد الإلكتروني. وإذا توفر الهاتف، يصبح ملف تفويض (بيع أو كراء) مرتبطًا بإعلانه.',
  'En brouillon': 'مسودات',
  'aucune annonce n’est publiée par l’import ; vous les relisez, ajoutez les photos et publiez.':
    'لا يُنشر أي إعلان عند الاستيراد؛ تراجعونها، وتضيفون الصور، ثم تنشرون.',
  'Rien n’est envoyé': 'لا يُرسَل أي شيء',
  'les propriétaires importés ne reçoivent aucun message.': 'لا يتلقى الملاك المستوردون أي رسالة.',
  'Fichier corrigé': 'ملف مصحَّح',
  'réimportez-le : une annonce de même titre, ville et adresse déjà présente est ignorée.':
    'أعيدوا استيراده: يُتجاهَل الإعلان الموجود سلفًا بالعنوان والمدينة والعنوان البريدي نفسها.',
  'L’historique des échanges avec vos clients': 'سجل المراسلات مع عملائكم',
  'Les documents et les photos': 'الوثائق والصور',
  'Passer d’Excel ou d’un autre CRM à Atlas Immobilier : importez vos leads en CSV et vos annonces depuis Excel, avec la marche à suivre.':
    'الانتقال من Excel أو من نظام CRM آخر إلى Atlas Immobilier: استوردوا عملاءكم المحتملين بصيغة CSV وإعلاناتكم من Excel، مع الخطوات المتبعة.',
  'Les données de votre agence restent les vôtres': 'بيانات وكالتكم تبقى ملكًا لكم',
  'Ce que fait Atlas Immobilier aujourd’hui pour protéger vos clients, vos mandats et votre équipe, et ce que nous publierons avant l’ouverture.':
    'ما يقوم به Atlas Immobilier اليوم لحماية عملائكم وتفويضاتكم وفريقكم، وما سننشره قبل الافتتاح.',
  'Publié ici avant l’ouverture de la plateforme': 'يُنشر هنا قبل افتتاح المنصة',
  'Ces informations ne sont pas encore définitives. Plutôt que de les annoncer trop tôt, nous les ajouterons sur cette page et dans la politique de confidentialité avant l’ouverture :':
    'هذه المعلومات ليست نهائية بعد. وبدل الإعلان عنها قبل الأوان، سنضيفها إلى هذه الصفحة وإلى سياسة الخصوصية قبل الافتتاح:',
  'Une question sur vos données ?': 'سؤال عن بياناتكم؟',
  'Notre équipe vous répond par le formulaire de contact.': 'يجيبكم فريقنا عبر استمارة الاتصال.',
  'Chaque agence chez elle': 'كل وكالة في فضائها الخاص',
  'Les données d’une agence ne sont visibles que par ses membres : chaque requête est filtrée sur l’agence de la personne connectée.':
    'لا يطّلع على بيانات الوكالة إلا أعضاؤها: كل طلب يُصفّى حسب وكالة الشخص المتصل.',
  'Une connexion qui ne porte aucune agence est refusée.': 'يُرفض كل اتصال لا يرتبط بأي وكالة.',
  'Pour consulter l’espace d’une agence, l’équipe Atlas Immobilier ouvre un accès motivé, limité à 60 minutes, en lecture seule et inscrit au journal de la plateforme. Un bandeau le signale dans l’espace de l’agence.':
    'للاطلاع على فضاء وكالة ما، يفتح فريق Atlas Immobilier ولوجًا مُعلَّلًا، محدودًا في 60 دقيقة، للقراءة فقط ومُسجَّلًا في سجل المنصة. ويُنبّه شريط إلى ذلك في فضاء الوكالة.',
  'Une application reliée à l’agence ne voit que ce que voit la personne qui l’autorise. Chacun retire ses autorisations dans Paramètres → Applications autorisées ; un compte désactivé perd les siennes.':
    'لا يرى التطبيق المربوط بالوكالة إلا ما يراه الشخص الذي أذن له. ويسحب كل واحد أذوناته من \u2068Paramètres → Applications autorisées\u2069؛ ويفقد الحساب المعطَّل أذوناته.',
  'Des comptes protégés': 'حسابات محمية',
  'La connexion passe par un serveur d’identité dédié, qui gère les mots de passe.':
    'يمر تسجيل الدخول عبر خادم هوية مخصص، يدير كلمات المرور.',
  'Chaque membre peut activer la double authentification et voir les appareils connectés à son compte, dans Paramètres → Sécurité.':
    'يمكن لكل عضو تفعيل المصادقة الثنائية والاطلاع على الأجهزة المتصلة بحسابه، من \u2068Paramètres → Sécurité\u2069.',
  'Un compte par personne : l’historique dit qui a fait quoi.': 'حساب لكل شخص: يبيّن السجل من فعل ماذا.',
  'Chacun voit ce qui le concerne': 'كلٌّ يرى ما يعنيه',
  'Trois rôles : Administrateur, Manager et Agent.': 'ثلاثة أدوار: المسؤول والمدير والوكيل.',
  'Un réglage réserve à chaque agent ses propres dossiers ; managers et administrateur gardent la vue d’ensemble.':
    'إعداد يحصر كل وكيل في ملفاته؛ ويحتفظ المديرون والمسؤول بالرؤية الشاملة.',
  'Les réglages sensibles sont réservés à l’administrateur : WhatsApp Business, abonnement, export des données.':
    'الإعدادات الحساسة مقصورة على المسؤول: WhatsApp Business، والاشتراك، وتصدير البيانات.',
  'Un compte désactivé ne se connecte plus, et ses dossiers restent dans l’agence.':
    'الحساب المعطَّل لا يمكنه تسجيل الدخول، وتبقى ملفاته في الوكالة.',
  'Une trace de chaque changement': 'أثر لكل تغيير',
  'Chaque dossier garde son journal détaillé : changements de statut, messages, modifications, avec leur auteur et leur date.':
    'يحتفظ كل ملف بسجله المفصل: تغييرات الحالة، والرسائل، والتعديلات، مع صاحبها وتاريخها.',
  'Le consentement du client à être contacté sur WhatsApp s’enregistre dans son dossier.':
    'تُسجَّل في ملف العميل موافقته على التواصل معه عبر WhatsApp.',
  'Vos données, que vous emportez': 'بياناتكم، تأخذونها معكم',
  'L’administrateur exporte toutes les données de l’agence dans un fichier : annonces, dossiers et leur historique, contacts, activités, messages, rendez-vous, tâches, consentements et liste des documents.':
    'يصدّر المسؤول جميع بيانات الوكالة في ملف واحد: الإعلانات، والملفات وسجلها، وجهات الاتصال، والأنشطة، والرسائل، والمواعيد، والمهام، والموافقات، وقائمة الوثائق.',
  'Le lien de téléchargement expire et ne sert qu’un nombre limité de fois. Les fichiers des documents ne sont pas dans l’export, ni les clés et secrets.':
    'تنتهي صلاحية رابط التحميل، ولا يُستعمل إلا عددًا محدودًا من المرات. ولا يتضمن التصدير ملفات الوثائق ولا المفاتيح والبيانات السرية.',
  'La liste des leads s’exporte aussi en CSV.': 'وتُصدَّر قائمة العملاء المحتملين أيضًا بصيغة CSV.',
  'L’hébergeur et le pays où les données sont hébergées': 'مزوّد الاستضافة والبلد الذي تُستضاف فيه البيانات',
  'Les sous-traitants qui traitent des données pour Atlas Immobilier':
    'المتعاقدون من الباطن الذين يعالجون بيانات لحساب Atlas Immobilier',
  'Les durées de conservation': 'مدد الاحتفاظ بالبيانات',
  'Le numéro de récépissé de la Commission nationale de contrôle de la protection des données à caractère personnel (CNDP)':
    'رقم وصل التصريح لدى اللجنة الوطنية لمراقبة حماية المعطيات ذات الطابع الشخصي (CNDP)',
  'Comment Atlas Immobilier protège les données des agences : séparation des agences, double authentification, rôles, journal des dossiers et export des données.':
    'كيف يحمي Atlas Immobilier بيانات الوكالات: الفصل بين الوكالات، والمصادقة الثنائية، والأدوار، وسجل الملفات، وتصدير البيانات.',
  'Ce qui change dans Atlas Immobilier': 'ما يتغير في Atlas Immobilier',
  'Chaque changement visible par votre agence, daté du jour où il est arrivé dans l’application.':
    'كل تغيير تراه وكالتكم، مؤرَّخ بيوم وصوله إلى المنصة.',
  'Voir l’outil tel qu’il est aujourd’hui': 'شاهدوا المنصة كما هي اليوم',
  'Ce qui change dans Atlas Immobilier, daté : nouvelles fonctions, aide et sécurité.':
    'ما يتغير في Atlas Immobilier، مؤرَّخًا: ميزات جديدة، ومساعدة، وأمان.',
  'Messages WhatsApp signés, photos jusqu’à 10 Mo': 'رسائل WhatsApp موقَّعة، وصور حتى 10 ميغابايت',
  'Un message WhatsApp reçu n’est accepté que s’il porte la signature de Meta.':
    'لا تُقبل رسالة WhatsApp واردة إلا إذا حملت توقيع Meta.',
  'Photos, documents et logos sont acceptés jusqu’à 10 Mo par fichier ; au-delà, un message clair le dit.':
    'تُقبل الصور والوثائق والشعارات حتى 10 ميغابايت للملف الواحد؛ وما زاد عن ذلك تُوضّحه رسالة صريحة.',
  'Des outils de l’agence reliés à Atlas': 'أدوات الوكالة مربوطة بـ Atlas',
  'L’API crée des leads, ajoute des notes, lit les annonces publiées et les rendez-vous, et prévient vos outils des nouveaux dossiers, messages et rendez-vous.':
    'تُنشئ الواجهة البرمجية عملاء محتملين، وتضيف ملاحظات، وتقرأ الإعلانات المنشورة والمواعيد، وتُخطر أدواتكم بالملفات والرسائل والمواعيد الجديدة.',
  'Chaque clé a sa portée (lecture, ou lecture et écriture) et sa limite de requêtes par minute.':
    'لكل مفتاح نطاقه (قراءة، أو قراءة وكتابة) وحدّه من الطلبات في الدقيقة.',
  'Un outil développé pour l’agence peut se relier par OAuth : chaque membre l’autorise, puis retire son autorisation quand il veut.':
    'يمكن لأداة طُوِّرت للوكالة أن تُربط عبر OAuth: يأذن لها كل عضو، ثم يسحب إذنه متى شاء.',
  'Une annonce en cinq étapes, des rapports en français': 'إعلان في خمس مراحل، وتقارير بالفرنسية',
  'La création d’une annonce se fait par étapes : Infos de base, Localisation, Caractéristiques, Photos, Description et publication. La saisie est gardée quand on revient à une étape.':
    'يتم إنشاء الإعلان على مراحل: \u2068Infos de base\u2069، \u2068Localisation\u2069، \u2068Caractéristiques\u2069، \u2068Photos\u2069، \u2068Description et publication\u2069. وتُحفظ المدخلات عند الرجوع إلى مرحلة سابقة.',
  'Les annonces s’affichent en liste avec aperçu ou en cartes.': 'تُعرض الإعلانات في قائمة مع معاينة أو في بطاقات.',
  'Les rapports sont en français, à l’écran comme en CSV et en PDF, et les indicateurs sans donnée affichent « — » au lieu de 0.':
    'التقارير بالفرنسية، على الشاشة وبصيغتي CSV وPDF، والمؤشرات التي لا بيانات لها تعرض «—» بدل 0.',
  'La bourse aux mandats sur une seule page': 'سوق التفويضات في صفحة واحدة',
  'Quatre onglets : Bourse, Demandes directes, Mes propositions et Mandats. Le nombre d’un onglet dit ce qui attend l’agence.':
    'أربعة تبويبات: \u2068Bourse\u2069، \u2068Demandes directes\u2069، \u2068Mes propositions\u2069، \u2068Mandats\u2069. ويدلّ العدد على كل تبويب على ما ينتظر الوكالة.',
  'La réponse s’écrit à côté de la demande, et un texte commencé est gardé.':
    'يُكتب الرد بجانب الطلب، ويُحفظ النص الذي بُدئ في كتابته.',
  'La fiche d’un dossier autour de l’onglet Suivi': 'بطاقة الملف حول تبويب \u2068Suivi\u2069',
  'En haut, le client, les boutons d’appel et les étapes du dossier, à choisir d’un clic.':
    'في الأعلى: العميل، وأزرار الاتصال، ومراحل الملف التي تُختار بنقرة واحدة.',
  'L’onglet Suivi montre le projet du client, les échanges et les biens qui lui correspondent, avec « Envoyer » et « Visite » sur place.':
    'يعرض تبويب \u2068Suivi\u2069 مشروع العميل، والمراسلات، والعقارات التي تناسبه، مع زرّي «\u2068Envoyer\u2069» و«\u2068Visite\u2069» في المكان نفسه.',
  'Cinq onglets au lieu de dix : Suivi, Rendez-vous, Compromis et documents, Client et accords, Activité.':
    'خمسة تبويبات بدل عشرة: \u2068Suivi\u2069، \u2068Rendez-vous\u2069، \u2068Compromis et documents\u2069، \u2068Client et accords\u2069، \u2068Activité\u2069.',
  'Dossiers': 'الملفات',
  'Accès': 'الولوج',
  'Un refus d’accès qui dit pourquoi': 'رفض الولوج مع ذكر السبب',
  'Quand un compte n’est rattaché à aucune agence ou n’a pas le rôle demandé, la page d’accès refusé en donne la raison.':
    'حين لا يكون الحساب مرتبطًا بأي وكالة أو لا يملك الدور المطلوب، تذكر صفحة رفض الولوج السبب.',
  'Elle montre le compte, ses rôles et son agence, et propose d’aller à son espace, de revenir en arrière ou de se reconnecter.':
    'وتعرض الحساب وأدواره ووكالته، وتقترح الذهاب إلى فضائه أو الرجوع أو إعادة تسجيل الدخول.',
  'Aide': 'المساعدة',
  'Centre d’aide, formation et cours CRM': 'مركز المساعدة والتكوين ودروس CRM',
  '11 articles d’aide, 5 modules de formation à l’outil et 6 leçons de cours CRM, ouverts à tous depuis le pied de page.':
    '11 مقال مساعدة، و5 وحدات للتكوين على المنصة، و6 دروس CRM، متاحة للجميع من أسفل الصفحة.',
  'Mandats': 'التفويضات',
  'Le document de mandat, depuis la bourse aux mandats': 'وثيقة التفويض، من سوق التفويضات',
  'Un mandat accepté sur la bourse produit son document : parties, bien, durée, commission et qui la paie, prestations.':
    'كل تفويض مقبول في السوق تُنتَج وثيقته: الأطراف، والعقار، والمدة، والعمولة ومن يؤديها، والخدمات.',
  'La signature en ligne du propriétaire et de l’agence s’ouvrira quand le modèle aura été validé par un juriste ; d’ici là, le mandat se signe sur papier.':
    'سيُفتح التوقيع الإلكتروني للمالك والوكالة بعد أن يصادق مختص قانوني على النموذج؛ وإلى ذلك الحين، يُوقَّع التفويض على الورق.',
  'Sécurité': 'الأمان',
  'Sécurité renforcée': 'أمان معزَّز',
  'Le portail public limite le nombre de demandes par adresse, réservation de lot en ligne comprise.':
    'تحدّ البوابة العمومية عدد الطلبات لكل عنوان، بما في ذلك حجز الوحدات عبر الإنترنت.',
  'Les sauvegardes de la base de données sont outillées.': 'أصبحت للنسخ الاحتياطية لقاعدة البيانات أدواتها.',
  'Atlas Immobilier avec les outils que vous utilisez déjà':
    'Atlas Immobilier مع الأدوات التي تستعملونها أصلًا',
  'Ce que l’application relie aujourd’hui, et où le régler. Rien d’autre n’est annoncé ici.':
    'ما تربطه المنصة اليوم، وأين يُضبط. ولا يُعلن هنا عن أي شيء آخر.',
  'Mise en place :': 'طريقة الإعداد:',
  'Un outil vous manque ? Dites-le-nous : les demandes des agences décident de la suite.':
    'تحتاجون أداة غير موجودة؟ أخبرونا: طلبات الوكالات هي التي تحدد الخطوات القادمة.',
  'Voyez ces intégrations sur vos propres données': 'شاهدوا هذا الربط على بياناتكم أنتم',
  'Messagerie': 'المراسلة',
  'Vos agents écrivent aux clients depuis leur dossier, par l’API officielle de Meta. Les réponses arrivent dans le dossier et l’historique reste dans l’agence.':
    'يراسل وكلاؤكم العملاء من ملفاتهم، عبر الواجهة البرمجية الرسمية لشركة Meta. وتصل الردود إلى الملف ويبقى السجل في الوكالة.',
  'L’administrateur relie le compte WhatsApp Business de l’agence dans Paramètres → Intégrations, carte WhatsApp Business.':
    'يربط المسؤول حساب WhatsApp Business الخاص بالوكالة من \u2068Paramètres → Intégrations\u2069، بطاقة WhatsApp Business.',
  'Twilio': 'Twilio',
  'Téléphonie': 'الهاتف',
  'Vos agents appellent les clients avec le numéro de l’agence : Atlas fait sonner le téléphone de l’agent, puis appelle le client. L’appel est noté seul dans le dossier.':
    'يتصل وكلاؤكم بالعملاء برقم الوكالة: يرنّ Atlas هاتف الوكيل أولًا، ثم يتصل بالعميل. وتُسجَّل المكالمة تلقائيًا في الملف.',
  'L’administrateur relie le compte Twilio de l’agence dans Paramètres → Intégrations, carte Téléphonie.':
    'يربط المسؤول حساب Twilio الخاص بالوكالة من \u2068Paramètres → Intégrations\u2069، بطاقة \u2068Téléphonie\u2069.',
  'Diffusion d’annonces': 'نشر الإعلانات',
  'Atlas tient à jour un flux de vos annonces publiées, photos comprises, que Mubawab lit régulièrement.':
    'يُحدِّث Atlas باستمرار تدفقًا لإعلاناتكم المنشورة، مع صورها، يقرؤه Mubawab بانتظام.',
  'Paramètres → Intégrations, carte Mubawab : créez l’adresse du flux et transmettez-la à Mubawab, selon votre contrat avec le portail.':
    '\u2068Paramètres → Intégrations\u2069، بطاقة Mubawab: أنشئوا عنوان التدفق وأرسلوه إلى Mubawab، وفق عقدكم مع البوابة.',
  'Le même flux, au format attendu par Avito Immobilier. La carte montre le nombre d’annonces du flux et la dernière lecture par le portail.':
    'التدفق نفسه، بالصيغة التي يطلبها Avito Immobilier. وتعرض البطاقة عدد الإعلانات في التدفق وآخر قراءة من طرف البوابة.',
  'Paramètres → Intégrations, carte Avito Immobilier.':
    '\u2068Paramètres → Intégrations\u2069، بطاقة Avito Immobilier.',
  'Google Agenda, Outlook, Apple Calendrier': 'Google Agenda وOutlook وApple Calendrier',
  'Agenda': 'التقويم',
  'Chaque membre abonne son agenda habituel à ses rendez-vous Atlas. L’abonnement est en lecture : les rendez-vous se créent dans Atlas.':
    'يشترك كل عضو من تقويمه المعتاد في مواعيده على Atlas. والاشتراك للقراءة فقط: تُنشأ المواعيد في Atlas.',
  'Paramètres → Intégrations, carte « Mon agenda ». La connexion directe à Google Agenda ou Outlook se règle dans Paramètres → Agenda quand elle est activée pour votre agence.':
    '\u2068Paramètres → Intégrations\u2069، بطاقة «\u2068Mon agenda\u2069». ويُضبط الربط المباشر مع Google Agenda أو Outlook من \u2068Paramètres → Agenda\u2069 حين يكون مفعّلًا لوكالتكم.',
  'Excel et CSV': 'Excel وCSV',
  'Fichiers': 'الملفات',
  'Vos leads s’importent depuis un fichier CSV. La liste des leads et l’ensemble des données de l’agence s’exportent.':
    'يُستورَد عملاؤكم المحتملون من ملف CSV. وتُصدَّر قائمة العملاء المحتملين ومجموع بيانات الوكالة.',
  'La page Changer d’outil donne la marche à suivre et le modèle de fichier.':
    'تقدّم صفحة «تغيير الأداة» الخطوات المتبعة ونموذج الملف.',
  'API et webhooks': 'واجهة برمجية وwebhooks',
  'Vos propres outils': 'أدواتكم الخاصة',
  'Le site de l’agence ou un outil d’automatisation crée des leads dans Atlas, lit les annonces publiées et les rendez-vous, et reçoit les nouveaux dossiers, messages et rendez-vous dès qu’ils arrivent.':
    'يُنشئ موقع الوكالة أو أداة أتمتة عملاء محتملين في Atlas، ويقرأ الإعلانات المنشورة والمواعيد، ويتلقى الملفات والرسائل والمواعيد الجديدة فور وصولها.',
  'L’administrateur crée une clé et ses webhooks dans Paramètres → Accès API. Un outil développé pour l’agence peut aussi se relier par OAuth, depuis Paramètres → Applications : chaque membre autorise l’outil, puis retire son autorisation quand il veut.':
    'يُنشئ المسؤول مفتاحًا وwebhooks الخاصة به من \u2068Paramètres → Accès API\u2069. ويمكن أيضًا لأداة طُوِّرت للوكالة أن تُربط عبر OAuth، من \u2068Paramètres → Applications\u2069: يأذن كل عضو للأداة، ثم يسحب إذنه متى شاء.',
  'Lire la documentation de l’API': 'قراءة توثيق الواجهة البرمجية (بالفرنسية)',
  'Documentation de l’API': 'توثيق الواجهة البرمجية (بالفرنسية)',
  'Accès API et webhooks': 'الوصول إلى الواجهة البرمجية وwebhooks',
  'La publication directe sur Facebook ou Instagram.': 'النشر المباشر على Facebook أو Instagram.',
  'Le lien avec un logiciel de comptabilité.': 'الربط ببرنامج محاسبة.',
  'Ce qu’Atlas Immobilier relie aujourd’hui : WhatsApp Business, Mubawab, Avito, votre agenda, la téléphonie Twilio, l’API et vos fichiers Excel ou CSV.':
    'ما يربطه Atlas Immobilier اليوم: WhatsApp Business، وMubawab، وAvito، وتقويمكم، وهاتف Twilio، والواجهة البرمجية، وملفات Excel أو CSV.',
  'Vous ne trouvez pas votre réponse ?': 'لم تجدوا جوابكم؟',
  'Écrire à l’équipe Atlas Immobilier': 'راسلوا فريق Atlas Immobilier',
  'Fil d’Ariane': 'مسار التصفح',
  'Conseil': 'نصيحة',
  'Articles voisins': 'المقالات المجاورة',
  'Précédent': 'السابق',
  'Suivant': 'التالي',
  'Page introuvable': 'الصفحة غير موجودة',
  'Cette page n’existe pas ou a changé d’adresse.': 'هذه الصفحة غير موجودة أو تغيّر عنوانها.',
  'Retour à : {page}': 'العودة إلى: {page}',
  'Une question sur cette page ?': 'سؤال عن هذه الصفحة؟',
  // Parrainage et programme partenaires (SF-14), non relu par un locuteur natif.
  'Code de parrainage (facultatif)': 'رمز الإحالة (اختياري)',
  'Exemple : ATL7K2': 'مثال: ATL7K2',
  'Parrainage': 'الإحالة',
  'Recommandez Atlas Immobilier à une agence': 'أوصوا وكالة باستخدام أطلس العقارية',
  'Un mois d’abonnement offert pour vous, un essai de 30 jours pour l’agence que vous recommandez.': 'شهر اشتراك مجاني لكم، وتجربة لمدة 30 يومًا للوكالة التي توصون بها.',
  'Les règles': 'القواعد',
  'Vous conseillez des agences sans en être une ?': 'هل تقدمون المشورة للوكالات دون أن تكونوا وكالة؟',
  'Notaires, cabinets et consultants peuvent rejoindre le programme partenaires.': 'يمكن للموثقين والمكاتب والمستشارين الانضمام إلى برنامج الشركاء.',
  'Devenir partenaire': 'كونوا شريكًا',
  'Partagez votre code': 'شاركوا رمزكم',
  'Votre code et votre lien sont dans Paramètres, rubrique Parrainage.': 'تجدون رمزكم ورابطكم في الإعدادات، قسم الإحالة.',
  'L’agence essaie 30 jours': 'الوكالة تجرب 30 يومًا',
  'Elle demande une démo avec votre code, ou ouvre votre lien : le lien reste valable 90 jours dans son navigateur.': 'تطلب عرضًا توضيحيًا برمزكم، أو تفتح رابطكم: يبقى الرابط صالحًا 90 يومًا في متصفحها.',
  'Vous gagnez un mois': 'تربحون شهرًا',
  'Quand l’agence a payé deux mois, ou une année, un mois offert est déduit de votre prochaine facture.': 'عندما تدفع الوكالة شهرين، أو سنة كاملة، يُخصم شهر مجاني من فاتورتكم القادمة.',
  'Jusqu’à 12 mois offerts sur 12 mois.': 'حتى 12 شهرًا مجانيًا خلال 12 شهرًا.',
  'Une agence ne peut pas se recommander elle-même.': 'لا يمكن لوكالة أن توصي بنفسها.',
  'Le premier lien ouvert compte.': 'أول رابط يُفتح هو الذي يُحتسب.',
  'Un mois offert peut être repris si l’agence recommandée est remboursée ou ne paie plus dans les 90 jours.': 'يمكن استرجاع الشهر المجاني إذا استُردت للوكالة الموصى بها مبالغها أو توقفت عن الدفع خلال 90 يومًا.',
  'On vous a donné un code ?': 'هل أعطاكم أحدهم رمزًا؟',
  'Code de parrainage': 'رمز الإحالة',
  'Code reconnu : vous aurez 30 jours d’essai.': 'الرمز صحيح: ستحصلون على 30 يومًا من التجربة.',
  'Ce code n’existe pas. Vérifiez-le auprès de la personne qui vous l’a donné.': 'هذا الرمز غير موجود. تحققوا منه لدى الشخص الذي أعطاكم إياه.',
  'Le parrainage est vérifié par notre équipe avant d’être accordé.': 'يتحقق فريقنا من الإحالة قبل منحها.',
  'Recommandez Atlas Immobilier à une agence : un mois offert pour vous, un essai de 30 jours pour elle.': 'أوصوا وكالة باستخدام أطلس العقارية: شهر مجاني لكم، وتجربة لمدة 30 يومًا لها.',
  'Programme partenaires': 'برنامج الشركاء',
  'Vous conseillez des agences ? Devenez partenaire': 'هل تقدمون المشورة للوكالات؟ كونوا شريكًا',
  'Notaires, cabinets, consultants, promoteurs : recommandez Atlas Immobilier et recevez une prime pour chaque agence qui devient cliente.': 'موثقون، مكاتب، مستشارون، منعشون عقاريون: أوصوا بأطلس العقارية واحصلوا على مكافأة عن كل وكالة تصبح زبونة.',
  'Comment ça marche': 'كيف يعمل البرنامج',
  'Vous êtes une agence cliente ?': 'هل أنتم وكالة زبونة؟',
  'Le parrainage vous offre des mois d’abonnement.': 'الإحالة تمنحكم أشهر اشتراك مجانية.',
  'Le programme est réservé aux professionnels': 'البرنامج مخصص للمهنيين',
  'Il s’adresse aux sociétés et aux auto-entrepreneurs. Vous pouvez quand même recommander Atlas Immobilier à une agence : elle profitera de l’essai.': 'يستهدف الشركات والمقاولين الذاتيين. ويمكنكم مع ذلك أن توصوا وكالة بأطلس العقارية: ستستفيد من التجربة.',
  'Merci, votre candidature est reçue': 'شكرًا، توصلنا بطلبكم',
  'Notre équipe l’étudie et vous répond par e-mail. Le programme démarre avec la signature du contrat partenaire.': 'يدرسه فريقنا ويرد عليكم عبر البريد الإلكتروني. يبدأ البرنامج بتوقيع عقد الشراكة.',
  'Proposer votre candidature': 'قدموا طلبكم',
  'Raison sociale': 'الاسم التجاري',
  'Statut': 'الصفة القانونية',
  'Choisir': 'اختاروا',
  'ICE': 'ICE (التعريف الموحد للمقاولة)',
  'Comment comptez-vous recommander Atlas Immobilier ?': 'كيف تنوون التوصية بأطلس العقارية؟',
  'Envoyer ma candidature': 'إرسال طلبي',
  'Société': 'شركة',
  'Auto-entrepreneur': 'مقاول ذاتي',
  'Une prime égale à un mois de l’offre choisie par l’agence, hors taxes, pour chaque agence devenue cliente.': 'مكافأة تعادل شهرًا من العرض الذي تختاره الوكالة، دون احتساب الضرائب، عن كل وكالة أصبحت زبونة.',
  'La prime est acquise quand l’agence a payé deux mois, ou une année.': 'تُكتسب المكافأة عندما تدفع الوكالة شهرين، أو سنة كاملة.',
  'Elle est versée chaque trimestre par virement, sur votre facture, à partir d’un seuil fixé au contrat.': 'تُصرف كل ثلاثة أشهر بتحويل بنكي، مقابل فاتورتكم، ابتداءً من حد أدنى محدد في العقد.',
  'Un code et un lien à votre nom, et le suivi de vos recommandations par notre équipe.': 'رمز ورابط باسمكم، ومتابعة توصياتكم من طرف فريقنا.',
  'Réservé aux sociétés et aux auto-entrepreneurs, avec un contrat partenaire signé.': 'مخصص للشركات والمقاولين الذاتيين، مع عقد شراكة موقّع.',
  "J'accepte qu'Atlas Immobilier traite ces informations pour étudier ma candidature au programme partenaires et me répondre par e-mail ou par téléphone.": 'أوافق على أن تعالج أطلس العقارية هذه المعلومات لدراسة طلبي للانضمام إلى برنامج الشركاء والرد علي عبر البريد الإلكتروني أو الهاتف.',
  'Notaires, cabinets, consultants : recommandez Atlas Immobilier aux agences et recevez une prime pour chaque agence cliente.': 'موثقون، مكاتب، مستشارون: أوصوا الوكالات بأطلس العقارية واحصلوا على مكافأة عن كل وكالة زبونة.',
};

export const VITRINE_AR: Record<string, string> = { ...VITRINE_PAGES_AR, ...VITRINE_RESSOURCES_AR };

/** Documentation de l'API pour les développeurs (SF-20, EX-API-016) : en français. */
export const API_DOC_SLUG = 'api';

/**
 * Pages de la vitrine qui restent en français : les pages légales, tant que leur texte n'est pas
 * validé (même liste que LEGAL_DOCS, vérifiée par un test), et la documentation de l'API.
 */
export const VITRINE_FRENCH_ONLY_SLUGS: readonly string[] = [...LEGAL_SLUGS, API_DOC_SLUG];

/** Vrai si l'adresse est une page de la vitrine traduite en arabe. */
export function isVitrineArabicPage(url: string): boolean {
  const path = url.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
  if (path === '/biz') return true;
  if (!path.startsWith('/biz/')) return false;
  return !VITRINE_FRENCH_ONLY_SLUGS.includes(path.slice('/biz/'.length).split('/')[0]);
}
