-- Atlas Meeting (SF-32, lot 6) : réunion chaque semaine et envoi vers Google ou Outlook.

-- Première réunion de la série ; nul pour une réunion seule. Chaque occurrence se modifie seule.
ALTER TABLE meeting ADD COLUMN series_id BIGINT;
ALTER TABLE meeting ADD CONSTRAINT fk_meeting_series
    FOREIGN KEY (org_id, series_id) REFERENCES meeting (org_id, id);

-- Un événement poussé vient d'un rendez-vous ou d'une réunion, jamais des deux.
ALTER TABLE calendar_event_link ALTER COLUMN appointment_id DROP NOT NULL;
ALTER TABLE calendar_event_link ADD COLUMN meeting_id BIGINT;
ALTER TABLE calendar_event_link ADD CONSTRAINT fk_calendar_event_link_meeting
    FOREIGN KEY (org_id, meeting_id) REFERENCES meeting (org_id, id) ON DELETE CASCADE;
ALTER TABLE calendar_event_link ADD CONSTRAINT uk_calendar_event_link_meeting
    UNIQUE (integration_connection_id, meeting_id);
ALTER TABLE calendar_event_link ADD CONSTRAINT ck_calendar_event_link_source CHECK (
    (appointment_id IS NOT NULL AND meeting_id IS NULL)
    OR (appointment_id IS NULL AND meeting_id IS NOT NULL));
