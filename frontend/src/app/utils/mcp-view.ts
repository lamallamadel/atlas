import type { McpAssistant } from '../services/mcp-connections.service';

export const MCP_ASSISTANTS: ReadonlyArray<{ value: McpAssistant; label: string; description: string }> = [
  { value: 'CLAUDE', label: 'Claude', description: 'Claude sur le web, l’ordinateur et le téléphone.' },
  { value: 'CHATGPT', label: 'ChatGPT', description: 'Demande le mode développeur de ChatGPT.' },
  { value: 'CLAUDE_CODE', label: 'Claude Code', description: 'L’outil en ligne de commande, pour les profils techniques.' },
];

export function mcpAssistantLabel(value: McpAssistant): string {
  return MCP_ASSISTANTS.find((a) => a.value === value)?.label ?? value;
}

/** Étapes à suivre dans chaque assistant ; l'adresse et l'identifiant sont affichés au-dessus. */
export const MCP_STEPS: Readonly<Record<McpAssistant, readonly string[]>> = {
  CLAUDE: [
    'Dans Claude, ouvrez Paramètres, puis Connecteurs, et choisissez « Ajouter un connecteur personnalisé ».',
    'Collez l’adresse du serveur. Dans les paramètres avancés, collez l’identifiant client et laissez le secret vide.',
    'Ajoutez le connecteur, cliquez sur « Connecter », puis identifiez-vous avec votre compte Atlas et acceptez les accès.',
  ],
  CHATGPT: [
    'Dans ChatGPT, activez le mode développeur dans les paramètres des applications, puis créez une application.',
    'Collez l’adresse du serveur, choisissez l’authentification OAuth, puis collez l’identifiant client et laissez le secret vide.',
    'Connectez l’application, identifiez-vous avec votre compte Atlas et acceptez les accès.',
  ],
  CLAUDE_CODE: [
    'Dans un terminal, lancez la commande ci-dessous.',
    'Ouvrez Claude Code, tapez /mcp, choisissez « atlas », puis « Authenticate ».',
    'Identifiez-vous avec votre compte Atlas et acceptez les accès.',
  ],
};

export function claudeCodeCommand(serverUrl: string, clientId: string): string {
  return `claude mcp add --transport http --client-id ${clientId} atlas ${serverUrl}`;
}

const ERROR_MESSAGES: Record<string, string> = {
  MCP_CONNECTION_EXISTS: 'Cet assistant est déjà connecté à votre agence.',
  MCP_REDIRECT_URI: 'Collez l’adresse de retour affichée par ChatGPT : elle commence par https://chatgpt.com/connector.',
  MCP_TRANSFER_REQUIRED: 'Acceptez l’envoi des données à l’éditeur de l’assistant.',
  SUBSCRIPTION_READ_ONLY: 'Votre agence est en lecture seule : réglez l’abonnement pour connecter un assistant.',
};

/** Code de l'erreur serveur traduit ; inconnu → message générique. */
export function mcpErrorMessage(err: unknown, fallback: string): string {
  const body = JSON.stringify((err as { error?: unknown })?.error ?? '');
  const code = Object.keys(ERROR_MESSAGES).find((k) => body.includes(k));
  return code ? ERROR_MESSAGES[code] : fallback;
}
