# SF-33 : fiche de relecture de l'arabe de l'assistant du portail

1 janv. 2027 · lot 2.3 · EX-AGT-047 · annexe de [SF-33](SF-33_agents_ia.md)

Cette fiche sert au relecteur dont l'arabe est la langue maternelle. Elle liste tous les textes que la fenêtre de l'assistant du portail affiche en arabe, avec le français d'origine et ce qui reste à trancher. Les textes sont dans `frontend/src/app/i18n/portal-messages.ar.ts`.

## État

- Relecture faite dans cette demande : cohérence des termes d'un texte à l'autre, graphie, accords, sens par rapport au français. Cinq textes ont été corrigés ; ils sont marqués dans la colonne « Remarque ».
- Relecture qui reste à faire : celle d'un locuteur natif (EX-AGT-047). Elle n'a pas eu lieu. Tant qu'elle manque, l'assistant reste coupé en production (`ATLAS_PORTAL_ASSISTANT_ENABLED`).

## Questions pour le relecteur

1. **Tutoiement ou pluriel de politesse.** La fenêtre s'adresse au visiteur au masculin singulier (« اختر », « اكتب », « استعمل », « لا تدفع »). Les formulaires du portail emploient le pluriel (« أدخلوا », « اختاروا »). Une seule forme est à retenir pour la fenêtre, et de préférence pour tout le portail.
2. **« Fiche ».** La fenêtre écrit « بطاقة » partout (« بطاقة هذا الإعلان », « حسب البطاقة »). « صفحة الإعلان » est une autre possibilité.
3. **« Prix ».** « الثمن » dans la fenêtre, « السعر » dans le motif de signalement de la fiche.
4. **Termes de la vente et de la location.** « وعد بالبيع », « تسبيق », « الضمانة », « محضر حالة العقار », « الموثق » : à confirmer pour le Maroc.
5. **Graphie du tanwin.** Deux graphies coexistent dans le portail (« مرحباً » et « سببًا »). La fenêtre écrit « اً ».
6. **Genre d'Atlas.** Le portail accorde Atlas au féminin (« تحققت Atlas », « راقبتها Atlas »).
7. **Nombre d'annonces.** « {n} إعلان(ات) مطابقة » ne fait pas l'accord du nombre.
8. **Deux-points.** Pour les lecteurs d'écran, la fenêtre écrit « المساعد : » avec une espace avant les deux-points, comme en français.

## Mots que l'assistant reconnaît dans une phrase écrite en arabe

L'assistant ne devine pas : il reconnaît des mots. La liste des genres de bien a été complétée dans cette demande pour couvrir les mêmes biens qu'en français.

| Ce que le visiteur veut dire | Mots reconnus | Remarque |
|---|---|---|
| Un genre de bien | شقة، شقق، فيلا، فيلات، منزل، منازل، رياض، استوديو، ستوديو، أرض، أراضي، بقعة، بقع، مكتب، مكاتب، محل، محلات، دوبلكس | Avec l'article et les particules collées (« الشقة », « بالشقة », « للأرض »). « دار » et « بيت » ne sont pas reconnus : « دار » est dans « الدار البيضاء ». « رياض » est aussi un nom de quartier. |
| Acheter | شراء، أشتري، للبيع | « للبيع » ajouté dans cette demande. |
| Louer | كراء، إيجار، أكتري | |
| Le prix | ثمن، سعر | |
| Négocier | تفاوض، تخفيض | |
| La surface, les pièces | مساحة، غرف | |
| L'adresse, le quartier | عنوان، حي، موقع | |
| Les équipements | تجهيز، موقف، مصعد | |
| Autres informations | معلومات، طابق | |
| Une visite | زيارة | |
| Être recontacté | تواصل، اتصل | |
| Signaler | بلاغ، تبليغ، احتيال، نصب | |
| Chercher | ابحث، أبحث، البحث | |
| Peu importe | لا يهم، جميع | |
| Un montant | مليون، ألف | |

