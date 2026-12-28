/*
 * Un propriétaire inscrit par téléphone a pour identifiant son numéro sans « + » (212612345678).
 * Il le tape comme il en a l'habitude (06 12 34 56 78, +212…, 00212…) : on le met à cette forme à
 * l'envoi. Mêmes règles que PhoneNumbers.normalize (backend). Tout autre identifiant, e-mail
 * compris, part tel quel.
 */
(function () {
  function identifiant(saisi) {
    var s = saisi.replace(/[\s.\-()]/g, '');
    if (!/^\+?\d+$/.test(s)) return saisi;
    if (s.indexOf('00') === 0) s = '+' + s.slice(2);
    if (/^0[5-7]\d{8}$/.test(s)) s = '+212' + s.slice(1);
    if (s.indexOf('+2120') === 0) s = '+212' + s.slice(5);
    return /^\+[1-9]\d{7,14}$/.test(s) ? s.slice(1) : saisi;
  }

  document.addEventListener(
    'submit',
    function (e) {
      var champ = e.target && e.target.querySelector && e.target.querySelector('input[name="username"]');
      if (champ) champ.value = identifiant(champ.value);
    },
    true
  );
})();
