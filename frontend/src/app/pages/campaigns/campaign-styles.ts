/** Styles communs aux écrans des campagnes : tableau, barres comparées, notes, colonnes, listes. */
export const CAMPAIGN_STYLES = `
  .cp-title { margin: 0 0 var(--ds-space-3); font-size: 15px; font-weight: 700; color: var(--ds-marine); }
  .cp-title--flat { margin: 0; }
  .cp-stack { display: grid; gap: var(--ds-space-3); }
  .cp-stack p { margin: 0; }
  .cp-hint { margin: 0; font-size: 12.5px; line-height: 1.4; color: var(--ds-text-muted); }
  .cp-strong { font-weight: 600; }
  .cp-muted { color: var(--ds-text-muted); }
  .cp-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
  .cp-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: var(--ds-space-3); }
  .cp-cols { display: grid; grid-template-columns: minmax(0, 1fr); gap: 18px; align-items: start; }
  .cp-column { display: grid; gap: 18px; min-width: 0; }
  @media (min-width: 960px) {
    .cp-cols { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); }
    .cp-cols--wide { grid-template-columns: minmax(0, 1.7fr) minmax(280px, 1fr); }
  }

  .cp-note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); font-size: 13.5px; line-height: 1.45; color: var(--ds-text); }
  .cp-note p { flex: 1 1 260px; margin: 0; }
  .cp-note--warning { border-color: var(--ds-warning); background: var(--ds-warning-hl); }
  .cp-note--error { border-color: var(--ds-error); background: var(--ds-error-hl); }

  .cp-table-wrap { overflow-x: auto; background: var(--ds-surface); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-xs); }
  .cp-table-wrap:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
  .cp-table { width: 100%; border-collapse: separate; border-spacing: 0; font-size: 13.5px; color: var(--ds-text); }
  .cp-table--wide { min-width: 760px; }
  .cp-table thead th { padding: 10px 14px; font-size: 11.5px; font-weight: 600; letter-spacing: 0.5px; text-transform: uppercase; color: var(--ds-text-muted); text-align: left; white-space: nowrap; border-bottom: 1px solid var(--ds-divider); }
  .cp-table tbody th, .cp-table td { padding: 12px 14px; text-align: left; vertical-align: middle; border-bottom: 1px solid var(--ds-divider); }
  .cp-table tbody th { font-weight: 600; overflow-wrap: anywhere; }
  .cp-table tbody tr:last-child th, .cp-table tbody tr:last-child td { border-bottom: 0; }
  .cp-table tbody tr:hover th, .cp-table tbody tr:hover td { background: var(--ds-surface-2); }
  .cp-table a, .cp-link { color: var(--ds-text); text-decoration: none; font-weight: 600; }
  .cp-table a:hover, .cp-link:hover { color: var(--ds-marine); text-decoration: underline; }
  .cp-table .cp-num { text-align: right; font-variant-numeric: tabular-nums; }
  .cp-under { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-1) var(--ds-space-2); margin-top: var(--ds-space-1); font-weight: 400; }
  .cp-sub { font-size: 12.5px; color: var(--ds-text-muted); }
  .cp-who { display: inline-flex; align-items: center; gap: var(--ds-space-2); }

  .cp-rate { display: inline-flex; align-items: center; gap: var(--ds-space-3); white-space: nowrap; }
  .cp-table ds-badge { white-space: nowrap; }
  .cp-bar { flex: none; }
  .cp-bar { position: relative; display: block; width: 120px; height: 8px; border-radius: var(--ds-radius-pill); overflow: hidden; background: var(--ds-surface-offset); }
  .cp-bar__q, .cp-bar__w, .cp-bar__l { position: absolute; top: 0; bottom: 0; left: 0; }
  .cp-bar__q { background: var(--ds-marine); }
  .cp-bar__w { background: var(--ds-primary); }
  .cp-bar__l { background: var(--ds-text-faint); }
  .cp-legend { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); font-size: 12.5px; color: var(--ds-text-muted); }
  .cp-legend span { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
  .cp-key { width: 10px; height: 10px; border-radius: 2px; }
  .cp-key--q { background: var(--ds-marine); }
  .cp-key--w { background: var(--ds-primary); }

  .cp-steps { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-2); font-size: 13.5px; }
  .cp-steps li { display: grid; grid-template-columns: minmax(96px, 34%) minmax(0, 1fr) 40px; align-items: center; gap: var(--ds-space-3); }
  .cp-steps .cp-bar { width: 100%; }
  .cp-steps .cp-num { text-align: right; font-variant-numeric: tabular-nums; }

  .cp-list { list-style: none; margin: 0; padding: 0; }
  .cp-list li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: var(--ds-space-2) 0; border-top: 1px solid var(--ds-divider); font-size: 13.5px; line-height: 1.45; overflow-wrap: anywhere; }
  .cp-list li:first-child { border-top: 0; }
  .cp-grow { flex: 1 1 180px; min-width: 0; }
  .cp-grow > span { display: block; }

  .cp-group { margin: 0 0 var(--ds-space-5); padding: 0; border: 0; min-width: 0; }
  .cp-group > legend { padding: 0; margin-bottom: var(--ds-space-3); font-size: 15px; font-weight: 700; color: var(--ds-marine); }
  .cp-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); align-items: start; margin-bottom: var(--ds-space-2); }
  .cp-err { display: block; margin-top: var(--ds-space-1); font-size: 12.5px; color: var(--ds-error); }
  .cp-foot { justify-content: flex-end; padding-top: var(--ds-space-4); border-top: 1px solid var(--ds-divider); }

  @media (max-width: 720px) {
    .cp-table--wide { min-width: 0; }
    .cp-table .cp-num { text-align: left; }
    .cp-steps li { grid-template-columns: minmax(0, 1fr) 40px; }
    .cp-steps li > span:first-child { grid-column: 1 / -1; }
  }
`;
