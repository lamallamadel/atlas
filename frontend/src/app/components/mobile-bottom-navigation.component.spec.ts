import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { MobileBottomNavigationComponent } from './mobile-bottom-navigation.component';

describe('MobileBottomNavigationComponent', () => {
  function setup() {
    TestBed.configureTestingModule({ imports: [MobileBottomNavigationComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(MobileBottomNavigationComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('reprend les libellés du menu : Accueil, Dossiers, Annonces, Plus', () => {
    const el: HTMLElement = setup().nativeElement;
    const labels = Array.from(el.querySelectorAll('.nav-label')).map((n) => n.textContent?.trim());
    expect(labels).toEqual(['Accueil', 'Dossiers', 'Annonces', 'Plus']);
  });

  it('« Plus » ouvre le menu au lieu de changer de page', () => {
    const fixture = setup();
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate');
    let opened = 0;
    fixture.componentInstance.openMenu.subscribe(() => opened++);
    const buttons = fixture.nativeElement.querySelectorAll('button.nav-item') as NodeListOf<HTMLButtonElement>;
    buttons[3].click();
    expect(opened).toBe(1);
    expect(navigate).not.toHaveBeenCalled();
    expect(buttons[3].getAttribute('aria-haspopup')).toBe('true');
  });

  it("les autres boutons mènent à leur page de l'espace Pro", () => {
    const fixture = setup();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    (fixture.nativeElement.querySelectorAll('button.nav-item')[1] as HTMLButtonElement).click();
    expect(navigate).toHaveBeenCalledWith(['/pro/dossiers']);
  });
});
