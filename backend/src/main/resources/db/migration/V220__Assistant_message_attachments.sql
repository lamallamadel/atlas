-- Atlas IA, étape 5b : noms, types et tailles des pièces jointes d'une question. Les fichiers
-- eux-mêmes ne sont jamais gardés : ils ne servent qu'à la réponse.
ALTER TABLE assistant_message ADD COLUMN attachments VARCHAR(2000);
