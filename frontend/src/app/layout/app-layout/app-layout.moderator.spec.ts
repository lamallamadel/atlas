import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { AppLayoutComponent } from './app-layout.component';
import { AuthService } from '../../services/auth.service';

/** SF-26 : le modérateur n'est membre d'aucune agence ; les routes d'agence lui répondraient 403. */
describe('AppLayoutComponent, compte modérateur', () => {
  it('n’appelle aucune route d’agence et ne montre que la plateforme', () => {
    vi.useFakeTimers();
    try {
      TestBed.configureTestingModule({
        imports: [AppLayoutComponent, BrowserAnimationsModule],
        providers: [
          provideHttpClient(),
          provideHttpClientTesting(),
          provideRouter([]),
          { provide: AuthService, useValue: { hasRole: (r: string) => r === 'MODERATOR', isAuthenticated: () => true, getToken: () => 'x.e30.x', getUserId: () => 'mod-1', logout: vi.fn() } },
        ],
      });
      const fixture = TestBed.createComponent(AppLayoutComponent);
      fixture.detectChanges();
      vi.advanceTimersByTime(100);

      const http = TestBed.inject(HttpTestingController);
      const called = http.match(() => true).map((r) => r.request.url).filter((u) => !u.includes('ping'));
      expect(called).toEqual([]);

      const el: HTMLElement = fixture.nativeElement;
      expect(Array.from(el.querySelectorAll('a[data-nav]')).map((a) => a.getAttribute('data-nav'))).toEqual(['a-traiter', 'moderation', 'signalements', 'mcp-ia']);
      expect(el.querySelector('app-global-search-bar')).toBeNull();
      expect(el.querySelector('app-mobile-bottom-navigation')).toBeNull();
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });
});
