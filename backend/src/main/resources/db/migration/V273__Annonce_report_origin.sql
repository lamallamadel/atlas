-- SF-33, EX-AGT-114 : origine du signalement d'une annonce.
-- LISTING : depuis la fiche de l'annonce (tous les signalements existants).
-- ASSISTANT : depuis la fenêtre de l'assistant du portail. Rien de la conversation n'est gardé :
-- seule l'origine suit le signalement jusqu'à la file du modérateur.
ALTER TABLE annonce_report ADD COLUMN origin VARCHAR(20) DEFAULT 'LISTING' NOT NULL;
ALTER TABLE annonce_report ADD CONSTRAINT ck_annonce_report_origin CHECK (origin IN
    ('LISTING', 'ASSISTANT'));
