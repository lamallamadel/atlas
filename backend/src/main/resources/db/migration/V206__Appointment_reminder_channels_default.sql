-- V134 a posé une valeur par défaut que H2 enregistre comme un texte JSON et non comme une liste :
-- un rendez-vous inséré sans cette colonne (données de démonstration) ne pouvait plus être lu.
-- Sans valeur, l'envoi des rappels prend déjà les mêmes canaux (AppointmentReminderScheduler).
ALTER TABLE appointment ALTER COLUMN reminder_channels DROP DEFAULT;
