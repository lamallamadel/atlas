import { APIRequestContext, Locator, Page, expect, test as base } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import * as fs from 'fs';
import * as path from 'path';
import { DEMO_ACCOUNTS, DemoAccount } from '../../src/app/pages/login/demo-accounts';

/**
 * Outils des parcours : connexion avec un compte de démo, appels API au nom de ce compte (pour
 * préparer des données et confirmer l'état après une action à l'écran), contrôle axe.
 */

export function compte(sub: string): DemoAccount {
  const account = DEMO_ACCOUNTS.find(a => a.sub === sub);
  if (!account) throw new Error(`Compte de démo inconnu : ${sub}`);
  return account;
}

const b64url = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64url');

/**
 * Agence neuve, hors démo (préfixe `DEMO-` = accès offert) : chaque exécution a la sienne, donc le
 * parcours se rejoue sans nettoyage. Sans ligne `organization`, elle est en essai depuis aujourd'hui.
 */
export function agenceNeuve(prefixe: string, roles: string[] = ['ADMIN']): DemoAccount {
  const orgId = `${prefixe}-${Date.now().toString(36).toUpperCase()}`;
  return { group: 'Parcours', label: orgId, sub: `${orgId.toLowerCase()}-admin`, name: `Admin ${orgId}`, roles, orgId, email: `${orgId.toLowerCase()}@parcours.test` } as DemoAccount;
}

/** Même jeton que le bouton « Comptes démo » de la page de connexion. */
export function jeton(account: DemoAccount): string {
  const now = Math.floor(Date.now() / 1000);
  return `mock-demo-${b64url({ alg: 'none', typ: 'JWT' })}.${b64url({
    sub: account.sub, name: account.name, preferred_username: account.sub, email: account.email,
    org_id: account.orgId, roles: account.roles, realm_access: { roles: account.roles }, iat: now, exp: now + 8 * 3600,
  })}.demo`;
}

/** Session ouverte avant le premier chargement : pas de visite guidée qui recouvre l'écran. */
export async function connecter(page: Page, qui: string | DemoAccount): Promise<DemoAccount> {
  const account = typeof qui === 'string' ? compte(qui) : qui;
  const token = jeton(account);
  await page.addInitScript(([t, org]) => {
    localStorage.setItem('auth_token', t);
    localStorage.setItem('auth_mode', 'manual');
    localStorage.setItem('org_id', org);
    // Utilisateur qui connaît l'outil : visites guidées déjà vues (elles se lancent seules sinon).
    const seen = { completed: false, skipped: true, completedAt: new Date().toISOString() };
    const tours = ['dossier-creation', 'dossier-detail', 'message-creation', 'workflow-status'];
    if (!localStorage.getItem('onboarding_tour_progress')) {
      localStorage.setItem('onboarding_tour_progress', JSON.stringify(Object.fromEntries(tours.map(id => [id, seen]))));
    }
    const guided = ['dashboard-welcome', 'pipeline-dossiers', 'messagerie-multicanal'];
    if (!localStorage.getItem('atlas_guided_tours_v2')) {
      localStorage.setItem('atlas_guided_tours_v2', JSON.stringify(Object.fromEntries(guided.map(id => [id, seen]))));
    }
  }, [token, account.orgId] as const);
  return account;
}

/** Client API au nom d'un compte de démo (préparation et vérification). */
export class Api {
  constructor(private readonly request: APIRequestContext, readonly account: DemoAccount) {}

  private headers(extra: Record<string, string> = {}) {
    return { Authorization: `Bearer ${jeton(this.account)}`, 'X-Org-Id': this.account.orgId, ...extra };
  }

  async get<T = any>(path: string): Promise<T> {
    const r = await this.request.get(path, { headers: this.headers() });
    expect(r.status(), `GET ${path} : ${await r.text()}`).toBeLessThan(300);
    return r.json();
  }

  async send<T = any>(method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', path: string, data?: unknown, expected = 300): Promise<T> {
    const r = await this.request.fetch(path, { method, headers: this.headers(), data });
    expect(r.status(), `${method} ${path} : ${await r.text()}`).toBeLessThan(expected);
    const text = await r.text();
    return (text ? JSON.parse(text) : null) as T;
  }

  /** Réponse brute, pour vérifier un refus. */
  raw(method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE', path: string, data?: unknown) {
    return this.request.fetch(path, { method, headers: this.headers(), data });
  }

