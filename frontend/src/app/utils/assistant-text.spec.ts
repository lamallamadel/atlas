import { assistantHtml, assistantPageOf } from './assistant-text';

describe('assistantHtml', () => {
  it('rend un lien vers une page Atlas', () => {
    expect(assistantHtml('Voir [Ahmed Alami](/pro/dossiers/12).')).toBe('<p>Voir <a href="/pro/dossiers/12">Ahmed Alami</a>.</p>');
  });

  it('laisse en texte un lien vers un autre site', () => {
    const html = assistantHtml('[clic](https://evil.example/x)');
    expect(html).not.toContain('<a');
    expect(html).toContain('[clic](https://evil.example/x)');
  });

  it('échappe le HTML venu des données', () => {
    const html = assistantHtml('Nom : <img src=x onerror=alert(1)>');
    expect(html).not.toContain('<img');
    expect(html).toContain('&lt;img');
  });

  it('refuse un lien javascript déguisé en page Atlas', () => {
    expect(assistantHtml('[x](/pro/"onmouseover=alert(1))')).not.toContain('onmouseover="');
  });

  it('rend gras et listes à puces', () => {
    expect(assistantHtml('**3 dossiers** :\n- A\n- B')).toBe('<p><strong>3 dossiers</strong> :</p><ul><li>A</li><li>B</li></ul>');
  });
});

describe('assistantPageOf', () => {
  it('reconnaît un dossier et une annonce', () => {
    expect(assistantPageOf('/pro/dossiers/12?onglet=suivi')).toEqual({ type: 'dossier', id: 12 });
    expect(assistantPageOf('/pro/annonces/7')).toEqual({ type: 'annonce', id: 7 });
  });

  it('ignore les autres pages', () => {
    expect(assistantPageOf('/pro/dossiers')).toBeNull();
    expect(assistantPageOf('/pro/annonces/nouvelle')).toBeNull();
  });
});
