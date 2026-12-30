import { WhatsAppTemplateView } from '../services/whatsapp-template-api.service';
import { brokenPart, groupByName, preview, rejectionText, templateStatusBadge, toReadable, toSource } from './whatsapp-template-view';

const FIELDS = [
  { code: 'CLIENT_FIRST_NAME', label: 'Prénom du client', exampleFr: 'Yasmine', exampleAr: 'ياسمين' },
  { code: 'AGENT_NAME', label: 'Nom de l’agent', exampleFr: 'Karim', exampleAr: 'كريم' },
];

describe('modèles WhatsApp : textes', () => {
  it('passe du texte lisible au texte du serveur et revient', () => {
    const readable = 'Bonjour [Prénom du client], ici [Nom de l’agent].';
    const source = 'Bonjour {{CLIENT_FIRST_NAME}}, ici {{AGENT_NAME}}.';
    expect(toSource(readable, FIELDS)).toBe(source);
    expect(toReadable(source, FIELDS)).toBe(readable);
    expect(preview(source, FIELDS, 'fr')).toBe('Bonjour Yasmine, ici Karim.');
    expect(preview(source, FIELDS, 'ar')).toContain('ياسمين');
  });

  it('repère une étiquette abîmée ou inventée', () => {
    expect(brokenPart('Bonjour [Prénom du client] !', FIELDS)).toBeNull();
    expect(brokenPart('Bonjour [Prénom du cli', FIELDS)).toBe('[Prénom du cli');
    expect(brokenPart('Bonjour [Budget] !', FIELDS)).toBe('[Budget]');
  });

  it('range les langues d’un modèle sur une ligne et parle français', () => {
    const v = (id: number, name: string, language: 'fr' | 'ar') => ({ id, name, language, title: name }) as WhatsAppTemplateView;
    expect(groupByName([v(1, 'a', 'fr'), v(2, 'a', 'ar'), v(3, 'b', 'fr')]).map((g) => g.versions.length)).toEqual([2, 1]);
    expect(templateStatusBadge('PENDING').label).toBe('En attente de Meta');
    expect(templateStatusBadge('MISSING').label).toBe('À préparer');
    expect(rejectionText('PROMOTIONAL')).toContain('promotion');
    expect(rejectionText(null)).toContain('pas donné de raison');
  });
});