  /** Annonce en ligne de l'agence (création, trois photos, publication), propre au parcours. */
  async annoncePubliee(titre: string, extra: Record<string, unknown> = {}): Promise<{ id: number; title: string }> {
    const annonce = await this.send<{ id: number; title: string }>('POST', '/api/v1/annonces', {
      title: titre, category: 'APARTMENT', type: 'SALE', city: 'Tanger', address: 'Malabata, Tanger',
      price: 1_150_000, currency: 'MAD', surface: 82,
      description: 'Trois pièces lumineux à Malabata, vue mer, cuisine équipée, deux chambres, parking et ascenseur.',
      ...extra,
    });
    const form = new FormData();
    for (const f of ['salon.jpg', 'cuisine.jpg', 'chambre.jpg']) {
      form.append('files', new Blob([fs.readFileSync(path.join(__dirname, 'fixtures', f))], { type: 'image/jpeg' }), f);
    }
    const r = await this.request.post(`/api/v1/annonces/${annonce.id}/media`, { headers: this.headers(), multipart: form });
    expect(r.status(), `photos : ${await r.text()}`).toBeLessThan(300);
    await this.send('POST', `/api/v1/annonces/${annonce.id}/transitions`, { transitionCode: 'ANN_T_PUBLISH' });
    return annonce;
  }

  /** Nouveau lead, propre au parcours : un nom unique pour le retrouver à l'écran. */
  async nouveauLead(prefixe: string, extra: Record<string, unknown> = {}): Promise<{ id: number; leadName: string }> {
    const leadName = `${prefixe} ${Date.now().toString(36).toUpperCase()}`;
    const phone = '+2126' + String(Date.now()).slice(-8);
    return this.send('POST', '/api/v1/dossiers', {
      leadName, leadPhone: phone, leadSource: 'WEBSITE', caseType: 'CRM_LEAD_BUY', ...extra,
    });
  }
}

/**
 * Allume l'IA de l'agence du compte (annexe acceptée par son administrateur) : elle est coupée par
 * défaut, et sans cela rien ne part vers le modèle.
 */
export async function allumerIa(apiPour: (qui: DemoAccount) => Api, compte: DemoAccount, files = false): Promise<void> {
  const admin = { ...compte, sub: `${compte.orgId.toLowerCase()}-admin-ia`, roles: ['ADMIN'] } as DemoAccount;
  await apiPour(admin).send('PUT', '/api/v1/integrations/llm/agency/settings', {
    generative: true, region: 'STANDARD', files, fieldsOff: [], acceptAnnex: true,
  });
}

/**
 * Première heure ouvrée libre dans l'agenda du compte (lundi au samedi, 9 h à 18 h), à partir
 * d'après-demain : un parcours rejoué ne retombe pas sur le rendez-vous du passage précédent.
 */
export async function creneauLibre(api: Api): Promise<{ jour: string; heure: string }> {
  const iso = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 10);
  const jourA = (n: number) => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() + n); return d; };
  const lignes = await api.get<{ userId?: string; startTime: string; endTime: string }[]>(
    `/api/v1/agenda?from=${iso(jourA(2))}T00:00:00&to=${iso(jourA(30))}T00:00:00`);
  const pris = lignes.filter(l => l.userId === api.account.sub);
  for (let n = 2; n < 30; n++) {
    if (jourA(n).getDay() === 0) continue;
    const jour = iso(jourA(n));
    for (let h = 9; h < 18; h++) {
      const heure = `${String(h).padStart(2, '0')}:00`;
      const [debut, fin] = [`${jour}T${heure}:00`, `${jour}T${String(h + 1).padStart(2, '0')}:00:00`];
      if (!pris.some(l => l.startTime < fin && l.endTime > debut)) return { jour, heure };
    }
  }
  throw new Error('Aucune heure libre dans les 30 prochains jours');
}

/** Étape en cours d'un dossier, dans la ligne des étapes de l'en-tête (région « Statut »). */
export function etapeEnCours(zone: Page): Locator {
  return zone.getByRole('list', { name: 'Étapes du dossier' }).locator('[aria-current="step"]');
}

/**
 * Code de confirmation envoyé au propriétaire : sans fournisseur SMS/WhatsApp, le backend des
 * parcours l'écrit dans son journal (atlas.owner.otp.log-codes) ; PARCOURS_BACKEND_LOG en donne le
 * chemin. On attend un code apparu après la marque donnée (taille du journal avant la demande).
 */
export function journalBackend(): string {
  const file = process.env.PARCOURS_BACKEND_LOG;
  if (!file) throw new Error('PARCOURS_BACKEND_LOG : chemin du journal du backend des parcours');
  return file;
}

export function tailleJournal(): number {
  return fs.statSync(journalBackend()).size;
}

export async function codeOtp(depuis: number): Promise<string> {
  let code: string | undefined;
  await expect.poll(() => {
    const buffer = fs.readFileSync(journalBackend());
    const texte = buffer.subarray(depuis).toString('utf8');
    const codes = [...texte.matchAll(/OTP pour .* : (\d{4,8})/g)];
    code = codes.at(-1)?.[1];
    return code;
  }, { message: 'code OTP dans le journal du backend' }).toBeTruthy();
  return code!;
}

