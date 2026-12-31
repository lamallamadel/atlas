-- Une campagne dit par quel canal elle est menée et, si l'agence en fixe un, son objectif : le
-- chiffre visé et le nombre à atteindre. Les campagnes déjà créées n'ont ni l'un ni l'autre.
ALTER TABLE campaign ADD COLUMN channel VARCHAR(32);
ALTER TABLE campaign ADD COLUMN goal_metric VARCHAR(16);
ALTER TABLE campaign ADD COLUMN goal_target INTEGER;

ALTER TABLE campaign ADD CONSTRAINT ck_campaign_channel CHECK (channel IN
    ('EVENT', 'SOCIAL_MEDIA', 'PORTAL', 'ADVERTISING', 'WEB', 'PHONE', 'REFERRAL', 'WALK_IN', 'OTHER'));
ALTER TABLE campaign ADD CONSTRAINT ck_campaign_goal_metric CHECK (goal_metric IN ('LEADS', 'QUALIFIED', 'WON'));
-- Un objectif est entier : un chiffre visé sans nombre, ou l'inverse, ne veut rien dire.
ALTER TABLE campaign ADD CONSTRAINT ck_campaign_goal CHECK
    ((goal_metric IS NULL AND goal_target IS NULL) OR (goal_metric IS NOT NULL AND goal_target >= 1));
