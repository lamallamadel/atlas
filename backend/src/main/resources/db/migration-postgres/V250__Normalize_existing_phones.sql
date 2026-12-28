-- SF-31, EX-QDD-014 : les numéros déjà en base passent une fois au format international, avec la
-- règle R-QDD-01 appliquée par owner/PhoneNumbers.normalize à chaque nouvel enregistrement :
-- espaces, points, tirets et parenthèses retirés ; « 00 » devient « + » ; un numéro marocain local
-- (05, 06 ou 07 suivi de 8 chiffres) devient +212 suivi des 9 derniers chiffres ; « +2120… » est
-- corrigé en « +212… ». Le résultat n'est gardé que s'il est un numéro international valable
-- (+, puis 8 à 15 chiffres sans zéro en tête). Un numéro illisible reste tel quel ; l'administrateur
-- le voit dans la liste des numéros illisibles (GET /api/v1/contacts/unreadable-phones). L'ancienne
-- valeur de chaque numéro réécrit est gardée dans normalized_phone (V249).

CREATE TEMPORARY TABLE tmp_phone_candidate (
    table_name VARCHAR(64) NOT NULL,
    row_id BIGINT NOT NULL,
    old_value VARCHAR(50) NOT NULL,
    new_value VARCHAR(50) NOT NULL
) ON COMMIT DROP;

INSERT INTO tmp_phone_candidate (table_name, row_id, old_value, new_value)
SELECT table_name, row_id, old_value, p4
FROM (
    SELECT table_name, row_id, old_value,
           CASE WHEN p3 LIKE '+2120%' THEN '+212' || substr(p3, 6) ELSE p3 END AS p4
    FROM (
        SELECT table_name, row_id, old_value,
               CASE WHEN p2 ~ '^0[5-7][0-9]{8}$' THEN '+212' || substr(p2, 2) ELSE p2 END AS p3
        FROM (
            SELECT table_name, row_id, old_value,
                   CASE WHEN p1 LIKE '00%' THEN '+' || substr(p1, 3) ELSE p1 END AS p2
            FROM (
                SELECT 'contact' AS table_name, id AS row_id, phone AS old_value,
                       regexp_replace(phone, '[[:space:].()-]', '', 'g') AS p1
                FROM contact WHERE phone IS NOT NULL
                UNION ALL
                SELECT 'lead', id, phone, regexp_replace(phone, '[[:space:].()-]', '', 'g')
                FROM lead WHERE phone IS NOT NULL
            ) s1
        ) s2
    ) s3
) s4
WHERE p4 ~ '^\+[1-9][0-9]{7,14}$' AND p4 <> old_value;

INSERT INTO normalized_phone (table_name, row_id, old_value, new_value, migration)
SELECT table_name, row_id, old_value, new_value, 'V250' FROM tmp_phone_candidate;

UPDATE contact c SET phone = t.new_value
FROM tmp_phone_candidate t WHERE t.table_name = 'contact' AND t.row_id = c.id;

UPDATE lead l SET phone = t.new_value
FROM tmp_phone_candidate t WHERE t.table_name = 'lead' AND t.row_id = l.id;

-- Un numéro illisible garde sa valeur, sans les espaces autour.
UPDATE contact SET phone = btrim(phone) WHERE phone IS NOT NULL AND phone <> btrim(phone);
UPDATE lead SET phone = btrim(phone) WHERE phone IS NOT NULL AND phone <> btrim(phone);

-- EX-QDD-011 : les e-mails sont comparés sans majuscules ni espaces ; les espaces autour partent.
UPDATE contact SET email = NULLIF(btrim(email), '') WHERE email IS NOT NULL AND email <> btrim(email);
UPDATE lead SET email = NULLIF(btrim(email), '') WHERE email IS NOT NULL AND email <> btrim(email);
