import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AssistantWhatsAppCardComponent } from './assistant-whatsapp-card.component';
import { AssistantApiService, AssistantWhatsAppStatus } from '../../services/assistant-api.service';

const ready: AssistantWhatsAppStatus = {
  agencyReady: true, agencyNumber: '+212 5 22 00 00 00', linked: false, phone: null,
  codePending: false, templateStatus: null, canPrepareTemplate: false,
};

describe('AssistantWhatsAppCardComponent', () => {
  let fixture: ComponentFixture<AssistantWhatsAppCardComponent>;
  let api: Record<string, ReturnType<typeof vi.fn>>;
  const el = () => fixture.nativeElement as HTMLElement;

  async function render(status: AssistantWhatsAppStatus): Promise<void> {
    api['whatsapp'].mockReturnValue(of(status));
    await TestBed.configureTestingModule({
      imports: [AssistantWhatsAppCardComponent],
      providers: [provideRouter([]), { provide: AssistantApiService, useValue: api }],
    }).compileComponents();
    fixture = TestBed.createComponent(AssistantWhatsAppCardComponent);
    fixture.detectChanges();
  }

  beforeEach(() => {
    vi.useFakeTimers();
    api = {
      whatsapp: vi.fn(),
      linkWhatsapp: vi.fn().mockReturnValue(of({ code: '482913', expiresAt: '', agencyNumber: '+212 5 22 00 00 00', link: 'https://wa.me/212522000000?text=ATLAS%20482913' })),
      unlinkWhatsapp: vi.fn().mockReturnValue(of(undefined)),
      prepareWhatsappTemplate: vi.fn().mockReturnValue(of({ ...ready, canPrepareTemplate: true, templateStatus: 'DRAFT' })),
    };
  });
  afterEach(() => vi.useRealTimers());

  it('sans le WhatsApp de l’agence, il le dit et ne propose rien', async () => {
    await render({ ...ready, agencyReady: false });
    expect(el().textContent).toContain('n’est pas encore branché');
    expect(el().querySelector('button')).toBeNull();
  });

  it('affiche le code à envoyer, puis voit le numéro relié et le dit à la page', async () => {
    await render(ready);
    const linked: boolean[] = [];
    fixture.componentInstance.linkedChange.subscribe((v) => linked.push(v));
    (el().querySelector('button') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().querySelector('[aria-label="Message à envoyer"]')?.textContent).toContain('ATLAS 482913');
    expect(el().querySelector<HTMLAnchorElement>('a[href^="https://wa.me/"]')).not.toBeNull();

    api['whatsapp'].mockReturnValue(of({ ...ready, linked: true, phone: '+212 ••• •• 56 78' }));
    vi.advanceTimersByTime(3000);
    fixture.detectChanges();
    expect(el().textContent).toContain('Relié : +212 ••• •• 56 78');
    expect(linked.at(-1)).toBe(true);
  });

  it('l’administrateur prépare le modèle, puis est envoyé vers ses modèles', async () => {
    await render({ ...ready, canPrepareTemplate: true });
    expect(el().textContent).toContain('pas encore préparé');
    const prep = Array.from(el().querySelectorAll('button')).find((b) => b.textContent?.includes('Préparer le modèle'))!;
    prep.click();
    fixture.detectChanges();
    expect(el().textContent).toContain('en brouillon, à envoyer à Meta');
    expect(el().querySelector<HTMLAnchorElement>('a[href="/pro/parametres/modeles-whatsapp"]')).not.toBeNull();
  });
});
