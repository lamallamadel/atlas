import { Injectable } from '@angular/core';
import type { jsPDF } from 'jspdf';
import { DS_CHART_FALLBACK_HEX } from '../design-system/chart-ds-colors';
import { ValuationPdfModel, pdfSafe } from '../utils/valuation-pdf';

const MARGIN = 16;
const LOGO_HEIGHT = 14;
const LOGO_MAX_WIDTH = 50;
/** Les deux formats que `jspdf` lit sans autre bibliothèque ; un logo SVG ou WebP laisse le nom seul. */
const LOGO = /^data:image\/(png|jpe?g);base64,/i;

/**
 * Fabrique l'avis de valeur en PDF dans le navigateur (SF-33, EX-AGT-088, T-AGT-01), à partir de
 * l'objet que l'aperçu montre. Rien d'autre que cet objet n'entre dans le fichier.
 */
@Injectable({ providedIn: 'root' })
export class ValuationPdfService {
  async build(model: ValuationPdfModel): Promise<jsPDF> {
    const [{ jsPDF: Pdf }, { default: autoTable }] = await Promise.all([import('jspdf'), import('jspdf-autotable')]);
    const doc = new Pdf({ unit: 'mm', format: 'a4' });
    const width = doc.internal.pageSize.getWidth();
    const inner = width - 2 * MARGIN;
    const text = DS_CHART_FALLBACK_HEX['--ds-text'];
    const muted = DS_CHART_FALLBACK_HEX['--ds-text-muted'];
    const lastY = () => (doc as unknown as { lastAutoTable: { finalY: number } }).lastAutoTable.finalY;

    doc.setProperties({ title: pdfSafe(`${model.heading} · ${model.title}`), author: pdfSafe(model.agencyName) });

    // En-tête : le logo et le nom de l'agence, sa couleur en filet.
    let x = MARGIN;
    const logo = this.logo(doc, model.logo);
    if (logo) {
      doc.addImage(model.logo as string, logo.format, MARGIN, 12, logo.width, LOGO_HEIGHT);
      x += logo.width + 4;
    }
    doc.setFont('helvetica', 'bold').setFontSize(14).setTextColor(model.color);
    if (model.agencyName) doc.text(pdfSafe(model.agencyName), x, 21);
    doc.setFont('helvetica', 'normal').setFontSize(10).setTextColor(muted);
    doc.text(pdfSafe(model.heading), width - MARGIN, 21, { align: 'right' });
    doc.setDrawColor(model.color).setLineWidth(0.8).line(MARGIN, 30, width - MARGIN, 30);

    // Le bien.
    let y = 42;
    doc.setFont('helvetica', 'bold').setFontSize(15).setTextColor(text);
    const title = doc.splitTextToSize(pdfSafe(model.title), inner) as string[];
    doc.text(title, MARGIN, y);
    y += title.length * 6.5;
    doc.setFont('helvetica', 'normal').setFontSize(10.5).setTextColor(muted);
    const property = doc.splitTextToSize(pdfSafe(model.property), inner) as string[];
    doc.text(property, MARGIN, y);
    y += property.length * 5 + 3;

    const table = { theme: 'grid' as const, margin: { left: MARGIN, right: MARGIN }, styles: { font: 'helvetica', fontSize: 10, textColor: text, lineColor: DS_CHART_FALLBACK_HEX['--ds-divider'], lineWidth: 0.2, cellPadding: 2.4 } };
    autoTable(doc, {
      ...table,
      startY: y,
      head: [model.rangeHead.map(pdfSafe)],
      body: [model.rangeRow.map(pdfSafe)],
      headStyles: { fillColor: model.color, textColor: DS_CHART_FALLBACK_HEX['--ds-text-inverse'], fontStyle: 'bold' },
      bodyStyles: { fontStyle: 'bold', fontSize: 11 },
    });
    y = lastY() + 9;

    if (model.pitch) {
      doc.setFont('helvetica', 'normal').setFontSize(10.5).setTextColor(text);
      const pitch = doc.splitTextToSize(pdfSafe(model.pitch), inner) as string[];
      doc.text(pitch, MARGIN, y, { lineHeightFactor: 1.45 });
      y += pitch.length * 5.4 + 6;
    }

    doc.setFont('helvetica', 'bold').setFontSize(11).setTextColor(text);
    doc.text(pdfSafe(model.comparablesTitle), MARGIN, y);
    autoTable(doc, {
      ...table,
      startY: y + 3,
      head: [model.comparablesHead.map(pdfSafe)],
      body: model.comparablesRows.map(row => row.map(pdfSafe)),
      headStyles: { fillColor: DS_CHART_FALLBACK_HEX['--ds-marine-hl'], textColor: text, fontStyle: 'bold' },
      columnStyles: { 1: { halign: 'right' }, 2: { halign: 'right' } },
      // L'en-tête d'une colonne de nombres s'aligne sur ses nombres.
      didParseCell: cell => { if (cell.section === 'head' && cell.column.index > 0) cell.cell.styles.halign = 'right'; },
    });
    y = lastY() + 9;

    // La mention, la fiabilité, la version des règles et l'agence, sous le tableau.
    const foot = [
      ...(doc.setFont('helvetica', 'bold').setFontSize(9.5).splitTextToSize(pdfSafe(model.mention), inner) as string[]),
    ];
    const rest = doc.setFont('helvetica', 'normal').setFontSize(9).splitTextToSize(pdfSafe(`${model.basis} ${model.contact}`), inner) as string[];
    if (y + (foot.length + rest.length) * 4.6 > doc.internal.pageSize.getHeight() - MARGIN) {
      doc.addPage();
      y = MARGIN + 6;
    }
    doc.setFont('helvetica', 'bold').setFontSize(9.5).setTextColor(text);
    doc.text(foot, MARGIN, y);
    y += foot.length * 4.6 + 1;
    doc.setFont('helvetica', 'normal').setFontSize(9).setTextColor(muted);
    doc.text(rest, MARGIN, y);
    return doc;
  }

  async download(model: ValuationPdfModel): Promise<void> {
    (await this.build(model)).save(model.filename);
  }

  /** Format et largeur du logo, à hauteur fixe ; null pour un logo que `jspdf` ne lit pas. */
  private logo(doc: jsPDF, dataUri: string | null): { format: string; width: number } | null {
    const match = dataUri ? LOGO.exec(dataUri) : null;
    if (!match || !dataUri) return null;
    try {
      const p = doc.getImageProperties(dataUri);
      if (!p.width || !p.height) return null;
      return { format: match[1].toLowerCase() === 'png' ? 'PNG' : 'JPEG', width: Math.min(LOGO_MAX_WIDTH, (p.width / p.height) * LOGO_HEIGHT) };
    } catch {
      return null;
    }
  }
}
