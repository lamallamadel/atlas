import { routeFadeSlideAnimation } from './route-animations';

interface Query { selector: string; animation: unknown }

function queries(node: unknown): Query[] {
  if (!node || typeof node !== 'object') return [];
  const own = 'selector' in node ? [node as Query] : [];
  return [...own, ...Object.values(node).flatMap(queries)];
}

describe('routeFadeSlideAnimation', () => {
  const all = queries(routeFadeSlideAnimation);

  it('vise la page, jamais les blocs insérés à l’intérieur', () => {
    const host = document.createElement('div');
    host.innerHTML = '<router-outlet></router-outlet><main class="on"><p class="on"></p></main>';
    expect(all.length).toBe(3);
    for (const { selector } of all) {
      // Angular remplace :enter et :leave par une classe ; un sélecteur invalide lèverait ici.
      const found = host.querySelectorAll(selector.replace(/:enter|:leave/g, '.on'));
      expect([...found].map(e => e.tagName)).toEqual(['MAIN']);
    }
  });

  it('laisse la page qui entre dans le flux', () => {
    const entering = all.filter(q => q.selector.includes(':enter'));
    expect(entering.length).toBe(1);
    expect(JSON.stringify(entering)).not.toContain('absolute');
  });
});