## Textes de la fenêtre

| Français | Arabe | Remarque |
|---|---|---|
| Une question ? L’assistant répond | سؤال؟ المساعد يجيب |  |
| Fermer l’assistant | إغلاق المساعد |  |
| Assistant automatique, sans IA : il répond seulement avec ce qui est écrit sur les annonces. Rien n’est gardé tant que vous ne demandez pas à être recontacté(e). | مساعد آلي بدون ذكاء اصطناعي: يجيب فقط بما هو مكتوب في الإعلانات. لا يُحفظ أي شيء ما لم تطلب أن يتم التواصل معك. | « ما لم تطلب » : masculin singulier. |
| Vous | أنت | Masculin singulier, lu par les lecteurs d'écran seulement. |
| Assistant | المساعد |  |
| Assistant du portail | مساعد البوابة |  |
| Assistant de {agence} | مساعد {agence} |  |
| Questions sur cette annonce | أسئلة حول هذا الإعلان |  |
| Le prix | الثمن | « الثمن » (usage marocain) plutôt que « السعر » ; la fiche écrit « السعر » dans les motifs de signalement. Un seul mot à choisir. |
| Surface et pièces | المساحة والغرف |  |
| Le quartier | الحي |  |
| Les équipements | التجهيزات |  |
| Autres informations | معلومات أخرى |  |
| L’adresse exacte | العنوان الدقيق |  |
| Le prix est-il négociable ? | هل الثمن قابل للتفاوض؟ | « الثمن » (usage marocain) plutôt que « السعر » ; la fiche écrit « السعر » dans les motifs de signalement. Un seul mot à choisir. |
| Être recontacté(e) | أريد أن يتم التواصل معي | Tournure passive calquée (« يتم التواصل »). Autre forme possible : « أريد أن تتواصلوا معي ». À choisir. |
| Chercher un autre bien | البحث عن عقار آخر |  |
| Chercher un bien | البحث عن عقار |  |
| Les étapes d’un achat | مراحل الشراء |  |
| Les étapes d’une location | مراحل الكراء | « الكراء » (usage marocain) plutôt que « الإيجار ». |
| Vous cherchez à | تبحث عن | Masculin singulier, lu par les lecteurs d'écran seulement. |
| Budget maximum | الميزانية القصوى |  |
| Peu importe | لا يهم |  |
| Voir tous les résultats | عرض جميع النتائج |  |
| Recommencer la recherche | إعادة البحث |  |
| Autre chose | شيء آخر |  |
| Votre message | رسالتك |  |
| Écrivez votre message… | اكتب رسالتك… |  |
| Conversation | المحادثة |  |
| automatique, sans IA | آلي، بدون ذكاء اصطناعي |  |
| avec IA | بالذكاء الاصطناعي | Non affiché tant que l'IA est coupée (lot 7). |
| C’est noté : votre message partira avec votre demande. | تم التسجيل: ستُرسل رسالتك مع طلبك. |  |
| Je ne trouve pas d’annonce dans cette ville. Choisissez une ville de la liste, ou « Toutes les villes ». | لا أجد إعلانات في هذه المدينة. اختر مدينة من القائمة أو «جميع المدن». |  |
| Je n’ai pas compris ce montant. Écrivez-le en dirhams, par exemple {exemple}. | لم أفهم هذا المبلغ. اكتبه بالدرهم، مثلاً {exemple}. |  |
| Écrivez un nombre de pièces, par exemple 3. | اكتب عدد الغرف، مثلاً 3. |  |
| Envoyer | إرسال |  |
| Votre demande sera transmise à {annonceur}, avec vos questions et vos messages sur cette annonce. | سيُرسَل طلبك إلى {annonceur}، مع أسئلتك ورسائلك حول هذا الإعلان. | Réécrit dans cette demande : la fenêtre ne promet plus « cette conversation ». |
| Un téléphone ou un e-mail suffit. | يكفي رقم هاتف أو بريد إلكتروني. |  |
| Envoi… | جارٍ الإرسال… |  |
| Transmettre ma demande | إرسال طلبي |  |
| son propriétaire | مالكه | Sert dans « نشره مالكه » : accord à vérifier selon la phrase. |
| Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds d’après la fiche de cette annonce. | مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أجيب انطلاقاً من بطاقة هذا الإعلان. |  |
| Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je réponds d’après la fiche de cette annonce, publiée par {annonceur}. | مرحباً، أنا المساعد الآلي لـ Atlas، ولست شخصاً. أجيب انطلاقاً من بطاقة هذا الإعلان الذي نشره {annonceur}. | « بطاقة » pour « fiche » : mot employé partout dans la fenêtre ; « صفحة الإعلان » serait plus courant. À choisir une fois. |
| Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds seulement sur les annonces de {agence}. | مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أجيب فقط عن إعلانات {agence}. |  |
| Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je vous aide à trouver un bien parmi ses annonces. | مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أساعدك على إيجاد عقار من بين إعلاناتها. |  |
| Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je vous aide à trouver un bien parmi les annonces publiées sur Atlas. | مرحباً، أنا المساعد الآلي لـ Atlas، ولست شخصاً. أساعدك على إيجاد عقار من بين الإعلانات المنشورة على Atlas. |  |
| En général : visite, accord sur le prix avec le vendeur, compromis de vente avec une avance, puis acte définitif chez le notaire une fois le financement obtenu. L’annonceur vous précise ce qui vaut pour son bien. | بشكل عام: زيارة، ثم الاتفاق على الثمن مع البائع، ثم وعد بالبيع مع تسبيق، ثم العقد النهائي لدى الموثق بعد الحصول على التمويل. يوضح لك المعلن ما ينطبق على عقاره. | « وعد بالبيع » pour « compromis de vente » : terme juridique à confirmer (« عقد ابتدائي » ?). « تسبيق » pour « avance ». |
| En général : visite, dossier (pièce d’identité, justificatifs de revenus), contrat de bail, caution, puis remise des clés avec un état des lieux. L’annonceur vous précise ce qui vaut pour son bien. | بشكل عام: زيارة، ثم ملف (بطاقة التعريف، ما يثبت الدخل)، ثم عقد الكراء والضمانة، ثم تسليم المفاتيح مع محضر حالة العقار. يوضح لك المعلن ما ينطبق على عقاره. | « الضمانة » pour « caution » et « محضر حالة العقار » pour « état des lieux » : termes à confirmer. |
| J’ouvre la réservation en ligne : choisissez un créneau libre. | أفتح الحجز عبر الإنترنت: اختر موعداً متاحاً. |  |
| Les visites de cette annonce ne se réservent pas en ligne. Laissez vos coordonnées : l’annonceur vous propose un créneau. | لا يمكن حجز زيارة هذا الإعلان عبر الإنترنت. اترك معلومات الاتصال بك وسيقترح عليك المعلن موعداً. |  |
| Avec votre accord, je transmets à {annonceur} votre demande, avec vos questions et vos messages sur cette annonce. | بموافقتك، أرسل إلى {annonceur} طلبك، مع أسئلتك ورسائلك حول هذا الإعلان. | Réécrit dans cette demande, même raison. |
| Je réponds seulement avec ce qui est écrit sur la fiche. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées. | أجيب فقط بما هو مكتوب في البطاقة. يمكنني إرسال سؤالك إلى {annonceur} إذا تركت معلومات الاتصال بك. |  |
| Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur. | أجيب فقط بما هو مكتوب في الإعلانات. افتح إعلاناً لإرسال سؤالك إلى صاحبه. |  |
| Vous cherchez à acheter ou à louer ? | هل تبحث عن الشراء أم الكراء؟ | Masculin singulier, lu par les lecteurs d'écran seulement. |
| Dans quelle ville ? | في أي مدينة؟ |  |
| Quel budget maximum ? | ما هي ميزانيتك القصوى؟ |  |
| Combien de pièces ? | كم عدد الغرف؟ |  |
| {n} annonce(s) correspondent. Les plus récentes : | {n} إعلان(ات) مطابقة. الأحدث: | L'accord du nombre n'est pas fait (« 1 إعلان », « 3 إعلانات », « 11 إعلاناً ») : forme neutre « إعلان(ات) », à revoir. |
| Aucune annonce ne correspond pour l’instant. Essayez un autre budget ou une autre ville. | لا يوجد إعلان مطابق حالياً. جرّب ميزانية أخرى أو مدينة أخرى. |  |
| La recherche n’a pas répondu. Réessayez dans un instant. | لم يستجب البحث. أعد المحاولة بعد لحظة. |  |
| Pour cette annonce, utilisez le formulaire de contact de la fiche. | بخصوص هذا الإعلان، استعمل استمارة الاتصال الموجودة في البطاقة. |  |
| Ouvrir le formulaire de contact | فتح استمارة الاتصال |  |
| J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par téléphone, WhatsApp ou e-mail. | أوافق على أن يتواصل معي {annonceur} بخصوص طلبي، عبر الهاتف أو واتساب أو البريد الإلكتروني. | Texte de preuve : mot pour mot `ConsentProof.ASSISTANT_CONTACT_AR`. Le changer change la version (`ASSISTANT_CONTACT_V1`), ici et sur le serveur ; validation de l'avocat attendue. |
| le particulier qui publie cette annonce | الشخص الذي نشر هذا الإعلان | Texte de preuve, comme la case. |
| l’agence qui publie cette annonce | الوكالة التي نشرت هذا الإعلان | Texte de preuve, comme la case. |
| Le texte d’accord a changé. Rechargez la page, puis renvoyez votre demande. | تغيّر نص الموافقة. أعد تحميل الصفحة ثم أرسل طلبك من جديد. |  |
| L’assistant n’est plus disponible aujourd’hui. Pour joindre un annonceur, utilisez le formulaire de contact de sa fiche. | المساعد غير متاح اليوم. للتواصل مع صاحب إعلان، استعمل استمارة الاتصال الموجودة في بطاقته. |  |
| C’est transmis à {annonceur}. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail. | تم الإرسال إلى {annonceur}. سيتم التواصل معك عبر الهاتف أو واتساب أو البريد الإلكتروني. |  |
| Prix affiché sur la fiche : {prix}. | الثمن المعروض في البطاقة: {prix}. |  |
| La fiche n’indique pas de prix. | لا تذكر البطاقة أي ثمن. |  |
| {n} m² | {n} م² |  |
| D’après la fiche : {details}. | حسب البطاقة: {details}. |  |
| La fiche n’indique ni la surface ni le nombre de pièces. | لا تذكر البطاقة المساحة ولا عدد الغرف. |  |
| D’après la fiche, le bien est à {quartier}, {ville}. | حسب البطاقة، يوجد العقار في {quartier}، {ville}. |  |
| D’après la fiche, le bien est à {ville} ; le quartier n’est pas indiqué. | حسب البطاقة، يوجد العقار في {ville}؛ والحي غير مذكور. |  |
| La fiche n’indique pas le quartier. | لا تذكر البطاقة الحي. |  |
| L’adresse exacte est donnée par l’annonceur. | يقدّم المعلن العنوان الدقيق. |  |
| Équipements indiqués sur la fiche : {liste}. | التجهيزات المذكورة في البطاقة: {liste}. |  |
| La fiche n’indique pas d’équipements. | لا تذكر البطاقة أي تجهيزات. |  |
| Autres informations de la fiche : {liste}. | معلومات أخرى من البطاقة: {liste}. |  |
| La fiche ne donne pas d’autres informations. | لا تقدم البطاقة معلومات أخرى. |  |
| Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix. | لا أتحدث عن التخفيض ولا عن التفاوض: المعلن وحده يمكنه أن يجيبك عن الثمن. |  |
| Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite. | لا أقدّم العنوان الدقيق. يمنحك إياه المعلن، مثلاً عند الزيارة. |  |
| Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur. | يحمل هذا الإعلان شارة «موثّق من Atlas»: تحققت Atlas من المعلن. | Corrigé dans cette demande : « تحققت Atlas », au féminin comme ailleurs sur le portail. |
| Ne payez rien avant d’avoir visité le bien. | لا تدفع أي مبلغ قبل زيارة العقار. | Masculin singulier. |
| Signaler cette annonce | الإبلاغ عن هذا الإعلان | « الإبلاغ », mot de la fiche ; la maquette écrivait « التبليغ ». |
| Pour quel motif signalez-vous cette annonce ? | لأي سبب تبلّغ عن هذا الإعلان؟ |  |
| Rien de cette conversation n’est joint au signalement. | لا يُرفق أي شيء من هذه المحادثة بالبلاغ. |  |
| Signalement envoyé à l’équipe de modération d’Atlas. Merci. | تم إرسال البلاغ إلى فريق الإشراف في Atlas. شكراً. | Corrigé dans cette demande : « شكراً », écrit comme « مرحباً » dans la fenêtre. « فريق الإشراف » pour « équipe de modération » : à confirmer. |
| Le signalement n’a pas pu être envoyé. Réessayez dans un instant. | تعذّر إرسال البلاغ. أعد المحاولة بعد لحظة. | Corrigé dans cette demande : « بعد لحظة », comme pour la recherche. |

