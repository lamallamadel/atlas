/**
 * Traductions arabes des ressources de la vitrine : centre d'aide (/biz/aide), formation à l'outil
 * (/biz/formation) et cours CRM (/biz/cours-crm). Même principe que les pages de la vitrine : la
 * clé est le texte source français exact des fichiers `*.content.ts`, la valeur est en arabe
 * standard moderne. Les libellés de l'espace Pro, qui n'est pas traduit, restent en français entre
 * deux isolants Unicode (U+2068 et U+2069) pour s'afficher dans le bon ordre au milieu de l'arabe.
 * Termes choisis : `docs/atlas-immobilier/01_cadrage/06_glossaire_arabe.md`.
 */
export const VITRINE_RESSOURCES_AR: Record<string, string> = {

  // Centre d’aide
  'Comment pouvons-nous vous aider ?': 'كيف يمكننا مساعدتكم؟',
  'Des réponses courtes aux questions les plus fréquentes, écrites par l’équipe Atlas Immobilier à partir des écrans de l’outil.':
    'أجوبة قصيرة عن الأسئلة الأكثر تداولًا، كتبها فريق Atlas Immobilier انطلاقًا من شاشات المنصة.',
  'Centre d’aide Atlas Immobilier : démarrer l’essai, inviter l’équipe, suivre les dossiers, WhatsApp, diffusion Mubawab et Avito, bourse aux mandats.':
    'مركز المساعدة في Atlas Immobilier: بدء فترة التجربة، دعوة الفريق، متابعة الملفات، WhatsApp، النشر على Mubawab وAvito، سوق التفويضات.',
  'min de lecture': 'د للقراءة',
  'Bien démarrer': 'البداية',
  'Créer le compte de l’agence et démarrer l’essai': 'إنشاء حساب الوكالة وبدء فترة التجربة',
  'L’essai dure 14 jours à partir de la création de l’agence, sans carte bancaire.':
    'تدوم فترة التجربة 14 يومًا ابتداءً من إنشاء الوكالة، دون بطاقة بنكية.',
  'L’ouverture du compte se demande depuis la vitrine, avec le bouton « Demander une démo ». L’équipe Atlas Immobilier vous recontacte, crée l’agence, puis vous envoie un e-mail pour choisir votre mot de passe. Ce premier compte est celui de l’administrateur de l’agence.':
    'يُطلب فتح الحساب من الموقع، بزر «طلب عرض توضيحي». يتواصل معكم فريق Atlas Immobilier، وينشئ الوكالة، ثم يرسل إليكم بريدًا إلكترونيًا لاختيار كلمة المرور. وهذا الحساب الأول هو حساب مسؤول الوكالة.',
  'Ce que comprend l’essai': 'ما تشمله فترة التجربة',
  'Toutes les fonctions de l’outil : il n’y a pas de version réduite pendant l’essai.':
    'جميع ميزات المنصة: لا توجد نسخة مقلَّصة خلال فترة التجربة.',
  'Une durée de 14 jours, comptée à partir de la création de l’agence par l’équipe Atlas Immobilier.':
    'مدة 14 يومًا تُحتسب من تاريخ إنشاء فريق Atlas Immobilier للوكالة.',
  'Aucune carte bancaire demandée pour commencer.': 'لا تُطلب أي بطاقة بنكية للبدء.',
  'Après l’essai': 'بعد فترة التجربة',
  'L’administrateur choisit l’offre et le nombre d’utilisateurs dans Paramètres → Abonnement : Essentiel, Agence, Premium ou Réseau. Le prix est fixé par utilisateur et par mois ; chaque offre ajoute des fonctions et des quotas à la précédente, comme le détaille la page Tarifs.': 
    'يختار المسؤول الباقة وعدد المستخدمين من \u2068Paramètres → Abonnement\u2069: Essentiel أو Agence أو Premium أو Réseau. السعر محدد لكل مستخدم شهريًا، وتضيف كل باقة ميزات وحصصًا إلى التي قبلها، كما تفصّل ذلك صفحة الأسعار.',
  'Commencez par compléter Paramètres → Informations (nom, ville, coordonnées de l’agence) : ces informations servent à votre page publique et à la bourse aux mandats.':
    'ابدؤوا بإكمال \u2068Paramètres → Informations\u2069 (اسم الوكالة ومدينتها ومعلومات الاتصال بها): تُستعمل هذه المعلومات في صفحتكم العمومية وفي سوق التفويضات.',
  'Inviter l’équipe et choisir les rôles': 'دعوة الفريق واختيار الأدوار',
  'Trois rôles : Administrateur, Manager et Agent, avec la possibilité de limiter chaque agent à ses propres dossiers.':
    'ثلاثة أدوار: المسؤول والمدير والوكيل، مع إمكانية حصر وصول كل وكيل في ملفاته.',
  'Les membres de l’agence se gèrent dans Paramètres → Équipe. L’administrateur et les managers y invitent leurs collègues, changent un rôle ou désactivent un compte.':
    'يُدار أعضاء الوكالة من \u2068Paramètres → Équipe\u2069. ومنها يدعو المسؤول والمديرون زملاءهم، ويغيّرون الأدوار أو يعطّلون الحسابات.',
  'Les trois rôles': 'الأدوار الثلاثة',
  'Administrateur : tous les réglages de l’agence, dont l’abonnement, WhatsApp Business et l’export des données.':
    'المسؤول (\u2068Administrateur\u2069): جميع إعدادات الوكالة، ومنها الاشتراك وWhatsApp Business وتصدير البيانات.',
  'Manager : l’équipe, les rapports et la validation des passages de statut demandés par les agents.':
    'المدير (\u2068Manager\u2069): الفريق والتقارير والمصادقة على تغييرات الحالة التي يطلبها الوكلاء.',
  'Agent : ses dossiers, ses annonces, ses relances et son agenda.':
    'الوكيل (\u2068Agent\u2069): ملفاته وإعلاناته ومتابعاته ومواعيده.',
  'Limiter l’accès aux dossiers': 'حصر الوصول إلى الملفات',
  'Le réglage « Chaque agent ne voit que ses dossiers » réserve à chaque agent les dossiers qui lui sont attribués. Les managers et l’administrateur gardent la vue sur toute l’agence.':
    'يحصر الإعداد «\u2068Chaque agent ne voit que ses dossiers\u2069» وصول كل وكيل في الملفات المسندة إليه. ويحتفظ المديرون والمسؤول برؤية ملفات الوكالة كلها.',
  'Un compte désactivé ne se connecte plus, mais ses dossiers restent dans l’agence : vous pouvez les réattribuer.':
    'الحساب المعطَّل لا يمكنه تسجيل الدخول، لكن ملفاته تبقى في الوكالة ويمكنكم إسنادها إلى غيره.',
  'Choisir comment les leads sont distribués': 'اختيار طريقة توزيع العملاء المحتملين',
  'File partagée, agent de l’annonce ou tour de rôle : un réglage décide qui reçoit chaque nouveau contact.':
    'قائمة مشتركة، أو وكيل الإعلان، أو التناوب: إعداد واحد يحدد من يتلقى كل طلب جديد.',
  'Quand un client écrit depuis le portail ou une annonce, Atlas crée un dossier. Le réglage de distribution, dans Paramètres → Équipe, décide à quel agent il revient.':
    'حين يراسلكم عميل من البوابة أو من إعلان، ينشئ Atlas ملفًا. ويحدد إعداد التوزيع في \u2068Paramètres → Équipe\u2069 الوكيل الذي يُسند إليه.',
  'File partagée : le dossier reste « à attribuer » et le premier agent disponible le prend.':
    'القائمة المشتركة: يبقى الملف «في انتظار الإسناد» ويأخذه أول وكيل متاح.',
  'Agent de l’annonce : le dossier va à l’agent qui a publié l’annonce ; à défaut, au tour de rôle.':
    'وكيل الإعلان: يُسند الملف إلى الوكيل الذي نشر الإعلان، وإلا فبالتناوب.',
  'Tour de rôle : chaque dossier va à l’agent qui attend un nouveau dossier depuis le plus longtemps.':
    'التناوب: يُسند كل ملف إلى الوكيل الذي ينتظر ملفًا جديدًا منذ أطول مدة.',
  'Dans une petite équipe où chacun suit ses biens, « Agent de l’annonce » évite les doublons. Dans une équipe d’accueil, le tour de rôle répartit la charge.':
    'في فريق صغير يتابع فيه كل وكيل عقاراته، يجنّبكم خيار «وكيل الإعلان» الازدواجية. وفي فريق استقبال، يوزّع التناوب العمل بالتساوي.',
  'Au quotidien': 'في العمل اليومي',
  'Suivre un dossier, du premier contact à la signature': 'متابعة الملف من أول اتصال إلى التوقيع',
  'Chaque client a un dossier qui avance par étapes : Nouveau, En qualification, Qualifié, Visite planifiée, puis Gagné ou Perdu.':
    'لكل عميل ملف يتقدم عبر مراحل: جديد، قيد التأهيل، مؤهَّل، زيارة مبرمجة، ثم ناجح أو خاسر.',
  'Le menu Dossiers regroupe vos clients en cours, gagnés et perdus, en liste ou en colonnes par étape. Un dossier réunit les coordonnées du client, ses échanges, ses rendez-vous et les biens qui lui ont été proposés.':
    'تجمع قائمة \u2068Dossiers\u2069 عملاءكم الجارية ملفاتهم والناجحة والخاسرة، في قائمة أو في أعمدة حسب المرحلة. ويضم الملف معلومات الاتصال بالعميل ومراسلاته ومواعيده والعقارات المقترحة عليه.',
  'La fiche d’un dossier': 'بطاقة الملف',
  'En haut, le nom du client, les boutons d’appel et la ligne des étapes : l’étape en cours est marquée, et les étapes permises se choisissent d’un clic. La fiche a six onglets : Suivi, Rendez-vous, Compromis et documents, Personnes et accords, Espace client, Activité. Le troisième prend le nom du type de dossier : « Bail et documents » pour une location, « Mandat et documents » pour un mandat.':
    'في الأعلى: اسم العميل، وأزرار الاتصال، وسطر المراحل: المرحلة الحالية مميَّزة، والمراحل المسموح بها تُختار بنقرة واحدة. وللبطاقة ستة تبويبات: \u2068Suivi\u2069، \u2068Rendez-vous\u2069، \u2068Compromis et documents\u2069، \u2068Personnes et accords\u2069، \u2068Espace client\u2069، \u2068Activité\u2069. ويحمل التبويب الثالث اسم نوع الملف: «\u2068Bail et documents\u2069» للإيجار، و«\u2068Mandat et documents\u2069» للتفويض.',
  'L’onglet Suivi montre à gauche le projet du client, son prochain rendez-vous et vos notes, au centre les échanges, et à droite les biens qui lui correspondent. « Envoyer » propose un bien au client et « Visite » planifie la visite, sans quitter le dossier.':
    'يعرض تبويب \u2068Suivi\u2069 على اليسار مشروع العميل وموعده القادم وملاحظاتكم، وفي الوسط المراسلات، وعلى اليمين العقارات التي تناسبه. يقترح زر «\u2068Envoyer\u2069» عقارًا على العميل، ويبرمج زر «\u2068Visite\u2069» الزيارة، دون مغادرة الملف.',
  'Selon le type du dossier, la fiche liste les pièces attendues : « Pièces de l’acquéreur », « Pièces du locataire » ou « Pièces du bien ». Une pièce passe à « Reçue » quand vous déposez son fichier dans le troisième onglet en la choisissant, ou quand vous la déclarez « Vue sur place » après avoir vu l’original. Une pièce manquante ne bloque aucune étape. L’administrateur de l’agence règle la liste dans « Règles des dossiers ».':
    'بحسب نوع الملف، تعرض البطاقة الوثائق المنتظرة: «\u2068Pièces de l’acquéreur\u2069» أو «\u2068Pièces du locataire\u2069» أو «\u2068Pièces du bien\u2069». تصير الوثيقة «\u2068Reçue\u2069» حين تودعون ملفها في التبويب الثالث مع اختيارها، أو حين تصرّحون بأنها «\u2068Vue sur place\u2069» بعد الاطلاع على الأصل. ولا تمنع وثيقة ناقصة أي مرحلة. ويضبط مدير الوكالة القائمة في «\u2068Règles des dossiers\u2069».',
  'Sur un mandat de vente, la carte « Prix et positionnement » situe le prix dans l’estimation de l’agence, donne le net vendeur et l’écart au prix au m² des annonces comparables. « Renseigner l’estimation » enregistre votre fourchette : elle reste à l’agence, le propriétaire ne la voit pas. Sur un mandat de location, la carte « Conditions de location » montre les charges, le dépôt demandé au locataire, la durée minimale du bail et la date de disponibilité : ce sont celles de l’annonce du bien, et les modifier ici les modifie sur l’annonce.':
    'في تفويض البيع، تحدّد بطاقة «\u2068Prix et positionnement\u2069» موقع السعر من تقدير الوكالة، وتعرض الصافي للبائع والفارق عن سعر المتر المربع في الإعلانات المماثلة. ويسجّل «\u2068Renseigner l’estimation\u2069» نطاق تقديركم: يبقى لدى الوكالة ولا يراه المالك. وفي تفويض الكراء، تعرض بطاقة «\u2068Conditions de location\u2069» التكاليف والوديعة المطلوبة من المكتري والمدة الدنيا للعقد وتاريخ التوفر: وهي شروط إعلان العقار نفسها، وتعديلها هنا يعدّلها في الإعلان.',
  'Les étapes d’un dossier': 'مراحل الملف',
  'Nouveau : le contact vient d’arriver.': 'جديد (\u2068Nouveau\u2069): وصل الطلب للتو.',
  'En qualification : vous échangez pour comprendre le projet.':
    'قيد التأهيل (\u2068En qualification\u2069): تتواصلون معه لفهم مشروعه.',
  'Qualifié : le besoin, le budget et le délai sont connus.':
    'مؤهَّل (\u2068Qualifié\u2069): الحاجة والميزانية والأجل معروفة.',
  'Visite planifiée : une visite est prévue.': 'زيارة مبرمجة (\u2068Visite planifiée\u2069): زيارة مقرَّرة.',
  'Gagné ou Perdu : le dossier est clos, avec son issue.':
    'ناجح أو خاسر (\u2068Gagné\u2069 أو \u2068Perdu\u2069): أُغلق الملف بنتيجته.',
  'Un mandat de vente a ses propres étapes : Mandat à signer, Mandat signé, En commercialisation, Visite planifiée, Visite effectuée, Offre reçue, Négociation, Compromis signé, puis Gagné ou Perdu.':
    'ولتفويض البيع مراحله الخاصة: \u2068Mandat à signer\u2069، \u2068Mandat signé\u2069، \u2068En commercialisation\u2069، \u2068Visite planifiée\u2069، \u2068Visite effectuée\u2069، \u2068Offre reçue\u2069، \u2068Négociation\u2069، \u2068Compromis signé\u2069، ثم \u2068Gagné\u2069 أو \u2068Perdu\u2069.',
  'Un mandat de location suit les mêmes étapes jusqu’aux visites, puis : Candidature reçue, Dossier complet, Accord du bailleur, Bail signé, puis Gagné ou Perdu.':
    'ويتبع تفويض الكراء المراحل نفسها إلى غاية الزيارات، ثم: \u2068Candidature reçue\u2069، \u2068Dossier complet\u2069، \u2068Accord du bailleur\u2069، \u2068Bail signé\u2069، ثم \u2068Gagné\u2069 أو \u2068Perdu\u2069.',
  'Les passages à valider': 'التغييرات التي تنتظر المصادقة',
  'Selon les règles de l’agence, certains changements de statut demandés par un agent attendent l’accord d’un manager. Ils apparaissent dans Activité → Passages à valider.':
    'حسب قواعد الوكالة، تنتظر بعض تغييرات الحالة التي يطلبها الوكيل موافقة المدير. وتظهر في \u2068Activité → Passages à valider\u2069.',
  'Quand vous classez un dossier en Perdu, indiquez la raison : c’est elle qui rend utiles les rapports « Dossiers gagnés et perdus ».':
    'حين تصنّفون ملفًا خاسرًا، اذكروا السبب: فهو ما يجعل تقارير الملفات الناجحة والخاسرة مفيدة.',
  'Écrire au client sur WhatsApp depuis son dossier': 'مراسلة العميل عبر WhatsApp من ملفه',
  'Les messages partent réellement sur WhatsApp, par l’API officielle de Meta, et restent dans le dossier.':
    'تُرسَل الرسائل فعلًا عبر WhatsApp، بواسطة الواجهة البرمجية الرسمية لشركة Meta، وتبقى في الملف.',
  'Une fois le compte WhatsApp Business de l’agence relié, chaque agent écrit au client depuis l’onglet Suivi de son dossier, où les échanges occupent la colonne du centre. Toute l’équipe voit ainsi l’historique, même si l’agent change.':
    'بعد ربط حساب WhatsApp Business الخاص بالوكالة، يراسل كل وكيل العميل من تبويب \u2068Suivi\u2069 في ملفه، حيث تشغل المراسلات العمود الأوسط. وهكذا يرى الفريق كله سجل المراسلات، حتى إذا تغيّر الوكيل.',
  'Relier le compte de l’agence': 'ربط حساب الوكالة',
  'L’administrateur relie le compte WhatsApp Business de l’agence (Meta) dans Paramètres → Intégrations, carte WhatsApp Business. Ce réglage lui est réservé : les clés donnent le droit d’écrire aux clients au nom de l’agence.':
    'يربط المسؤول حساب WhatsApp Business الخاص بالوكالة (Meta) من \u2068Paramètres → Intégrations\u2069، بطاقة WhatsApp Business. وهذا الإعداد مقصور عليه، لأن المفاتيح تخوّل مراسلة العملاء باسم الوكالة.',
  'La règle des 24 heures': 'قاعدة الـ24 ساعة',
  'WhatsApp autorise les messages libres pendant 24 heures après le dernier message du client. Au-delà, WhatsApp refuse les messages libres : il faut attendre que le client réécrive ou utiliser un modèle de message approuvé.':
    'يسمح WhatsApp بالرسائل الحرة خلال 24 ساعة من آخر رسالة للعميل. وبعدها يرفض WhatsApp الرسائل الحرة: يجب انتظار أن يراسلكم العميل من جديد أو استعمال نموذج رسالة معتمد.',
  'Le consentement du client': 'موافقة العميل',
  'Depuis le dossier, vous pouvez envoyer au client un lien de consentement. Si le client vous a écrit dans les dernières 24 heures, le lien part par WhatsApp ; sinon, copiez-le et transmettez-le autrement.':
    'يمكنكم من الملف أن ترسلوا إلى العميل رابط الموافقة. إذا راسلكم العميل خلال الـ24 ساعة الأخيرة، يُرسَل الرابط عبر WhatsApp؛ وإلا فانسخوه وأرسلوه بطريقة أخرى.',
  'Le suivi des messages en attente, des échecs et des quotas se trouve dans Administration → Suivi des envois.':
    'تجدون متابعة الرسائل المعلّقة والفاشلة والحصص في \u2068Administration → Suivi des envois\u2069.',
  'Ne laisser aucun client sans réponse': 'لا تتركوا أي عميل دون رد',
  'La page Relances et visites liste les clients qui attendent une réponse et les visites à planifier.':
    'تعرض صفحة المتابعات والزيارات العملاء الذين ينتظرون ردًا والزيارات التي يجب برمجتها.',
  'Activité → Relances et visites rassemble, toutes annonces confondues, les clients qui ont répondu à une proposition de bien, les visites demandées et les visites prévues.':
    'تجمع \u2068Activité → Relances et visites\u2069، في جميع الإعلانات، العملاء الذين ردّوا على اقتراح عقار، والزيارات المطلوبة، والزيارات المبرمجة.',
  'Le filtre « Mes clients » montre vos dossiers ; « Toute l’agence » montre ceux de l’équipe.':
    'يعرض فلتر «\u2068Mes clients\u2069» ملفاتكم، ويعرض «\u2068Toute l’agence\u2069» ملفات الفريق.',
  'Une proposition restée sans réponse affiche sa date d’envoi.':
    'الاقتراح الذي لم يُرَدّ عليه يُظهر تاريخ إرساله.',
  'Quand un créneau libre a été proposé, il apparaît sur la ligne du client.':
    'حين يُقترح موعد متاح، يظهر في سطر العميل.',
  'Quand la page affiche « Rien ne vous attend », tous les clients ont eu une réponse.':
    'حين تعرض الصفحة «\u2068Rien ne vous attend\u2069»، فقد تلقى جميع العملاء ردًا.',
  'Ouvrez cette page en début et en fin de journée : c’est la liste la plus courte entre un contact et un rendez-vous.':
    'افتحوا هذه الصفحة في بداية اليوم ونهايته: إنها أقصر طريق بين أول اتصال والموعد.',
  'Noter et passer les appels': 'تسجيل المكالمات وإجراؤها',
  'Chaque appel se note dans le dossier ; avec le compte Twilio de l’agence, l’agent appelle le client avec le numéro de l’agence.':
    'تُسجَّل كل مكالمة في الملف؛ ومع حساب Twilio الخاص بالوكالة، يتصل الوكيل بالعميل برقم الوكالة.',
  'Les boutons d’appel sont en haut de chaque dossier. L’agent appelle depuis son téléphone, puis note l’appel : sens, issue, durée et ce qui s’est dit.':
    'توجد أزرار الاتصال أعلى كل ملف. يتصل الوكيل من هاتفه، ثم يسجّل المكالمة: اتجاهها، ونتيجتها، ومدتها، وما قيل فيها.',
  'Cochez « À rappeler » pour créer une tâche de rappel à votre nom, à la date choisie.':
    'اختاروا «\u2068À rappeler\u2069» لإنشاء مهمة معاودة الاتصال باسمكم، في التاريخ الذي تحددونه.',
  'Un appel noté compte comme premier contact avec le client, dans les rapports aussi.':
    'تُحتسب المكالمة المسجَّلة أول اتصال بالعميل، في التقارير أيضًا.',
  'Appeler avec le numéro de l’agence': 'الاتصال برقم الوكالة',
  'Quand l’administrateur a relié le compte Twilio de l’agence dans Paramètres → Intégrations, carte Téléphonie, le bouton « Appeler avec le numéro de l’agence » apparaît. Atlas fait d’abord sonner votre téléphone, puis appelle le client : il voit le numéro de l’agence, pas le vôtre. L’appel est noté seul dans le dossier.':
    'حين يربط المسؤول حساب Twilio الخاص بالوكالة من \u2068Paramètres → Intégrations\u2069، بطاقة \u2068Téléphonie\u2069، يظهر زر «\u2068Appeler avec le numéro de l’agence\u2069». يرنّ Atlas هاتفكم أولًا، ثم يتصل بالعميل: فيرى رقم الوكالة لا رقمكم. وتُسجَّل المكالمة تلقائيًا في الملف.',
  'Renseignez votre numéro de téléphone dans Paramètres → Profil : c’est lui qu’Atlas fait sonner.':
    'أدخلوا رقم هاتفكم في \u2068Paramètres → Profil\u2069: فهو الرقم الذي يرنّه Atlas.',
  'Annonces et mandats': 'الإعلانات والتفويضات',
  'Diffuser vos annonces sur Mubawab et Avito': 'نشر إعلاناتكم على Mubawab وAvito',
  'Atlas produit un flux XML de vos annonces publiées, que le portail lit régulièrement.':
    'يُنشئ Atlas تدفقًا بصيغة XML لإعلاناتكم المنشورة، تقرؤه البوابة بانتظام.',
  'La diffusion se fait par flux : Atlas tient à jour une adresse privée qui contient vos annonces publiées, photos comprises. Le portail lit cette adresse régulièrement et reprend vos annonces.':
    'يتم النشر عبر تدفق: يُحدِّث Atlas باستمرار عنوانًا خاصًا يضم إعلاناتكم المنشورة مع صورها. وتقرأ البوابة هذا العنوان بانتظام وتأخذ منه إعلاناتكم.',
  'Mettre en place la diffusion': 'إعداد النشر',
  'Ouvrez Paramètres → Intégrations.': 'افتحوا \u2068Paramètres → Intégrations\u2069.',
  'Sur la carte Mubawab ou Avito Immobilier, cliquez sur « Créer l’adresse du flux ».':
    'في بطاقة Mubawab أو Avito Immobilier، انقروا على «\u2068Créer l’adresse du flux\u2069».',
  'Transmettez cette adresse à votre interlocuteur chez le portail, selon les conditions de votre contrat avec lui.':
    'أرسلوا هذا العنوان إلى محاوركم لدى البوابة، وفق شروط عقدكم معها.',
  'Revenez sur la carte : elle affiche le nombre d’annonces du flux et la date de la dernière lecture par le portail.':
    'عودوا إلى البطاقة: تعرض عدد الإعلانات في التدفق وتاريخ آخر قراءة من طرف البوابة.',
  'La diffusion dépend de votre accord avec chaque portail : Atlas fournit le flux, le portail décide de ses propres règles de publication.':
    'يتوقف النشر على اتفاقكم مع كل بوابة: يوفّر Atlas التدفق، وتقرر البوابة قواعد النشر الخاصة بها.',
  'Gardez l’adresse du flux pour l’agence : elle suffit à lire vos annonces. Si elle a circulé, créez-en une nouvelle.':
    'احتفظوا بعنوان التدفق داخل الوكالة: فهو يكفي لقراءة إعلاناتكم. وإذا تداوله غيركم، فأنشئوا عنوانًا جديدًا.',
  'Recevoir des mandats par la bourse aux mandats': 'تلقّي تفويضات عبر سوق التفويضات',
  'Des propriétaires décrivent leur bien et choisissent une agence parmi les propositions reçues.':
    'يصف الملاك عقاراتهم ويختارون وكالة من بين العروض التي يتلقونها.',
  'La bourse aux mandats met en relation des propriétaires qui cherchent une agence et les agences vérifiées de leur ville. Elle se trouve dans Immobilier → Bourse aux mandats, sur une seule page en quatre onglets : Bourse, Demandes directes, Mes propositions et Mandats. Le nombre affiché sur un onglet compte ce qui attend une réponse de l’agence.':
    'يربط سوق التفويضات بين ملاك يبحثون عن وكالة والوكالات الموثَّقة في مدينتهم. وتجدونه في \u2068Immobilier → Bourse aux mandats\u2069، في صفحة واحدة بأربعة تبويبات: \u2068Bourse\u2069، \u2068Demandes directes\u2069، \u2068Mes propositions\u2069، \u2068Mandats\u2069. ويعدّ الرقم الظاهر على كل تبويب ما ينتظر ردّ الوكالة.',
  'Faire vérifier l’agence': 'توثيق الوكالة',
  'La bourse est réservée aux agences contrôlées par l’équipe Atlas Immobilier : c’est la promesse faite aux propriétaires. Pour demander la vérification, l’administrateur ou un manager complète le profil et les zones de l’agence, puis indique son registre de commerce et son ICE.':
    'سوق التفويضات مقصور على الوكالات التي تحقّق منها فريق Atlas Immobilier: هذا هو الالتزام تجاه الملاك. ولطلب التوثيق، يُكمل المسؤول أو المدير الملف التعريفي للوكالة ومناطق عملها، ثم يُدخل رقم السجل التجاري والمعرّف الموحد للمقاولة (ICE).',
  'Répondre à une demande': 'الرد على طلب',
  'Ouvrez une demande : la fiche du propriétaire et du bien y est anonymisée.':
    'افتحوا الطلب: تكون فيه بيانات المالك والعقار مجهولة الهوية.',
  'Dans le formulaire à côté de la demande, choisissez le type de mandat et la commission (pourcentage du prix ou forfait), et qui la paie. Un texte commencé est gardé si vous regardez une autre demande.':
    'في الاستمارة بجانب الطلب، اختاروا نوع التفويض والعمولة (نسبة من الثمن أو مبلغ جزافي) ومن يؤديها. ويُحفظ النص الذي بدأتم كتابته إذا اطلعتم على طلب آخر.',
  'Envoyez la proposition : le propriétaire est prévenu. Une demande directe, adressée à votre seule agence, affiche sa date limite de réponse.':
    'أرسلوا عرضكم: يتوصل المالك بإشعار. ويُظهر الطلب المباشر، الموجَّه إلى وكالتكم وحدها، آخر أجل للرد.',
  'Quand le propriétaire retient votre agence, le mandat passe dans l’onglet Mandats : coordonnées, avancement de la signature et de l’annonce, puis offres d’achat à transmettre au propriétaire.':
    'حين يختار المالك وكالتكم، ينتقل التفويض إلى تبويب \u2068Mandats\u2069: معلومات الاتصال، وتقدّم التوقيع والإعلان، ثم عروض الشراء التي تُحال إلى المالك.',
  'Votre indice de performance (délai de proposition, mandats menés à terme…) se compare à la médiane des agences de vos villes, et vous choisissez de le montrer ou non aux propriétaires.':
    'يُقارَن مؤشر أدائكم (مدة تقديم العرض، والتفويضات المنجزة…) بالقيمة الوسيطة لوكالات مدنكم، وتختارون إظهاره للملاك أو إخفاءه.',
  'Compte, agenda et abonnement': 'الحساب والمواعيد والاشتراك',
  'Voir vos rendez-vous Atlas dans votre agenda': 'عرض مواعيدكم في Atlas داخل تقويمكم',
  'Abonnez votre Google Agenda, Outlook ou Apple Calendrier à l’adresse iCal de votre agenda Atlas.':
    'اشتركوا من Google Agenda أو Outlook أو Apple Calendrier في عنوان iCal الخاص بمواعيدكم في Atlas.',
  'Dans Paramètres → Intégrations, la carte « Mon agenda » crée une adresse personnelle qui contient vos rendez-vous Atlas à venir.':
    'في \u2068Paramètres → Intégrations\u2069، تُنشئ بطاقة «\u2068Mon agenda\u2069» عنوانًا شخصيًا يضم مواعيدكم القادمة في Atlas.',
  'Google Agenda : « Autres agendas », « + », « À partir de l’URL ».':
    'Google Agenda: «\u2068Autres agendas\u2069»، ثم «+»، ثم «\u2068À partir de l’URL\u2069».',
  'Outlook : « Ajouter un calendrier », « S’abonner à partir du web ».':
    'Outlook: «\u2068Ajouter un calendrier\u2069»، ثم «\u2068S’abonner à partir du web\u2069».',
  'Apple Calendrier : « Fichier », « Nouvel abonnement ».':
    'Apple Calendrier: «\u2068Fichier\u2069»، ثم «\u2068Nouvel abonnement\u2069».',
  'L’agenda se met à jour seul, parfois avec quelques heures de décalage selon l’application. L’abonnement est en lecture : les rendez-vous se créent et se modifient dans Atlas.':
    'يتحدّث التقويم تلقائيًا، أحيانًا بتأخر بضع ساعات حسب التطبيق. والاشتراك للقراءة فقط: تُنشأ المواعيد وتُعدَّل في Atlas.',
  'Quand la connexion directe à Google Agenda ou Outlook est proposée pour votre agence, elle se règle dans Paramètres → Agenda.':
    'حين يُتاح الربط المباشر مع Google Agenda أو Outlook لوكالتكم، يُضبط من \u2068Paramètres → Agenda\u2069.',
  'Sécuriser votre compte': 'تأمين حسابكم',
  'Mot de passe, double authentification et appareils connectés se gèrent dans Paramètres → Sécurité.':
    'تُدار كلمة المرور والمصادقة الثنائية والأجهزة المتصلة من \u2068Paramètres → Sécurité\u2069.',
  'Paramètres → Sécurité permet de changer votre mot de passe, d’activer la double authentification et de voir les appareils connectés à votre compte.':
    'تتيح لكم \u2068Paramètres → Sécurité\u2069 تغيير كلمة المرور، وتفعيل المصادقة الثنائية، والاطلاع على الأجهزة المتصلة بحسابكم.',
  'Activez la double authentification, surtout pour les comptes administrateur.':
    'فعّلوا المصادقة الثنائية، ولا سيما في حسابات المسؤولين.',
  'Déconnectez un appareil que vous ne reconnaissez pas.': 'افصلوا كل جهاز لا تعرفونه.',
  'Ne partagez pas un compte entre plusieurs agents : chaque membre a le sien, et l’historique des dossiers reste juste.':
    'لا تتقاسموا حسابًا واحدًا بين عدة وكلاء: لكل عضو حسابه، ويبقى سجل الملفات دقيقًا.',
  'L’administrateur choisit l’offre, paie par carte ou par virement et peut exporter toutes les données de l’agence.':
    'يختار المسؤول الباقة، ويؤدي بالبطاقة أو بالتحويل البنكي، ويمكنه تصدير جميع بيانات الوكالة.',
  'Paramètres → Abonnement montre votre offre, son paiement par carte ou par virement, et vos factures. Le choix de l’offre revient à l’administrateur.':
    'تعرض \u2068Paramètres → Abonnement\u2069 باقتكم وطريقة أدائها بالبطاقة أو بالتحويل البنكي، وفواتيركم. واختيار الباقة من صلاحيات المسؤول.',
  'Exporter les données de l’agence': 'تصدير بيانات الوكالة',
  'Paramètres → Export des données produit un fichier avec toutes les données de l’agence, pour les garder ou les reprendre ailleurs. Cette fonction est réservée à l’administrateur.':
    'تُنتج \u2068Paramètres → Export des données\u2069 ملفًا يضم جميع بيانات الوكالة، للاحتفاظ بها أو لنقلها إلى أداة أخرى. وهذه الميزة مقصورة على المسؤول.',
  'Les prix et le détail des offres sont sur la page Tarifs.': 'الأسعار وتفاصيل الباقات في صفحة الأسعار.',

  // Formation à l’outil
  'Prendre en main Atlas en cinq modules': 'التحكم في Atlas عبر خمس وحدات',
  'Un parcours court pour l’administrateur, les managers et les agents. Chaque module se termine par un exercice à faire dans votre espace Pro, pendant l’essai.':
    'مسار قصير للمسؤول والمديرين والوكلاء. تنتهي كل وحدة بتمرين تُنجزونه في فضائكم المهني خلال فترة التجربة.',
  'Formation Atlas Immobilier : installer l’agence, traiter un lead, publier et diffuser une annonce, organiser sa journée, piloter l’équipe.':
    'التكوين على Atlas Immobilier: إعداد الوكالة، معالجة عميل محتمل، نشر الإعلان وتوزيعه، تنظيم اليوم، قيادة الفريق.',
  'min': 'د',
  'Pour l’administrateur': 'للمسؤول',
  'Module 1 · Installer l’agence': 'الوحدة 1 · إعداد الوكالة',
  'Informations, équipe, distribution des leads, WhatsApp et diffusion : les réglages à faire une fois.':
    'المعلومات والفريق وتوزيع العملاء المحتملين وWhatsApp والنشر: الإعدادات التي تُضبط مرة واحدة.',
  'Ce module s’adresse à l’administrateur. À la fin, l’agence est prête à recevoir ses premiers clients.':
    'هذه الوحدة موجّهة إلى المسؤول. وفي نهايتها تكون الوكالة جاهزة لاستقبال أول عملائها.',
  'Étapes': 'الخطوات',
  'Paramètres → Informations : identité de l’agence et profil public.':
    '\u2068Paramètres → Informations\u2069: هوية الوكالة وملفها العمومي.',
  'Paramètres → Équipe : invitez les membres, choisissez leur rôle et le mode de distribution des leads.':
    '\u2068Paramètres → Équipe\u2069: ادعوا الأعضاء، واختاروا أدوارهم وطريقة توزيع العملاء المحتملين.',
  'Paramètres → Intégrations, carte WhatsApp Business : reliez le compte de l’agence.':
    '\u2068Paramètres → Intégrations\u2069، بطاقة WhatsApp Business: اربطوا حساب الوكالة.',
  'Paramètres → Intégrations : créez les adresses de flux Mubawab et Avito si vous diffusez sur ces portails.':
    '\u2068Paramètres → Intégrations\u2069: أنشئوا عناوين تدفق Mubawab وAvito إذا كنتم تنشرون على هاتين البوابتين.',
  'Paramètres → Sécurité : activez la double authentification sur votre compte.':
    '\u2068Paramètres → Sécurité\u2069: فعّلوا المصادقة الثنائية في حسابكم.',
  'Exercice': 'تمرين',
  'Invitez un collègue comme Agent, choisissez « Agent de l’annonce » comme distribution, puis vérifiez dans Paramètres → Équipe que son compte apparaît avec le bon rôle.':
    'ادعوا زميلًا بدور الوكيل (\u2068Agent\u2069)، واختاروا «\u2068Agent de l’annonce\u2069» طريقةً للتوزيع، ثم تحققوا في \u2068Paramètres → Équipe\u2069 من ظهور حسابه بالدور الصحيح.',
  'Si vous n’avez pas encore de compte WhatsApp Business, faites le reste : l’agence peut travailler, et WhatsApp se branche ensuite.':
    'إذا لم يكن لديكم بعدُ حساب WhatsApp Business، فأنجزوا بقية الخطوات: يمكن للوكالة أن تعمل، ويُربط WhatsApp لاحقًا.',
  'Pour toute l’équipe': 'للفريق كله',
  'Module 2 · Traiter un lead de bout en bout': 'الوحدة 2 · معالجة عميل محتمل من البداية إلى النهاية',
  'Du contact entrant au rendez-vous : qualifier, répondre sur WhatsApp, faire avancer le dossier.':
    'من الطلب الوارد إلى الموعد: التأهيل، والرد عبر WhatsApp، وتقدّم الملف.',
  'Un lead est un contact qui ne connaît pas encore votre agence. Ce module suit un dossier de son arrivée jusqu’à la visite.':
    'العميل المحتمل شخص لا يعرف وكالتكم بعد. تتابع هذه الوحدة ملفًا منذ وصوله حتى الزيارة.',
  'Ouvrez le dossier depuis Dossiers ou depuis l’alerte reçue.':
    'افتحوا الملف من \u2068Dossiers\u2069 أو من التنبيه الذي توصلتم به.',
  'Passez-le en « En qualification » et notez ce que vous apprenez du projet.':
    'انقلوه إلى «\u2068En qualification\u2069» (قيد التأهيل) ودوّنوا ما تعرفونه عن مشروعه.',
  'Répondez au client sur WhatsApp depuis le dossier, dans les 24 heures qui suivent son message.':
    'ردّوا على العميل عبر WhatsApp من الملف، خلال الـ24 ساعة التي تلي رسالته.',
  'Quand le besoin, le budget et le délai sont connus, passez-le en « Qualifié ».':
    'حين تُعرف الحاجة والميزانية والأجل، انقلوه إلى «\u2068Qualifié\u2069» (مؤهَّل).',
  'Dans l’onglet Suivi, proposez un bien avec « Envoyer », planifiez la visite avec « Visite », puis passez le dossier en « Visite planifiée ».':
    'في تبويب \u2068Suivi\u2069، اقترحوا عقارًا بزر «\u2068Envoyer\u2069»، وبرمجوا الزيارة بزر «\u2068Visite\u2069»، ثم انقلوا الملف إلى «\u2068Visite planifiée\u2069».',
  'Créez un dossier de test à votre nom, faites-le avancer jusqu’à « Visite planifiée », puis retrouvez la visite dans votre Agenda.':
    'أنشئوا ملفًا تجريبيًا باسمكم، وتقدّموا به حتى «\u2068Visite planifiée\u2069»، ثم جدوا الزيارة في \u2068Agenda\u2069.',
  'Le premier message compte : un client qui reçoit une réponse rapide et personnelle compare moins les agences.':
    'الرسالة الأولى مهمة: العميل الذي يتلقى ردًا سريعًا وشخصيًا يقارن بين الوكالات أقل.',
  'Module 3 · Publier et diffuser une annonce': 'الوحدة 3 · نشر الإعلان وتوزيعه',
  'Créer l’annonce, la mettre en ligne sur le portail Atlas Immobilier et dans vos flux.':
    'إنشاء الإعلان، ونشره على بوابة Atlas Immobilier وفي تدفقاتكم.',
  'Une annonce part en brouillon, puis passe en ligne quand elle est prête. Une annonce en ligne apparaît sur le portail Atlas Immobilier et dans les flux de diffusion de l’agence.':
    'يبدأ الإعلان مسودةً، ثم يُنشر حين يكون جاهزًا. ويظهر الإعلان المنشور على بوابة Atlas Immobilier وفي تدفقات النشر الخاصة بالوكالة.',
  'Immobilier → Annonces, « Nouvelle annonce » : remplissez les cinq étapes, Infos de base, Localisation, Caractéristiques, Photos, puis Description et publication. Un clic sur le nom d’une étape faite y ramène, sans perdre la saisie.':
    '\u2068Immobilier → Annonces\u2069، «\u2068Nouvelle annonce\u2069»: املؤوا المراحل الخمس، \u2068Infos de base\u2069، \u2068Localisation\u2069، \u2068Caractéristiques\u2069، \u2068Photos\u2069، ثم \u2068Description et publication\u2069. والنقر على اسم مرحلة منجزة يعيدكم إليها دون فقدان المدخلات.',
  'Relisez la description à la dernière étape, puis publiez l’annonce.':
    'راجعوا الوصف في المرحلة الأخيرة، ثم انشروا الإعلان.',
  'Dans Paramètres → Intégrations, vérifiez que le nombre d’annonces du flux a augmenté.':
    'في \u2068Paramètres → Intégrations\u2069، تحققوا من ارتفاع عدد الإعلانات في التدفق.',
  'Revenez sur l’annonce : elle montre les acheteurs compatibles parmi vos dossiers.':
    'عودوا إلى الإعلان: يعرض المشترين المناسبين من بين ملفاتكم.',
  'Publiez une annonce de test, retrouvez-la sur le portail, puis remettez-la en brouillon ou archivez-la.':
    'انشروا إعلانًا تجريبيًا، وابحثوا عنه في البوابة، ثم أعيدوه مسودةً أو أرشفوه.',
  'De bonnes photos et un prix au m² cohérent avec le quartier font plus pour une annonce que la longueur du texte.':
    'الصور الجيدة وثمن المتر المربع المنسجم مع الحي تفيد الإعلان أكثر من طول النص.',
  'Module 4 · La journée type d’un agent': 'الوحدة 4 · يوم نموذجي للوكيل',
  'Accueil, Relances et visites, Agenda, Tâches : l’ordre qui évite d’oublier un client.':
    '\u2068Accueil\u2069، \u2068Relances et visites\u2069، \u2068Agenda\u2069، \u2068Tâches\u2069: الترتيب الذي يجنّبكم نسيان أي عميل.',
  'Atlas est pensé pour qu’un agent sache en quelques secondes ce qui l’attend. Voici une routine simple.':
    'صُمّم Atlas ليعرف الوكيل في ثوانٍ ما ينتظره. وهذا روتين بسيط.',
  'Le matin': 'في الصباح',
  'Accueil : indicateurs, derniers dossiers et actions rapides.':
    '\u2068Accueil\u2069: المؤشرات وآخر الملفات والإجراءات السريعة.',
  'Activité → Relances et visites : traitez d’abord les clients qui attendent une réponse.':
    '\u2068Activité → Relances et visites\u2069: عالجوا أولًا العملاء الذين ينتظرون ردًا.',
  'Agenda : vérifiez les visites du jour.': '\u2068Agenda\u2069: تحققوا من زيارات اليوم.',
  'Le soir': 'في المساء',
  'Repassez sur Relances et visites jusqu’à « Rien ne vous attend ».':
    'عودوا إلى \u2068Relances et visites\u2069 حتى تظهر عبارة «\u2068Rien ne vous attend\u2069».',
  'Notez dans chaque dossier ce qui s’est dit aujourd’hui.': 'دوّنوا في كل ملف ما قيل اليوم.',
  'Créez une tâche pour ce qui n’a pas de date dans l’agenda.':
    'أنشئوا مهمة لكل ما ليس له تاريخ في \u2068Agenda\u2069.',
  'Raccourcis clavier': 'اختصارات لوحة المفاتيح',
  'Sur ordinateur : g puis h pour l’Accueil, g puis d pour les Dossiers, g puis a pour les Annonces, g puis c pour l’Agenda, g puis t pour les Tâches.':
    'على الحاسوب: g ثم h للصفحة الرئيسية، وg ثم d للملفات، وg ثم a للإعلانات، وg ثم c للمواعيد، وg ثم t للمهام.',
  'Pendant une journée de l’essai, suivez cette routine et comptez les clients relancés.':
    'خلال يوم من فترة التجربة، اتبعوا هذا الروتين واحسبوا عدد العملاء الذين تابعتموهم.',
  'Pour les managers': 'للمديرين',
  'Module 5 · Piloter l’agence': 'الوحدة 5 · قيادة الوكالة',
  'Valider les passages, lire les rapports et comprendre où les dossiers s’arrêtent.':
    'المصادقة على تغييرات الحالة، وقراءة التقارير، وفهم المرحلة التي تتوقف فيها الملفات.',
  'Les managers et l’administrateur ont un menu Pilotage. Il sert à décider où mettre l’effort de l’équipe.':
    'للمديرين والمسؤول قائمة \u2068Pilotage\u2069. وتُستعمل لتحديد المجالات التي يجب أن يركّز عليها الفريق جهده.',
  'Activité → Passages à valider : les changements de statut demandés par les agents.':
    '\u2068Activité → Passages à valider\u2069: تغييرات الحالة التي يطلبها الوكلاء.',
  'Pilotage → Rapports : les indicateurs de l’agence.': '\u2068Pilotage → Rapports\u2069: مؤشرات الوكالة.',
  'Pilotage → Parcours des dossiers : où les dossiers s’arrêtent, de l’arrivée à la signature (si le module est activé pour l’agence).':
    '\u2068Pilotage → Parcours des dossiers\u2069: أين تتوقف الملفات، من وصولها إلى التوقيع (إذا كانت الوحدة مفعّلة للوكالة).',
  'Pilotage → Dossiers gagnés et perdus : pourquoi l’agence gagne et perd des dossiers (si le module est activé).':
    '\u2068Pilotage → Dossiers gagnés et perdus\u2069: لماذا تربح الوكالة ملفات وتخسر أخرى (إذا كانت الوحدة مفعّلة).',
  'Une revue hebdomadaire en 20 minutes': 'مراجعة أسبوعية في 20 دقيقة',
  'Regardez l’étape où le plus de dossiers s’arrêtent.': 'انظروا إلى المرحلة التي تتوقف فيها أكثر الملفات.',
  'Lisez les raisons de perte de la semaine.': 'اقرؤوا أسباب الخسارة خلال الأسبوع.',
  'Choisissez une seule action pour la semaine suivante, et dites-la à l’équipe.':
    'اختاروا إجراءً واحدًا للأسبوع الموالي، وأبلغوه للفريق.',
  'Ouvrez Rapports et notez trois chiffres de départ. Vous les comparerez à la fin de l’essai.':
    'افتحوا \u2068Rapports\u2069 ودوّنوا ثلاثة أرقام للانطلاق. ستقارنونها في نهاية فترة التجربة.',

  // Cours CRM
  'Le CRM expliqué aux agents immobiliers': 'نظام إدارة علاقات العملاء (CRM) مشروحًا للوكلاء العقاريين',
  'Six leçons courtes et pratiques sur le suivi des clients, la relance, les mandats et WhatsApp. Elles valent avec n’importe quel outil, même un carnet.':
    'ستة دروس قصيرة وعملية عن متابعة العملاء والتذكير والتفويضات وWhatsApp. وهي صالحة مع أي أداة، ولو كانت مجرد دفتر.',
  'Cours gratuits pour agents immobiliers au Maroc : pipeline, qualification des leads, relance, mandats, WhatsApp et loi 09-08.':
    'دروس مجانية للوكلاء العقاريين في المغرب: مسار الملفات، تأهيل العملاء المحتملين، التذكير، التفويضات، WhatsApp والقانون 09-08.',
  'Les bases': 'الأساسيات',
  'Leçon 1 · Ce qu’un CRM change dans une agence': 'الدرس 1 · ما الذي يغيّره نظام CRM في الوكالة',
  'Un CRM n’est pas un logiciel de plus : c’est la mémoire commune de l’agence.':
    'نظام CRM ليس برنامجًا إضافيًا: إنه الذاكرة المشتركة للوكالة.',
  'Dans beaucoup d’agences, le suivi des clients vit dans le téléphone de chaque agent : contacts WhatsApp, notes vocales, captures d’écran. Tant que l’agent est là, ça marche. Le jour où il part en congé ou quitte l’agence, ses clients partent avec lui.':
    'في وكالات كثيرة، تعيش متابعة العملاء في هاتف كل وكيل: جهات اتصال WhatsApp، ورسائل صوتية، ولقطات شاشة. ما دام الوكيل حاضرًا، يسير كل شيء على ما يرام. وفي اليوم الذي يأخذ فيه عطلة أو يغادر الوكالة، يغادر معه عملاؤه.',
  'Ce qu’apporte un CRM': 'ما يضيفه نظام CRM',
  'Une fiche par client, avec tout l’historique, lisible par l’équipe.':
    'بطاقة لكل عميل، بسجله الكامل، يطّلع عليها الفريق.',
  'Une liste claire de qui attend une réponse aujourd’hui.': 'قائمة واضحة بمن ينتظر ردًا اليوم.',
  'Des chiffres simples : combien de contacts, combien de visites, combien de ventes, et où ça bloque.':
    'أرقام بسيطة: كم طلبًا، وكم زيارة، وكم عملية بيع، وأين يتعثر العمل.',
  'Ce qu’un CRM ne fait pas': 'ما لا يفعله نظام CRM',
  'Il ne vend pas à votre place et il ne remplace pas le terrain. Un CRM rempli à moitié est pire qu’un carnet : on ne lui fait plus confiance. La règle d’or est simple : ce qui n’est pas dans le CRM n’existe pas.':
    'لا يبيع مكانكم ولا يعوّض العمل الميداني. ونظام CRM المملوء إلى النصف أسوأ من الدفتر: لأن الفريق يكفّ عن الثقة فيه. والقاعدة الذهبية بسيطة: ما ليس في نظام CRM غير موجود.',
  'Commencez petit : un mois où chaque nouveau contact a sa fiche vaut mieux qu’un grand import de vieux fichiers.':
    'ابدؤوا بخطوة صغيرة: شهر يحظى فيه كل اتصال جديد ببطاقته أفضل من استيراد كبير لملفات قديمة.',
  'Leçon 2 · Construire un pipeline qui ressemble à vos ventes': 'الدرس 2 · بناء مسار ملفات يشبه مبيعاتكم',
  'Cinq ou six étapes définies par un fait vérifiable, pas par une impression.':
    'خمس أو ست مراحل تحددها وقائع يمكن التحقق منها، لا انطباعات.',
  'Le pipeline est la suite d’étapes qu’un client traverse, du premier contact à la signature. Il sert à voir d’un coup d’œil où en est chaque dossier et où l’agence perd ses clients.':
    'مسار الملفات هو تسلسل المراحل التي يمر بها العميل، من أول اتصال إلى التوقيع. ويسمح بأن تروا بنظرة واحدة أين وصل كل ملف وأين تفقد الوكالة عملاءها.',
  'Une étape = un fait': 'مرحلة واحدة = واقعة واحدة',
  'Chaque étape doit se reconnaître sans discussion. « Client chaud » est une impression ; « visite faite » est un fait. Par exemple :':
    'يجب أن تُعرف كل مرحلة دون نقاش. «عميل متحمّس» انطباع، أما «الزيارة تمت» فواقعة. على سبيل المثال:',
  'Nouveau : le contact est arrivé.': 'جديد: وصل الطلب.',
  'En qualification : un premier échange a eu lieu.': 'قيد التأهيل: جرى أول تواصل.',
  'Qualifié : projet, budget et délai sont connus.': 'مؤهَّل: المشروع والميزانية والأجل معروفة.',
  'Visite ou rendez-vous fixé.': 'زيارة أو موعد محدد.',
  'Offre ou réservation.': 'عرض أو حجز.',
  'Gagné ou perdu, avec la raison.': 'ناجح أو خاسر، مع ذكر السبب.',
  'Les erreurs fréquentes': 'الأخطاء الشائعة',
  'Trop d’étapes : personne ne les tient à jour.': 'مراحل كثيرة جدًا: لا أحد يحدّثها.',
  'Des dossiers « en cours » depuis six mois : fermez-les en perdu, avec la raison.':
    'ملفات «جارية» منذ ستة أشهر: أغلقوها بوصفها خاسرة، مع ذكر السبب.',
  'Un pipeline différent par agent : les chiffres de l’agence ne veulent plus rien dire.':
    'مسار مختلف لكل وكيل: تفقد أرقام الوكالة معناها.',
  'Une fois par semaine, regardez l’étape où les dossiers s’accumulent. C’est là que se trouve votre meilleure marge de progrès.':
    'مرة في الأسبوع، انظروا إلى المرحلة التي تتراكم فيها الملفات. هناك يوجد أكبر هامش للتحسن.',
  'Leçon 3 · Qualifier un lead en cinq questions': 'الدرس 3 · تأهيل عميل محتمل في خمسة أسئلة',
  'Projet, budget, financement, délai, décideurs : ce qu’il faut savoir avant la première visite.':
    'المشروع والميزانية والتمويل والأجل وأصحاب القرار: ما يجب معرفته قبل الزيارة الأولى.',
  'Qualifier, c’est vérifier qu’un contact a un vrai projet que vous pouvez servir. Cela évite les visites inutiles et montre au client que vous l’écoutez.':
    'التأهيل هو التحقق من أن لدى الشخص مشروعًا حقيقيًا يمكنكم خدمته. وهذا يجنّبكم الزيارات غير المجدية ويُظهر للعميل أنكم تصغون إليه.',
  'Les cinq questions': 'الأسئلة الخمسة',
  'Le projet : achat, location, investissement ? Quel type de bien, quel quartier, quelles conditions non négociables ?':
    'المشروع: شراء أم كراء أم استثمار؟ أي نوع من العقارات، وأي حي، وما الشروط التي لا تقبل التفاوض؟',
  'Le budget : quel montant maximum, frais compris ?': 'الميزانية: ما المبلغ الأقصى، بما فيه المصاريف؟',
  'Le financement : apport, crédit déjà accordé ou en cours, vente d’un autre bien ?':
    'التمويل: مساهمة شخصية، أو قرض ممنوح أو قيد الدراسة، أو بيع عقار آخر؟',
  'Le délai : quand faut-il avoir les clés, et pourquoi cette date ?':
    'الأجل: متى يجب تسلّم المفاتيح، ولماذا هذا التاريخ؟',
  'Les décideurs : qui d’autre doit voir le bien avant de décider ?':
    'أصحاب القرار: من غيره يجب أن يرى العقار قبل اتخاذ القرار؟',
  'Notez les réponses dans la fiche du client, avec ses mots. Un « pas avant la rentrée » écrit vaut mieux qu’une étoile de priorité.':
    'دوّنوا الأجوبة في بطاقة العميل بكلماته هو. عبارة مكتوبة مثل «ليس قبل الدخول المدرسي» أفضل من نجمة أولوية.',
  'Posez les questions au fil de la conversation, pas comme un formulaire. Un client qui se sent interrogé se ferme.':
    'اطرحوا الأسئلة في سياق الحديث، لا كأنها استمارة. فالعميل الذي يشعر بأنه يُستجوب ينغلق.',
  'Leçon 4 · L’art de la relance': 'الدرس 4 · فن التذكير',
  'Répondre vite, relancer avec une raison, savoir s’arrêter.':
    'الرد بسرعة، والتذكير بسبب، ومعرفة متى تتوقفون.',
  'La plupart des clients ne disent pas non : ils arrêtent de répondre. Une bonne relance remet la conversation en route sans forcer.':
    'أغلب العملاء لا يقولون «لا»: إنهم يتوقفون عن الرد. والتذكير الجيد يعيد الحديث إلى مساره دون إلحاح.',
  'Trois règles': 'ثلاث قواعد',
  'Répondre vite au premier message : c’est souvent l’agence la plus rapide qui obtient la visite.':
    'الرد بسرعة على الرسالة الأولى: غالبًا ما تحصل الوكالة الأسرع على الزيارة.',
  'Relancer avec une raison : un nouveau bien, une baisse de prix, une question précise. « Vous avez du nouveau ? » n’en est pas une.':
    'التذكير بسبب: عقار جديد، أو انخفاض في الثمن، أو سؤال محدد. أما «هل من جديد؟» فليس سببًا.',
  'Savoir s’arrêter : après deux ou trois relances sans réponse, proposez au client de reprendre contact quand il le souhaite, et classez le dossier.':
    'معرفة متى تتوقفون: بعد تذكيرين أو ثلاثة دون رد، اقترحوا على العميل أن يعاود الاتصال متى شاء، وأغلقوا الملف.',
  'Un rythme simple': 'إيقاع بسيط',
  'Le jour même : réponse personnelle au premier message.': 'في اليوم نفسه: رد شخصي على الرسالة الأولى.',
  'Deux ou trois jours après une proposition : une question sur ce qu’il en a pensé.':
    'بعد يومين أو ثلاثة من اقتراح ما: سؤال عن رأيه فيه.',
  'Une semaine plus tard : un bien différent ou une information utile.':
    'بعد أسبوع: عقار مختلف أو معلومة مفيدة.',
  'Respectez toujours un « non merci » ou un « ne me contactez plus » : notez-le dans la fiche pour que personne dans l’agence ne relance.':
    'احترموا دائمًا عبارة «لا، شكرًا» أو «لا تتصلوا بي مجددًا»: دوّنوها في البطاقة حتى لا يعاود أحد في الوكالة الاتصال.',
  'Mandats et relation client': 'التفويضات والعلاقة مع العملاء',
  'Leçon 5 · Rentrer et tenir ses mandats': 'الدرس 5 · الحصول على التفويضات والوفاء بها',
  'Un mandat écrit et clair protège le propriétaire, l’acheteur et l’agence.':
    'التفويض المكتوب والواضح يحمي المالك والمشتري والوكالة.',
  'Le mandat est l’accord par lequel un propriétaire confie la vente ou la location de son bien à une agence. Sans écrit, la commission et le rôle de chacun restent discutables.':
    'التفويض هو الاتفاق الذي يعهد بموجبه المالك إلى وكالة ببيع عقاره أو كرائه. ودون عقد مكتوب، تظل العمولة ودور كل طرف موضع نقاش.',
  'Ce qu’un bon mandat précise': 'ما يحدده التفويض الجيد',
  'Le bien et son prix demandé.': 'العقار والثمن المطلوب.',
  'Le type de mandat : simple (le propriétaire peut confier le bien à d’autres agences) ou exclusif (une seule agence).':
    'نوع التفويض: عادي (يمكن للمالك أن يعهد بالعقار إلى وكالات أخرى) أو حصري (وكالة واحدة).',
  'La durée et la façon d’y mettre fin.': 'المدة وطريقة إنهائه.',
  'La commission : pourcentage ou forfait, et qui la paie.': 'العمولة: نسبة مئوية أو مبلغ جزافي، ومن يؤديها.',
  'Ce que l’agence s’engage à faire : photos, diffusion, visites, comptes rendus.':
    'ما تلتزم الوكالة بفعله: الصور، والنشر، والزيارات، والتقارير.',
  'Tenir le mandat': 'الوفاء بالتفويض',
  'Un propriétaire qui n’a pas de nouvelles pense que rien ne se passe. Envoyez un compte rendu régulier : nombre de demandes, visites faites, retours des visiteurs, offres reçues. C’est ce compte rendu qui transforme un mandat simple en exclusivité la fois suivante.':
    'المالك الذي لا تصله أخبار يظن أن شيئًا لا يحدث. أرسلوا تقريرًا منتظمًا: عدد الطلبات، والزيارات المنجزة، وانطباعات الزوار، والعروض المتوصَّل بها. هذا التقرير هو ما يحوّل التفويض العادي إلى تفويض حصري في المرة القادمة.',
  'Faites relire votre modèle de mandat par un professionnel du droit : cette leçon décrit de bonnes pratiques, pas des obligations légales.':
    'اطلبوا من مختص في القانون مراجعة نموذج التفويض الخاص بكم: يصف هذا الدرس ممارسات جيدة، لا التزامات قانونية.',
  'Leçon 6 · WhatsApp et loi 09-08 : les bons réflexes': 'الدرس 6 · WhatsApp والقانون 09-08: العادات الصحيحة',
  'Les données de vos clients sont un fichier : informer, demander l’accord pour la prospection, respecter les refus.':
    'بيانات عملائكم ملف: الإخبار، وطلب الموافقة على الاستقطاب، واحترام الرفض.',
  'Au Maroc, la loi 09-08 protège les personnes dont on traite les données personnelles. Le fichier clients d’une agence en fait partie : noms, téléphones, projets, budgets.':
    'في المغرب، يحمي القانون 09-08 الأشخاص الذين تُعالَج معطياتهم الشخصية. وملف عملاء الوكالة من بينها: الأسماء، والهواتف، والمشاريع، والميزانيات.',
  'Les principes à retenir': 'المبادئ التي يجب تذكّرها',
  'Informer : dire au client qui garde ses données, pourquoi et comment exercer ses droits.':
    'الإخبار: إبلاغ العميل بمن يحتفظ بمعطياته، ولماذا، وكيف يمارس حقوقه.',
  'Les droits du client : accès, rectification et opposition. Il peut demander ce que vous savez de lui et vous demander d’arrêter.':
    'حقوق العميل: الولوج، والتصحيح، والتعرض. يمكنه أن يسأل عما تعرفونه عنه وأن يطلب منكم التوقف.',
  'La prospection par e-mail : la loi demande en principe le consentement préalable de la personne.':
    'الاستقطاب عبر البريد الإلكتروني: يشترط القانون مبدئيًا الموافقة المسبقة للشخص.',
  'La déclaration : un fichier clients se déclare à la CNDP, l’autorité marocaine de protection des données.':
    'التصريح: يُصرَّح بملف العملاء لدى اللجنة الوطنية لمراقبة حماية المعطيات ذات الطابع الشخصي (CNDP)، الهيئة المغربية لحماية المعطيات.',
  'WhatsApp au quotidien': 'WhatsApp في العمل اليومي',
  'Écrivez d’abord à ceux qui vous ont contacté ou qui ont accepté d’être recontactés.':
    'راسلوا أولًا من تواصلوا معكم أو قبلوا أن يُعاد الاتصال بهم.',
  'Utilisez un compte professionnel au nom de l’agence plutôt que le numéro personnel d’un agent.':
    'استعملوا حسابًا مهنيًا باسم الوكالة بدل الرقم الشخصي لأحد الوكلاء.',
  'Pas de messages groupés à des inconnus : c’est mal reçu et WhatsApp peut bloquer le numéro.':
    'لا رسائل جماعية لأشخاص لا تعرفونهم: فهي غير مستحبة وقد يحظر WhatsApp الرقم.',
  'Notez dans la fiche le refus d’un client, pour que personne ne lui réécrive.':
    'دوّنوا في البطاقة رفض العميل، حتى لا يراسله أحد من جديد.',
  'WhatsApp Business limite aussi les messages libres à 24 heures après le dernier message du client ; au-delà, il faut un modèle de message approuvé par Meta.':
    'يحصر WhatsApp Business أيضًا الرسائل الحرة في 24 ساعة بعد آخر رسالة للعميل؛ وبعدها يلزم نموذج رسالة معتمد من Meta.',
  'Cette leçon résume des principes généraux et n’est pas un avis juridique. Pour votre propre fichier, référez-vous au site de la CNDP ou à un avocat.':
    'يلخّص هذا الدرس مبادئ عامة وليس استشارة قانونية. وبالنسبة إلى ملفكم، ارجعوا إلى موقع CNDP أو إلى محامٍ.',
};
