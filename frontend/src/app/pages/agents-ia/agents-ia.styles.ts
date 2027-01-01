/** Styles communs à la liste des agents IA et à la page d'un agent IA (SF-33). Jetons du design system seulement. */
export const AGENT_STYLES = `
    .ag-h2 { margin: 0; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; color: var(--ds-text); overflow-wrap: anywhere; }
    .ag-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr)); gap: var(--ds-space-4); align-items: start; }
    .ag-card { display: flex; flex-direction: column; }
    .ag-card__body { display: flex; flex-direction: column; gap: var(--ds-space-4); padding: var(--ds-space-6); }
    .ag-card__head { display: flex; align-items: flex-start; gap: var(--ds-space-3); }
    .ag-card__title { flex: 1 1 0; min-width: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .ag-card__foot, .ag-card__last { margin: 0; padding: var(--ds-space-3) var(--ds-space-6); border-top: 1px solid var(--ds-divider); }
    .ag-card__foot { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: 14px; }
    .ag-card--off .ag-tile { color: var(--ds-text-muted); }
    .ag-tile { flex: none; display: grid; place-items: center; width: 40px; height: 40px; border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); color: var(--ds-marine); }
    .ag-tile--ai { background: var(--ds-copper-hl); color: var(--ds-copper); }
    .ag-does { display: grid; gap: var(--ds-space-2); }
    .ag-does p { display: flex; gap: var(--ds-space-2); margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .ag-does ds-icon { flex: none; margin-top: 3px; color: var(--ds-text-muted); }
    .ag-note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .ag-note p { flex: 1 1 240px; margin: 0; }
    .ag-note--warning { border-color: var(--ds-warning); background: var(--ds-warning-hl); }
    .ag-note--error { border-color: var(--ds-error); background: var(--ds-error-hl); }
    .ag-link { padding: 0; color: var(--ds-marine); font-weight: 600; }
    /* Dans une note, le fond est teinté : le lien prend la couleur du texte et se reconnaît à son soulignement (WCAG 1.4.3, clair et sombre). */
    .ag-note .ag-link { color: var(--ds-text); text-decoration: underline; text-underline-offset: 2px; }
    .ag-eyebrow { margin: 0 0 var(--ds-space-2); font-size: 12px; font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ag-kpis { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--ds-space-3); margin: 0; }
    .ag-kpis div { display: flex; flex-direction: column; gap: 2px; }
    .ag-kpis dd { margin: 0; font-family: var(--ds-font-display); font-size: 24px; line-height: 1.2; color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .ag-kpis dt { font-size: 13px; line-height: 1.4; color: var(--ds-text-muted); }
    .ag-kpis__note { margin: var(--ds-space-2) 0 0; }
    .ag-usage__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2) var(--ds-space-4); margin-bottom: var(--ds-space-4); }
    .ag-usage__head p { margin: 0; }
    .ag-usage { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 260px), 1fr)); gap: var(--ds-space-4) var(--ds-space-6); }
    .ag-meter { display: flex; align-items: baseline; justify-content: space-between; gap: var(--ds-space-3); margin-bottom: var(--ds-space-2); font-size: 14px; color: var(--ds-text); }
    .ag-meter strong { font-variant-numeric: tabular-nums; }
    .ag-meter__note { margin: 0; }
    .ag-atlas { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3) var(--ds-space-4); }
    .ag-atlas__text { flex: 1 1 240px; min-width: 0; }
    .ag-atlas__text p { margin: 4px 0 0; }
    .ag-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); padding: var(--ds-space-3) var(--ds-space-6); border-top: 1px solid var(--ds-divider); font-size: 14px; }
    .ag-actions a { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
    .ag-status { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .ag-status p { margin: 0; }
    .ag-section { display: grid; gap: var(--ds-space-3); }
    .ag-section > p { margin: 0; font-size: 14px; line-height: 1.6; color: var(--ds-text); }
    .ag-facts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 220px), 1fr)); gap: var(--ds-space-3) var(--ds-space-6); margin: 0; }
    .ag-facts div { display: flex; flex-direction: column; gap: 2px; }
    .ag-facts dt { font-size: 13px; color: var(--ds-text-muted); }
    .ag-facts dd { margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .ag-split { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 320px), 1fr)); gap: var(--ds-space-4); align-items: start; }
    .ag-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr)); gap: var(--ds-space-3) var(--ds-space-4); }
    .ag-pick { max-width: 320px; }
`;
