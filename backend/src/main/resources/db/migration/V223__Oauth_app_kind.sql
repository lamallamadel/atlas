-- SF-29 (connexion MCP) : une connexion d'assistant (Claude, Claude Code, ChatGPT) est une
-- application de l'agence d'un autre genre : client public, sans secret ni mode « toute l'agence ».
ALTER TABLE oauth_app ADD COLUMN kind VARCHAR(16) DEFAULT 'SERVER' NOT NULL;
ALTER TABLE oauth_app ADD COLUMN assistant VARCHAR(20);
