import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { WriteActionDirective } from './write-action.directive';
import { AgencyAccessService, readOnlyReason } from '../services/agency-access.service';
import { BillingApiService, BillingStatus } from '../services/billing-api.service';
import { AuthService } from '../services/auth.service';
import { provideRouter } from '@angular/router';
import { SubscriptionBannerComponent } from '../components/subscription-banner.component';
import { DsButtonComponent } from '../design-system/primitives/ds-button/ds-button.component';

@Component({
  standalone: true,
  imports: [WriteActionDirective, DsButtonComponent],
  template: `
    <button id="native" appWriteAction (click)="clicks = clicks + 1">Nouveau dossier</button>
    <ds-button id="ds" appWriteAction (dsClick)="dsClicks = dsClicks + 1">Nouvelle annonce</ds-button>
    <button id="free" (click)="free = free + 1">Filtrer</button>
  `,
})
class HostComponent {
  clicks = 0;
  dsClicks = 0;
  free = 0;
}

function status(state: BillingStatus['state']): BillingStatus {
  return { state, coveredUntil: null, readOnlyFrom: null, cancelAtPeriodEnd: false, hasPlan: true };
}

function setup(state: BillingStatus['state'], roles: string[]) {
  TestBed.configureTestingModule({ imports: [HostComponent] });
  TestBed.inject(AgencyAccessService).set(status(state), { hasRole: (r: string) => roles.includes(r) });
  const fixture = TestBed.createComponent(HostComponent);
  fixture.detectChanges();
  return fixture;
}

describe('WriteActionDirective', () => {
  it('blocks write actions of a read-only agency before anything is sent, and says why', () => {
    const fixture = setup('READ_ONLY', ['AGENT']);
    const el: HTMLElement = fixture.nativeElement;
    const native = el.querySelector('#native') as HTMLButtonElement;
    const dsInner = el.querySelector('#ds button') as HTMLButtonElement;

    native.click();
    dsInner.click();
    (el.querySelector('#free') as HTMLButtonElement).click();

    expect(fixture.componentInstance.clicks).toBe(0);
    expect(fixture.componentInstance.dsClicks).toBe(0);
    expect(fixture.componentInstance.free).toBe(1);
    expect(native.getAttribute('aria-disabled')).toBe('true');
    expect(dsInner.getAttribute('aria-disabled')).toBe('true');
    expect(native.title).toContain('lecture seule');
    expect(native.title).toContain('administrateur');
    // Le bouton reste atteignable au clavier pour que la raison soit lue.
    expect(native.disabled).toBe(false);
  });

  it('leaves write actions alone when the agency can write', () => {
    const fixture = setup('ACTIVE', ['AGENT']);
    const native = fixture.nativeElement.querySelector('#native') as HTMLButtonElement;
    native.click();
    expect(fixture.componentInstance.clicks).toBe(1);
    expect(native.hasAttribute('aria-disabled')).toBe(false);
    expect(native.title).toBe('');
  });

  it('follows a refusal from the server without reloading the page', () => {
    const fixture = setup('ACTIVE', ['AGENT']);
    TestBed.inject(AgencyAccessService).markReadOnly({ hasRole: () => false });
    fixture.detectChanges();
    const native = fixture.nativeElement.querySelector('#native') as HTMLButtonElement;
    native.click();
    expect(fixture.componentInstance.clicks).toBe(0);
    expect(native.getAttribute('aria-disabled')).toBe('true');
  });
});

describe('SubscriptionBannerComponent', () => {
  it('reads the subscription once and shares it with the write buttons', () => {
    const api = { status: vi.fn(() => of(status('READ_ONLY'))) };
    TestBed.configureTestingModule({
      imports: [SubscriptionBannerComponent],
      providers: [
        provideRouter([]),
        { provide: BillingApiService, useValue: api },
        { provide: AuthService, useValue: { hasRole: (r: string) => r === 'MANAGER' } },
      ],
    });
    const fixture = TestBed.createComponent(SubscriptionBannerComponent);
    fixture.detectChanges();
    expect(api.status).toHaveBeenCalledTimes(1);
    expect(fixture.nativeElement.textContent).toContain('lecture seule');
    const access = TestBed.inject(AgencyAccessService);
    expect(access.readOnly()).toBe(true);
    expect(access.reason()).toContain('administrateur de l’agence');
  });
});

describe('readOnlyReason', () => {
  const role = (roles: string[]) => ({ hasRole: (r: string) => roles.includes(r) });
  it('tells the administrator what to do, and others whom to ask', () => {
    expect(readOnlyReason(role(['ADMIN']))).toContain('Paramètres → Abonnement');
    expect(readOnlyReason(role(['MANAGER']))).toContain('administrateur de l’agence');
    expect(readOnlyReason(role(['AGENT']))).toContain('administrateur de l’agence');
  });
});
