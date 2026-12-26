import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { TemplateEditorComponent } from './template-editor.component';
import { WhatsAppTemplateApiService } from '../../../services/whatsapp-template-api.service';

describe('Modèle WhatsApp — variables', () => {
  function setup() {
    TestBed.configureTestingModule({
      imports: [TemplateEditorComponent],
      providers: [
        provideRouter([]),
        { provide: WhatsAppTemplateApiService, useValue: { getTemplateById: vi.fn(() => of({})), createTemplate: vi.fn(), updateTemplate: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({}), url: [{ path: 'new' }] } } },
      ],
    });
    const fixture = TestBed.createComponent(TemplateEditorComponent);
    fixture.detectChanges();
    return { fixture, c: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('reorders variables and keeps their {{n}} positions in order', () => {
    const { fixture, c, el } = setup();
    c.addVariable({ variableName: 'prenom' });
    c.addVariable({ variableName: 'date_visite' });
    c.addVariable({ variableName: 'agence' });
    fixture.detectChanges();
    const names = () => c.variables.controls.map((v) => `${v.get('position')!.value}:${v.get('variableName')!.value}`);
    expect(names()).toEqual(['1:prenom', '2:date_visite', '3:agence']);

    const down = Array.from(el.querySelectorAll('button')).find((b) => b.getAttribute('aria-label') === 'Descendre la variable 1') as HTMLButtonElement;
    down.click();
    fixture.detectChanges();
    expect(names()).toEqual(['1:date_visite', '2:prenom', '3:agence']);
    c.moveVariable(2, -1);
    expect(names()).toEqual(['1:date_visite', '2:agence', '3:prenom']);
    c.removeVariable(0);
    expect(names()).toEqual(['1:agence', '2:prenom']);
    expect(el.textContent).toContain('{{1}}');
  });

  it('garde les exemples de variables exigés par Meta, sauf si leur nombre change', () => {
    const { c } = setup();
    const api = TestBed.inject(WhatsAppTemplateApiService) as unknown as Record<string, ReturnType<typeof vi.fn>>;
    const example = { body_text: [['Yasmine', 'Agence']] };
    api['getTemplateById'].mockReturnValue(of({
      name: 'rappel', language: 'fr', category: 'UTILITY', description: 'x',
      components: [{ type: 'BODY', text: 'Bonjour {{1}}, {{2}} vous attend.', example }],
    }));
    api['updateTemplate'].mockReturnValue(of({}));
    c.templateId = 4;
    c.isEditMode = true;
    c.loadTemplate();
    c.templateForm.patchValue({ bodyText: 'Bonsoir {{1}}, {{2}} vous attend.' });
    c.saveTemplate();
    expect(api['updateTemplate'].mock.lastCall![1].components[0].example).toEqual(example);
    c.templateForm.patchValue({ bodyText: 'Bonsoir {{1}}.' });
    c.saveTemplate();
    expect(api['updateTemplate'].mock.lastCall![1].components[0].example).toBeUndefined();
  });
});
