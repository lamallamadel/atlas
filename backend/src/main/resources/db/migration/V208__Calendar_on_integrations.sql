-- L'agenda passe sur le socle des intégrations (SF-15, lot 1.4). Chaque connexion d'agenda est
-- recopiée dans integration_connection (produit CALENDAR, portée USER) ; les jetons sont recopiés
-- tels quels, déjà chiffrés avec la même clé. Les événements poussés et les plages occupées sont
-- rattachés à la nouvelle connexion par integration_connection_id. calendar_connection et
-- calendar_oauth_state ne sont plus lues ni écrites ; elles seront supprimées au lot 1.6.
-- L'ancienne table n'empêchait pas deux membres d'une agence de relier le même compte : seule la
-- plus ancienne connexion garde l'adresse comme identifiant de compte, les autres reçoivent un
-- identifiant fabriqué (l'adresse reste leur libellé), sinon la contrainte d'unicité ferait
-- échouer la migration.

INSERT INTO integration_connection (
    org_id, user_id, provider, product, scope_level, account_id, account_label,
    access_token_encrypted, refresh_token_encrypted, token_expires_at,
    status, status_since, last_sync_at, failure_count,
    created_at, updated_at, created_by, updated_by)
SELECT
    cc.org_id, cc.user_id, cc.provider, 'CALENDAR', 'USER',
    CASE
        WHEN cc.account_email IS NULL OR EXISTS (
            SELECT 1 FROM calendar_connection d
            WHERE d.org_id = cc.org_id AND d.provider = cc.provider
                AND d.account_email = cc.account_email AND d.id < cc.id)
        THEN CONCAT('agenda-', CAST(cc.id AS VARCHAR(20)))
        ELSE cc.account_email
    END,
    cc.account_email,
    cc.access_token_encrypted, cc.refresh_token_encrypted, cc.token_expires_at,
    CASE WHEN cc.status = 'RECONNECT' THEN 'A_RECONNECTER' ELSE 'CONNECTEE' END,
    cc.updated_at, cc.last_sync_at, 0,
    cc.created_at, cc.updated_at, cc.created_by, cc.updated_by
FROM calendar_connection cc;

ALTER TABLE calendar_event_link ADD COLUMN integration_connection_id BIGINT;
ALTER TABLE calendar_busy_block ADD COLUMN integration_connection_id BIGINT;

UPDATE calendar_event_link SET integration_connection_id = (
    SELECT ic.id
    FROM integration_connection ic
    JOIN calendar_connection cc
        ON cc.org_id = ic.org_id AND cc.user_id = ic.user_id AND cc.provider = ic.provider
    WHERE ic.product = 'CALENDAR' AND cc.id = calendar_event_link.connection_id);

UPDATE calendar_busy_block SET integration_connection_id = (
    SELECT ic.id
    FROM integration_connection ic
    JOIN calendar_connection cc
        ON cc.org_id = ic.org_id AND cc.user_id = ic.user_id AND cc.provider = ic.provider
    WHERE ic.product = 'CALENDAR' AND cc.id = calendar_busy_block.connection_id);

-- Les nouvelles lignes ne remplissent plus l'ancienne colonne.
ALTER TABLE calendar_event_link ALTER COLUMN connection_id DROP NOT NULL;
ALTER TABLE calendar_busy_block ALTER COLUMN connection_id DROP NOT NULL;

ALTER TABLE calendar_event_link ADD CONSTRAINT fk_calendar_event_link_integration
    FOREIGN KEY (integration_connection_id) REFERENCES integration_connection (id) ON DELETE CASCADE;
ALTER TABLE calendar_busy_block ADD CONSTRAINT fk_calendar_busy_block_integration
    FOREIGN KEY (integration_connection_id) REFERENCES integration_connection (id) ON DELETE CASCADE;
ALTER TABLE calendar_event_link ADD CONSTRAINT uk_calendar_event_link_integration
    UNIQUE (integration_connection_id, appointment_id);
CREATE INDEX idx_calendar_busy_block_integration ON calendar_busy_block (integration_connection_id);
