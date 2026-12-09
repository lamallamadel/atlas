import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { DsButtonComponent } from '../../../design-system';
import { WorkflowDefinition, WorkflowState, WorkflowTransition } from '../../../services/workflow-api.service';

export const NODE_W = 168;
export const NODE_H = 56;
const COL_W = 216;
const ROW_H = 92;
const PAD = 24;
const FUNNEL = ['NEW', 'QUALIFICATION', 'VISIT', 'OFFER', 'CLOSING'];

type Positioned = WorkflowState & { funnelStep?: string };

/**
 * Place les statuts qui n'ont pas encore de position : une colonne par étape de l'entonnoir
 * (nouveau, qualification, visite, offre, clôture), gagné et perdu dans la dernière.
 */
export function layout(states: Positioned[]): void {
  const rows = new Map<number, number>();
  for (const s of states) {
    if (s.positionX != null && s.positionY != null) continue;
    const terminal = s.isFinal || (s.stage && s.stage !== 'OPEN');
    const col = terminal ? FUNNEL.length : Math.max(0, FUNNEL.indexOf(s.funnelStep ?? 'NEW'));
    const row = rows.get(col) ?? 0;
    rows.set(col, row + 1);
    s.positionX = PAD + col * COL_W;
    s.positionY = PAD + row * ROW_H;
  }
}

/** Point du bord du rectangle (centre cx, cy) dans la direction (dx, dy). */
function edge(cx: number, cy: number, dx: number, dy: number): [number, number] {
  const hw = NODE_W / 2 + 4, hh = NODE_H / 2 + 4;
  const t = Math.min(dx ? hw / Math.abs(dx) : Infinity, dy ? hh / Math.abs(dy) : Infinity);
  return [cx + dx * t, cy + dy * t];
}

/** Courbe d'un passage : légèrement arquée, de côté si le passage inverse existe aussi. */
export function arrowPath(from: WorkflowState, to: WorkflowState, both: boolean): string {
  const ax = (from.positionX ?? 0) + NODE_W / 2, ay = (from.positionY ?? 0) + NODE_H / 2;
  const bx = (to.positionX ?? 0) + NODE_W / 2, by = (to.positionY ?? 0) + NODE_H / 2;
  const dx = bx - ax, dy = by - ay;
  const len = Math.hypot(dx, dy) || 1;
  const bend = both ? 28 : 14;
  const mx = (ax + bx) / 2 - (dy / len) * bend, my = (ay + by) / 2 + (dx / len) * bend;
  const [sx, sy] = edge(ax, ay, mx - ax, my - ay);
  const [ex, ey] = edge(bx, by, mx - bx, my - by);
  return `M ${sx.toFixed(1)} ${sy.toFixed(1)} Q ${mx.toFixed(1)} ${my.toFixed(1)} ${ex.toFixed(1)} ${ey.toFixed(1)}`;
}

/** Point au milieu de la courbe d'un passage (marque « validation d'un manager »). */
export function midpoint(from: WorkflowState, to: WorkflowState, both: boolean): [number, number] {
  const ax = (from.positionX ?? 0) + NODE_W / 2, ay = (from.positionY ?? 0) + NODE_H / 2;
  const bx = (to.positionX ?? 0) + NODE_W / 2, by = (to.positionY ?? 0) + NODE_H / 2;
  const dx = bx - ax, dy = by - ay;
  const len = Math.hypot(dx, dy) || 1;
  const bend = both ? 28 : 14;
  // Sommet de la courbe quadratique : moitié du décalage du point de contrôle.
  return [(ax + bx) / 2 - (dy / len) * bend / 2, (ay + by) / 2 + (dx / len) * bend / 2];
}

/**
 * Graphe des règles d'un brouillon : les statuts en cases déplaçables (souris, doigt ou flèches
 * du clavier), les passages permis en flèches. Choisir une case montre ses passages ; « Ajouter
 * un passage » puis une case d'arrivée crée le passage. Les positions sont enregistrées avec le
 * brouillon.
 */
