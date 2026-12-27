-- Tables en double ou jamais utilisées (défaut n° 7 de la cartographie de la base).

-- 1. Préférences : une seule ligne par membre et par agence.
ALTER TABLE user_preferences ADD COLUMN preferences ${json_type};

UPDATE user_preferences SET preferences = (
    SELECT v.preferences FROM user_preferences_v2 v WHERE v.user_id = user_preferences.user_id)
WHERE EXISTS (SELECT 1 FROM user_preferences_v2 v WHERE v.user_id = user_preferences.user_id);

-- L'ancienne table n'avait pas d'agence : celle du profil sert aux membres sans autre ligne.
INSERT INTO user_preferences (user_id, org_id, preferences, created_at, updated_at)
SELECT v.user_id, p.org_id, v.preferences, v.created_at, v.updated_at
FROM user_preferences_v2 v
JOIN user_profile p ON p.user_id = v.user_id
WHERE NOT EXISTS (
    SELECT 1 FROM user_preferences u WHERE u.user_id = p.user_id AND u.org_id = p.org_id);

DROP TABLE user_preferences_v2;

-- 2. Agenda : repris par integration_connection en V208.
ALTER TABLE calendar_event_link DROP CONSTRAINT uk_calendar_event_link;
DROP TABLE calendar_connection CASCADE;
ALTER TABLE calendar_event_link DROP COLUMN connection_id;
ALTER TABLE calendar_busy_block DROP COLUMN connection_id;
DROP TABLE calendar_oauth_state;

-- 3. Règles de workflow jamais écrites : les règles vivent dans workflow_definition.
DROP TABLE scheduled_workflow_action;
DROP TABLE workflow_transition_rule;
DROP TABLE workflow_state;

-- 4. Jamais lues ni écrites : comptes dans Keycloak, abonnement dans agency_subscription.
DROP TABLE app_user;
DROP TABLE stripe_subscription;
DROP TABLE region_health;
DROP TABLE failover_event;
DROP TABLE replication_conflict;