## Textes repris du reste du portail

La fenêtre affiche aussi ces textes, écrits pour d'autres écrans du portail.

| Français | Arabe | Remarque |
|---|---|---|
| Acheter | شراء |  |
| Annuler | إلغاء |  |
| Choisir un motif… | اختر سببًا… | Tanwin écrit « سببًا », ailleurs « موعداً » : deux graphies dans le portail. |
| Email | البريد الإلكتروني |  |
| Fermer | إغلاق |  |
| Louer | كراء |  |
| Motif | السبب |  |
| Nombre de pièces | عدد الغرف |  |
| Particulier | مالك خاص | « مالك خاص » : à confirmer (« شخص ذاتي », « خواص » ?). |
| Réserver une visite | احجز زيارة | Impératif singulier, alors que les autres choix sont des noms (« شراء », « البحث عن عقار »). |
| Sans limite | دون حد | Traduit dans les textes de la vitrine : « دون حد ». |
| Toutes les villes | جميع المدن |  |
| Téléphone (WhatsApp) | الهاتف (واتساب) |  |
| Ville | المدينة |  |
| Votre nom | اسمك |  |
| Vérifié Atlas | موثّق من Atlas |  |
| {n} pièces | {n} غرف |  |
| Arnaque ou annonce suspecte | احتيال أو إعلان مشبوه | Motif de signalement de la fiche. |
| Informations fausses (prix, surface, photos…) | معلومات خاطئة (السعر، المساحة، الصور…) | Motif de signalement de la fiche. |
| Annonce en double | إعلان مكرر | Motif de signalement de la fiche. |
| Contenu inapproprié ou publicité | محتوى غير لائق أو إشهار | Motif de signalement de la fiche. |

