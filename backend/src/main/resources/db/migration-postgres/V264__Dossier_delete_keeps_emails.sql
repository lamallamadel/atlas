-- SF-17, règle d'Adel du 2026-12-29 : « supprission des dossiers ne supprime aucun mail de la boite
-- ni les messages ». Aucun écran n'efface un dossier pour de bon (il est archivé) ; ce déclencheur
-- protège les e-mails quand un dossier est effacé dans la base.
--
-- Avant l'effacement d'un dossier, chaque e-mail dont il est le premier dossier
-- (message.dossier_id) passe au plus ancien de ses autres dossiers encore présents, avec la
-- personne de ce dossier. Un e-mail qui n'a pas d'autre dossier empêche l'effacement : la colonne
-- message.dossier_id est obligatoire, la ligne ne peut pas rester sans dossier. Le rattachement à
-- un dossier effacé (message_dossier) part avec lui ; l'e-mail reste dans ses autres dossiers.
-- PostgreSQL seulement : H2 (tests et développement) n'efface jamais de dossier par l'application.

CREATE OR REPLACE FUNCTION dossier_delete_keeps_emails() RETURNS trigger AS $$
DECLARE
    mail RECORD;
    next_dossier BIGINT;
BEGIN
    FOR mail IN
        SELECT id FROM message
        WHERE org_id = OLD.org_id AND dossier_id = OLD.id AND mail_key IS NOT NULL
    LOOP
        SELECT md.dossier_id INTO next_dossier
        FROM message_dossier md
        JOIN dossier d ON d.id = md.dossier_id
        WHERE md.message_id = mail.id AND md.dossier_id <> OLD.id
        ORDER BY md.id
        LIMIT 1;
        IF next_dossier IS NULL THEN
            RAISE EXCEPTION 'DOSSIER_HAS_EMAILS: le dossier % est le seul dossier d''un e-mail (message %) ; il n''est pas effacé', OLD.id, mail.id
                USING ERRCODE = 'foreign_key_violation';
        END IF;
        UPDATE message m
        SET dossier_id = next_dossier,
            contact_id = (
                SELECT COALESCE(d.contact_id, (SELECT l.contact_id FROM lead l WHERE l.id = d.lead_id))
                FROM dossier d WHERE d.id = next_dossier)
        WHERE m.id = mail.id;
    END LOOP;
    RETURN OLD;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_dossier_delete_keeps_emails
    BEFORE DELETE ON dossier
    FOR EACH ROW
    EXECUTE FUNCTION dossier_delete_keeps_emails();