@Component({
  selector: 'app-workflow-graph',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent],
  template: `
    <p id="wg-help" class="wg-help">
      Rond orange : validation d’un manager. Déplacez les statuts à la souris ou, une fois choisis, avec les flèches du clavier. Choisissez un statut puis
      « Ajouter un passage » et le statut d’arrivée ; choisissez une flèche pour régler son passage.
    </p>
    @if (linkFrom(); as f) {
      <p class="wg-mode" role="status">
        Choisissez le statut d’arrivée du passage depuis « {{ f.stateName }} ».
        <ds-button variant="ghost" size="sm" (dsClick)="linkFrom.set(null)">Annuler l’ajout</ds-button>
      </p>
    }
    <div class="wg-canvas" [style.height.px]="height()" (pointermove)="drag($event)" (pointerup)="drop($event)" (pointercancel)="drop($event)">
      <svg class="wg-svg" [attr.width]="width()" [attr.height]="height()" aria-hidden="true" focusable="false">
        <defs>
          <marker id="wg-head" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" orient="auto-start-reverse">
            <path d="M 0 0 L 10 5 L 0 10 z" class="wg-head"></path>
          </marker>
          <marker id="wg-head-on" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" orient="auto-start-reverse">
            <path d="M 0 0 L 10 5 L 0 10 z" class="wg-head wg-head--on"></path>
          </marker>
        </defs>
        @for (a of arrows(); track a.key) {
          <path [attr.d]="a.d" class="wg-arrow" [class.wg-arrow--on]="a.selected" [class.wg-arrow--managers]="a.managers"
            [attr.marker-end]="a.selected ? 'url(#wg-head-on)' : 'url(#wg-head)'"></path>
          @if (a.approval) { <circle [attr.cx]="a.mid[0]" [attr.cy]="a.mid[1]" r="5" class="wg-approval"></circle> }
          <path [attr.d]="a.d" class="wg-hit" (click)="selectMove.emit(a.t)"></path>
        }
      </svg>
      @for (s of states(); track s.stateCode) {
        <button type="button" class="wg-node" [attr.data-code]="s.stateCode"
          [class.wg-node--on]="selected() === s.stateCode" [class.wg-node--won]="s.stage === 'WON'" [class.wg-node--lost]="s.stage === 'LOST'"
          [class.wg-node--target]="!!linkFrom() && linkFrom()!.stateCode !== s.stateCode"
          [style.left.px]="s.positionX" [style.top.px]="s.positionY"
          [attr.aria-pressed]="selected() === s.stateCode" aria-describedby="wg-help"
          (pointerdown)="grab($event, s)" (keydown)="key($event, s)">
          <span class="wg-name">{{ s.stateName }}</span>
          <span class="wg-sub">{{ s.isInitial ? 'Départ' : s.stage === 'WON' ? 'Gagné' : s.stage === 'LOST' ? 'Perdu' : outCount(s) + ' passage' + (outCount(s) > 1 ? 's' : '') }}</span>
        </button>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .wg-help { margin: 0 0 var(--ds-space-2); color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .wg-mode { margin: 0 0 var(--ds-space-2); display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-weight: 600; }
    .wg-canvas { position: relative; overflow: auto; min-height: 320px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md);
      background-color: var(--ds-surface-offset); background-image: radial-gradient(var(--ds-divider) 1px, transparent 1px); background-size: 16px 16px; touch-action: none; }
    .wg-svg { position: absolute; inset: 0; overflow: visible; }
    .wg-arrow { fill: none; stroke: var(--ds-text-muted); stroke-width: 1.75; }
    .wg-arrow--managers { stroke-dasharray: 6 4; }
    .wg-arrow--on { stroke: var(--ds-marine); stroke-width: 3; }
    .wg-head { fill: var(--ds-text-muted); }
    .wg-head--on { fill: var(--ds-marine); }
    .wg-approval { fill: var(--ds-warning); stroke: var(--ds-surface); stroke-width: 2; }
    .wg-hit { fill: none; stroke: transparent; stroke-width: 14; cursor: pointer; pointer-events: stroke; }
    .wg-node { position: absolute; width: ${NODE_W}px; height: ${NODE_H}px; display: flex; flex-direction: column; justify-content: center; gap: 2px;
      padding: 0 var(--ds-space-3); text-align: left; border: 2px solid var(--ds-border); border-radius: var(--ds-radius-md);
      background: var(--ds-surface); color: var(--ds-text); cursor: grab; font: inherit; box-shadow: var(--ds-shadow-sm); user-select: none; }
    .wg-node:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .wg-node--won { border-color: var(--ds-success); }
    .wg-node--lost { border-color: var(--ds-error); }
    .wg-node--on { border-color: var(--ds-marine); box-shadow: 0 0 0 3px var(--ds-marine-hl); }
    .wg-node--target { cursor: copy; border-style: dashed; }
    .wg-name { font-weight: 600; font-size: var(--ds-text-sm); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .wg-sub { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class WorkflowGraphComponent {
  readonly definition = input.required<WorkflowDefinition>();
  readonly selected = input<string | null>(null);
  readonly selectedMove = input<WorkflowTransition | null>(null);
  /** Statut de départ d'un passage en cours d'ajout. */
  readonly linkFrom = signal<WorkflowState | null>(null);

  readonly selectState = output<string>();
  readonly selectMove = output<WorkflowTransition>();
  readonly addMove = output<{ from: string; to: string }>();
  readonly moved = output<void>();

  private dragging: { s: WorkflowState; dx: number; dy: number; x0: number; y0: number; moved: boolean } | null = null;
  /** Recalcule les flèches pendant un déplacement (les positions changent en place). */
  private readonly tick = signal(0);

  readonly states = computed(() => {
    this.tick();
    const d = this.definition();
    layout(d.statesJson);
    return d.statesJson;
  });

  readonly width = computed(() => Math.max(...this.states().map((s) => (s.positionX ?? 0) + NODE_W + PAD), 600));
  readonly height = computed(() => Math.max(...this.states().map((s) => (s.positionY ?? 0) + NODE_H + PAD), 320));

  readonly arrows = computed(() => {
    const states = this.states();
    const d = this.definition();
    const sel = this.selectedMove();
    const byCode = new Map(states.map((s) => [s.stateCode, s]));
    return d.transitionsJson
      .filter((t) => byCode.has(t.fromState) && byCode.has(t.toState))
      .map((t) => {
        const both = d.transitionsJson.some((r) => r.fromState === t.toState && r.toState === t.fromState);
        return {
          key: t.fromState + '>' + t.toState,
          t,
          d: arrowPath(byCode.get(t.fromState)!, byCode.get(t.toState)!, both),
          selected: !!sel && sel.fromState === t.fromState && sel.toState === t.toState,
          approval: t.requiresApproval === true,
          mid: midpoint(byCode.get(t.fromState)!, byCode.get(t.toState)!, both),
          managers: t.allowedRoles.length > 0 && !t.allowedRoles.includes('AGENT') && !t.allowedRoles.includes('PRO'),
        };
      });
  });

  outCount(s: WorkflowState): number {
    return this.definition().transitionsJson.filter((t) => t.fromState === s.stateCode).length;
  }

  /** Démarre l'ajout d'un passage depuis ce statut (appelé par le panneau du statut). */
  startLink(s: WorkflowState): void { this.linkFrom.set(s); }

  private pick(s: WorkflowState): void {
    const from = this.linkFrom();
    if (from && from.stateCode !== s.stateCode) {
      this.addMove.emit({ from: from.stateCode, to: s.stateCode });
      this.linkFrom.set(null);
      return;
    }
    this.selectState.emit(s.stateCode);
  }

  grab(e: PointerEvent, s: WorkflowState): void {
    if (e.button !== 0) return;
    (e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId);
    this.dragging = { s, dx: e.clientX - (s.positionX ?? 0), dy: e.clientY - (s.positionY ?? 0), x0: e.clientX, y0: e.clientY, moved: false };
  }

  drag(e: PointerEvent): void {
    const g = this.dragging;
    if (!g) return;
    if (!g.moved && Math.hypot(e.clientX - g.x0, e.clientY - g.y0) < 4) return;
    g.moved = true;
    g.s.positionX = Math.max(0, Math.round(e.clientX - g.dx));
    g.s.positionY = Math.max(0, Math.round(e.clientY - g.dy));
    this.tick.update((n) => n + 1);
  }

  drop(_e: PointerEvent): void {
    const g = this.dragging;
    this.dragging = null;
    if (!g) return;
    if (g.moved) this.moved.emit();
    else this.pick(g.s);
  }

  key(e: KeyboardEvent, s: WorkflowState): void {
    const step = e.shiftKey ? 40 : 10;
    const moves: Record<string, [number, number]> = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] };
    if (moves[e.key]) {
      e.preventDefault();
      const [dx, dy] = moves[e.key];
      s.positionX = Math.max(0, (s.positionX ?? 0) + dx);
      s.positionY = Math.max(0, (s.positionY ?? 0) + dy);
      this.tick.update((n) => n + 1);
      this.moved.emit();
    } else if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      this.pick(s);
    } else if (e.key === 'Escape') {
      this.linkFrom.set(null);
    }
  }
}