/** Aucune violation axe (WCAG 2.1 AA) dans la zone donnée, sinon la liste dans le message d'échec. */
export async function sansViolationAxe(page: Page, zone?: string): Promise<void> {
  if (zone) await expect(page.locator(zone).first()).toBeVisible();
  // Même écran en clair puis en sombre (classe `dark-theme` posée par ThemeService), transitions
  // coupées pour qu'axe lise les couleurs finales.
  const sombreAuDepart = await page.evaluate(() => document.body.classList.contains('dark-theme'));
  const style = await page.addStyleTag({ content: '*, *::before, *::after { transition: none !important; animation: none !important; }' });
  // Le fondu d'arrivée sur une page est joué par Angular (Web Animations) : le style ci-dessus ne
  // l'arrête pas, et axe mesurerait un texte encore à moitié transparent.
  await page.evaluate(() => document.getAnimations().forEach(a => {
    if (a.effect?.getComputedTiming().endTime !== Infinity) a.finish();
  }));
  try {
    for (const sombre of [false, true]) {
      await page.evaluate(d => document.body.classList.toggle('dark-theme', d), sombre);
      let builder = new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']);
      if (zone) builder = builder.include(zone);
      const { violations } = await builder.analyze();
      const resume = violations.map(v => `${v.id} (${v.impact}) : ${v.nodes.slice(0, 3).map(n => n.target.join(' ')).join(' | ')}`);
      expect(resume, `violations axe (thème ${sombre ? 'sombre' : 'clair'})`).toEqual([]);
    }
  } finally {
    await page.evaluate(d => document.body.classList.toggle('dark-theme', d), sombreAuDepart);
    await style.evaluate(n => n.remove());
  }
}

/** `test` avec un client API pour un compte donné : `const api = await apiPour('demo-…')`. */
export const test = base.extend<{ apiPour: (qui: string | DemoAccount) => Api }>({
  apiPour: async ({ request }, use) => {
    await use((qui: string | DemoAccount) => new Api(request, typeof qui === 'string' ? compte(qui) : qui));
  },
});

/**
 * Choisit une option d'un groupe de boutons radio du design system : le bouton natif est masqué
 * visuellement, on clique donc son libellé comme le ferait l'utilisateur.
 */
export async function choisir(page: Page | Locator, groupe: string, option: string, exact = true): Promise<void> {
  // ds-radio-group (radiogroup) ou fieldset natif + légende (group).
  const zone = page.getByRole('radiogroup', { name: groupe }).or(page.getByRole('group', { name: groupe }));
  const radio = zone.getByRole('radio', { name: option, exact });
  await radio.locator('xpath=ancestor::label[1]').click();
  await expect(radio).toBeChecked();
}

export { expect };

/** Coche une case comme un utilisateur : par son libellé (la vraie case est invisible à l’écran). */
export async function cocher(page: Page, libelle: RegExp): Promise<void> {
  await page.locator('label').filter({ hasText: libelle }).click({ position: { x: 10, y: 12 } });
  await expect(page.getByRole('checkbox', { name: libelle })).toBeChecked();
}

/**
 * Dépose une carte du tableau sur une colonne, à la souris, par sa poignée. Si la colonne est hors
 * de vue, la carte est tenue près du bord du tableau jusqu'à ce qu'il ait défilé jusqu'à elle.
 */
export async function deposer(page: Page, carte: Locator, colonne: Locator): Promise<void> {
  const centre = async (zone: Locator) => {
    const b = (await zone.boundingBox())!;
    return { ...b, x: b.x + b.width / 2, y: b.y + b.height / 2, left: b.x, top: b.y };
  };
  const depart = await centre(carte.getByTitle('Glisser pour déplacer'));
  await page.mouse.move(depart.x, depart.y);
  await page.mouse.down();
  await page.mouse.move(depart.x + 16, depart.y + 8, { steps: 4 });

  const tableau = await centre(page.getByRole('region', { name: 'Tableau des dossiers' }));
  const droite = tableau.left + tableau.width;
  let cible = await centre(colonne);
  if (cible.x < tableau.left + 40 || cible.x > droite - 40) {
    await page.mouse.move(cible.x > tableau.x ? droite - 12 : tableau.left + 12, depart.y, { steps: 12 });
    // Seule la position de côté compte : une colonne peut dépasser le bas de la fenêtre.
    await expect.poll(async () => {
      const b = (await colonne.boundingBox())!;
      return b.x >= tableau.left && b.x + b.width <= droite;
    }, { message: 'la colonne visée défile jusque dans le tableau' }).toBe(true);
    // Quitter le bord arrête le défilement ; la colonne est relue une fois immobile.
    cible = await centre(colonne);
    await page.mouse.move(cible.x, depart.y, { steps: 6 });
    cible = await centre(colonne);
  }
  await page.mouse.move(cible.x, cible.top + Math.min(60, cible.height / 2), { steps: 12 });
  await page.mouse.up();
}
