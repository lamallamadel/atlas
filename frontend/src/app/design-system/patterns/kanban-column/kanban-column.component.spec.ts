import { ComponentFixture, TestBed } from '@angular/core/testing';
import { KanbanColumnComponent, DsKanbanColumn, DsKanbanDropEvent, dsKanbanCardElementId } from './kanban-column.component';

describe('KanbanColumnComponent — déplacer une carte sans la glisser', () => {
  let fixture: ComponentFixture<KanbanColumnComponent>;
  let component: KanbanColumnComponent;
  let drops: DsKanbanDropEvent[];
  let opened: unknown[];

  const TARGETS = [
    { id: 'todo', label: 'À faire' },
    { id: 'doing', label: 'En cours' },
    { id: 'done', label: 'Terminé' },
  ];
  const column = (): DsKanbanColumn => ({
    id: 'todo',
    label: 'À faire',
    cards: [
      { id: 1, title: 'Samira Alaoui', status: 'todo' },
      { id: 2, title: 'Youssef Bennani', status: 'todo' },
    ],
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const card = (id: number) => el().querySelector<HTMLElement>(`[id="${dsKanbanCardElementId(id)}"]`)!;
  const moveButton = (id: number) => card(id).querySelector<HTMLButtonElement>('.dsk-card__move')!;
  const menu = () => el().querySelector<HTMLElement>('[role="menu"]');
  const items = () => Array.from(el().querySelectorAll<HTMLButtonElement>('[role="menuitem"]'));
  const key = (target: HTMLElement, k: string) => {
    const event = new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true });
    target.dispatchEvent(event);
    fixture.detectChanges();
    return event;
  };
  const open = (id = 1) => { moveButton(id).click(); fixture.detectChanges(); };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [KanbanColumnComponent] }).compileComponents();
    fixture = TestBed.createComponent(KanbanColumnComponent);
    component = fixture.componentInstance;
    component.column = column();
    component.moveTargets = TARGETS;
    drops = [];
    opened = [];
    component.cardDropped.subscribe(e => drops.push(e));
    component.cardClick.subscribe(c => opened.push(c));
    // Dans le document : le focus ne se pose que sur un élément affiché.
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
  });

  afterEach(() => fixture.nativeElement.remove());

  it('chaque carte porte un bouton « Déplacer » nommé d’après elle, fermé au départ', () => {
    const button = moveButton(2);
    expect(button.getAttribute('aria-label')).toBe('Déplacer Youssef Bennani');
    expect(button.getAttribute('aria-haspopup')).toBe('menu');
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(button.type).toBe('button');
    expect(menu()).toBeNull();
  });

  it('sans colonne où aller, aucune carte ne porte le bouton', () => {
    component.moveTargets = [];
    fixture.detectChanges();
    expect(el().querySelector('.dsk-card__move')).toBeNull();
    component.moveTargets = [{ id: 'todo', label: 'À faire' }];
    fixture.detectChanges();
    expect(el().querySelector('.dsk-card__move')).toBeNull();
  });

  it('le bouton ouvre la liste des autres colonnes, dans leur ordre, et y pose le focus', () => {
    open();
    expect(moveButton(1).getAttribute('aria-expanded')).toBe('true');
    expect(menu()!.getAttribute('aria-label')).toBe('Déplacer Samira Alaoui vers');
    // La colonne de la carte n'est pas proposée.
    expect(items().map(i => i.textContent!.trim())).toEqual(['En cours', 'Terminé']);
    expect(document.activeElement).toBe(items()[0]);
    // Un seul menu à la fois : ouvrir celui d'une autre carte referme le premier.
    open(2);
    expect(el().querySelectorAll('[role="menu"]')).toHaveLength(1);
    expect(card(2).querySelector('[role="menu"]')).not.toBeNull();
  });

  it('ouvrir le menu n’ouvre pas la carte, ni au clic ni avec Entrée', () => {
    open();
    key(moveButton(1), 'Enter');
    key(items()[0], 'Enter');
    expect(opened).toEqual([]);
    // Entrée sur la carte elle-même l’ouvre toujours.
    key(card(1), 'Enter');
    expect(opened).toHaveLength(1);
  });

  it('les flèches, Origine et Fin parcourent les colonnes en boucle', () => {
    open();
    expect(key(items()[0], 'ArrowDown').defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(items()[1]);
    key(items()[1], 'ArrowDown');
    expect(document.activeElement).toBe(items()[0]);
    key(items()[0], 'ArrowUp');
    expect(document.activeElement).toBe(items()[1]);
    key(items()[1], 'Home');
    expect(document.activeElement).toBe(items()[0]);
    key(items()[0], 'End');
    expect(document.activeElement).toBe(items()[1]);
  });

  it('choisir une colonne émet le même événement qu’un dépôt, marqué « au menu », sans déplacer la carte', () => {
    open();
    items()[1].click();
    fixture.detectChanges();
    expect(drops).toEqual([
      { card: component.column.cards[0], fromColumn: 'todo', toColumn: 'done', newIndex: 0, fromMenu: true },
    ]);
    // Le motif ne décide pas si le déplacement est permis : la carte reste, le parent la place.
    expect(component.column.cards.map(c => c.id)).toEqual([1, 2]);
    expect(menu()).toBeNull();
    expect(opened).toEqual([]);
  });

  it('Échap referme le menu et rend le focus au bouton, sans rien déplacer', () => {
    open();
    key(items()[0], 'Escape');
    expect(menu()).toBeNull();
    expect(document.activeElement).toBe(moveButton(1));
    expect(drops).toEqual([]);
  });

  it('un second clic sur le bouton referme le menu', () => {
    open();
    open();
    expect(menu()).toBeNull();
    expect(moveButton(1).getAttribute('aria-expanded')).toBe('false');
  });

  it('le menu se referme quand le focus le quitte', () => {
    open();
    menu()!.dispatchEvent(new FocusEvent('focusout', { relatedTarget: card(2), bubbles: true }));
    fixture.detectChanges();
    expect(menu()).toBeNull();
  });
});
