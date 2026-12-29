-- SF-16 Agenda Google et Outlook : rendez-vous à distance, invitation du client, retour des
-- modifications faites dans l'agenda, choix de l'agenda où écrire.

-- Rendez-vous « À distance » : Google Meet ou Microsoft Teams créé avec l'événement (EX-AGD-006).
ALTER TABLE appointment ADD COLUMN remote BOOLEAN DEFAULT FALSE NOT NULL;

-- Lien de visioconférence : donné par Google ou Microsoft, ou tapé par l'agent.
ALTER TABLE appointment ADD COLUMN meeting_url VARCHAR(1024);

-- L'agenda relié n'a pas pu créer de lien (compte Outlook personnel : pas de Teams).
ALTER TABLE appointment ADD COLUMN meeting_link_unavailable BOOLEAN DEFAULT FALSE NOT NULL;

-- « Inviter le client », coché par l'agent pour ce rendez-vous (EX-AGD-007, R-AGD-04).
ALTER TABLE appointment ADD COLUMN invite_client BOOLEAN DEFAULT FALSE NOT NULL;

-- Événement supprimé dans l'agenda : le rendez-vous Atlas reste, « À confirmer » (EX-AGD-009).
-- Vidé quand l'agent le garde ou le modifie dans Atlas.
ALTER TABLE appointment ADD COLUMN calendar_removed_at TIMESTAMP WITH TIME ZONE;

-- Version de l'événement envoyée par l'éditeur (etag Google, changeKey Microsoft) : une autre
-- valeur à la synchronisation suivante veut dire « modifié dans l'agenda » (EX-AGD-008).
ALTER TABLE calendar_event_link ADD COLUMN external_etag VARCHAR(255);

-- Où l'application écrit pour ce compte (agenda choisi, EX-AGD-010). Nul : l'agenda principal.
ALTER TABLE integration_connection ADD COLUMN target_id VARCHAR(1024);
ALTER TABLE integration_connection ADD COLUMN target_label VARCHAR(255);