## Modèles WhatsApp du plan de suivi (lot 5.1, ajoutés le 2027-01-02)

Ces quatre textes ne sont pas ceux de l'assistant du portail : ce sont les messages que l'agent IA « Suivi des leads » propose à l'agence pour un client dont le dossier est en arabe. Ils sont à déposer chez Meta tels quels ; une correction après l'approbation oblige à redéposer le modèle. Les parties entre accolades sont remplies par Atlas (prénom du client, projet, nom de l'agent, nom de l'agence). Même registre que le modèle « Suivi du dossier » déjà au catalogue : arabe standard, vouvoiement pluriel.

| Modèle | Français | Arabe | Remarque |
|---|---|---|---|
| `lead_follow_up_1` (J+1) | Bonjour {{CLIENT_FIRST_NAME}}, je reviens vers vous au sujet de votre demande pour « {{PROJECT}} ». Souhaitez-vous que je vous propose un créneau de visite ? {{AGENT_NAME}}, de {{AGENCY_NAME}}, reste à votre disposition. | مرحبا {{CLIENT_FIRST_NAME}}، أعود إليكم بخصوص طلبكم حول « {{PROJECT}} ». هل ترغبون في أن أقترح عليكم موعدا للزيارة؟ {{AGENT_NAME}} من {{AGENCY_NAME}} رهن إشارتكم. | « رهن إشارتكم » : repris du modèle « Suivi du dossier ». |
| `lead_follow_up_2` (J+3) | Bonjour {{CLIENT_FIRST_NAME}}, avez-vous eu le temps de regarder « {{PROJECT}} » ? {{AGENT_NAME}}, de {{AGENCY_NAME}}, répond à vos questions quand vous voulez. | مرحبا {{CLIENT_FIRST_NAME}}، هل أتيحت لكم الفرصة للاطلاع على « {{PROJECT}} »؟ {{AGENT_NAME}} من {{AGENCY_NAME}} يجيب عن أسئلتكم متى شئتم. | Le verbe est au masculin (« يجيب ») quel que soit l'agent : à confirmer, ou à tourner sans verbe conjugué. |
| `lead_other_listings` (J+7, prospection) | Bonjour {{CLIENT_FIRST_NAME}}, d'autres biens peuvent correspondre à votre recherche autour de « {{PROJECT}} ». Voulez-vous que {{AGENT_NAME}}, de {{AGENCY_NAME}}, vous les envoie ? Si vous ne souhaitez plus recevoir de propositions, dites-le-nous simplement. | مرحبا {{CLIENT_FIRST_NAME}}، لدينا عقارات أخرى قد تناسب بحثكم حول « {{PROJECT}} ». هل ترغبون في أن يرسلها إليكم {{AGENT_NAME}} من {{AGENCY_NAME}}؟ إذا كنتم لا ترغبون في تلقي اقتراحاتنا، يكفي أن تخبرونا بذلك. | La dernière phrase est le moyen de refus exigé pour la prospection : elle doit rester claire. Même question sur le masculin (« يرسلها »). |
| `lead_follow_up_last` (J+14) | Bonjour {{CLIENT_FIRST_NAME}}, sans nouvelle de votre part, {{AGENT_NAME}}, de {{AGENCY_NAME}}, ne vous écrira plus au sujet de « {{PROJECT}} ». Vous pouvez répondre à ce message à tout moment. | مرحبا {{CLIENT_FIRST_NAME}}، في غياب رد منكم، لن يراسلكم {{AGENT_NAME}} من {{AGENCY_NAME}} مجددا بخصوص « {{PROJECT}} ». يمكنكم الرد على هذه الرسالة في أي وقت. | Même question sur le masculin (« يراسلكم »). |

## Ce qui reste en français quand le portail est en arabe

- Les messages d'erreur du formulaire de contact que la fenêtre reprend (nom manquant, téléphone ou e-mail illisible, envoi refusé).
- Les titres, les descriptions et les noms de quartier des annonces, écrits par les annonceurs.
- L'essai de l'écran « Agents IA », dans l'espace de l'agence : ses réglages et ses messages sont en français, seule la conversation essayée passe en arabe.
- Sur le domaine d'une agence qui a retiré l'arabe dans ses réglages, la fenêtre entière parle français, de gauche à droite, dans une page qui reste en arabe.
