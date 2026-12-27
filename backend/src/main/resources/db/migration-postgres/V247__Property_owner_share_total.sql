-- SF-03, décision D4 du 2026-12-27 : le total des parts en cours d'un bien ne dépasse pas 100 %,
-- vérifié aussi par la base. Le code le vérifie déjà sous verrou du bien ; ce déclencheur en est
-- le filet. PostgreSQL seulement : H2 (tests et développement) garde le contrôle du code.

CREATE OR REPLACE FUNCTION bien_proprietaire_total_check() RETURNS trigger AS $$
DECLARE
    total NUMERIC;
BEGIN
    -- Même verrou que le code : deux ajouts en même temps sur un bien passent l'un après l'autre.
    PERFORM 1 FROM property WHERE id = NEW.property_id FOR UPDATE;
    SELECT COALESCE(SUM(share_percent), 0) INTO total
    FROM bien_proprietaire
    WHERE property_id = NEW.property_id AND ended_on IS NULL;
    IF total > 100 THEN
        RAISE EXCEPTION 'Le total des parts du bien % dépasserait 100 %% (% %%)', NEW.property_id, total
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_bien_proprietaire_total
    AFTER INSERT OR UPDATE OF share_percent, ended_on, property_id ON bien_proprietaire
    FOR EACH ROW
    WHEN (NEW.ended_on IS NULL AND NEW.share_percent IS NOT NULL)
    EXECUTE FUNCTION bien_proprietaire_total_check();

-- Les lignes déjà au-delà de 100 % ne sont pas modifiées : elles sont signalées dans le journal de
-- la migration, pour être corrigées à la main.
DO $$
DECLARE
    over INTEGER;
BEGIN
    SELECT COUNT(*) INTO over FROM (
        SELECT property_id FROM bien_proprietaire
        WHERE ended_on IS NULL
        GROUP BY property_id
        HAVING SUM(share_percent) > 100) t;
    IF over > 0 THEN
        RAISE WARNING 'V247 : % bien(s) ont déjà plus de 100 %% de parts en cours', over;
    END IF;
END;
$$;
