import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DsTypeMarkComponent } from './ds-type-mark.component';

describe('DsTypeMarkComponent', () => {
  let fixture: ComponentFixture<DsTypeMarkComponent>;
  const tile = () => fixture.nativeElement.querySelector('.ds-type-mark') as HTMLElement;
  /** L'ordre des classes dans le DOM ne compte pas. */
  const classes = () => [...tile().classList].sort();

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [DsTypeMarkComponent] });
    fixture = TestBed.createComponent(DsTypeMarkComponent);
  });

  it('est neutre et de taille moyenne par défaut, avec son icône', () => {
    fixture.componentRef.setInput('icon', 'user');
    fixture.detectChanges();
    expect(classes()).toEqual(['ds-type-mark', 'ds-type-mark--md', 'ds-type-mark--neutral']);
    expect(tile().querySelector('ds-icon svg')).not.toBeNull();
    expect(fixture.componentInstance.iconSize()).toBe(20);
  });

  it('prend la teinte et la taille demandées', () => {
    fixture.componentRef.setInput('icon', 'building');
    fixture.componentRef.setInput('tone', 'copper');
    fixture.componentRef.setInput('size', 'lg');
    fixture.detectChanges();
    expect(classes()).toEqual(['ds-type-mark', 'ds-type-mark--copper', 'ds-type-mark--lg']);
    expect(fixture.componentInstance.iconSize()).toBe(24);
    fixture.componentRef.setInput('tone', 'marine');
    fixture.componentRef.setInput('size', 'xs');
    fixture.detectChanges();
    expect(classes()).toEqual(['ds-type-mark', 'ds-type-mark--marine', 'ds-type-mark--xs']);
    expect(fixture.componentInstance.iconSize()).toBe(12);
  });

  it('est décoratif : caché aux lecteurs d’écran, le libellé s’écrit à côté', () => {
    fixture.componentRef.setInput('icon', 'search');
    fixture.detectChanges();
    expect(tile().getAttribute('aria-hidden')).toBe('true');
    expect(tile().textContent?.trim()).toBe('');
  });
});
