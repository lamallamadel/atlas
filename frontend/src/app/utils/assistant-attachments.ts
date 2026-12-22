/**
 * Pièces jointes d'une question à Atlas IA (étape 5b) : PDF ou photos, 3 au plus, 10 Mo en tout.
 * Les photos sont réduites ici (1568 px au plus, la taille que le modèle lit) avant l'envoi ; le
 * serveur vérifie à nouveau type et taille. Rien n'est gardé : seuls les noms restent avec la question.
 */
export const MAX_FILES = 3;
export const MAX_TOTAL_BYTES = 10 * 1024 * 1024;
const MAX_EDGE = 1568;
const PDF = 'application/pdf';
const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const ACCEPTED = [PDF, ...PHOTO_TYPES].join(',');

export interface PreparedFile {
  name: string;
  kind: 'PDF' | 'PHOTO';
  /** Taille réelle envoyée (après réduction d'une photo). */
  size: number;
  /** Contenu en base64, sans préfixe « data: ». */
  data: string;
}

export class AttachmentError extends Error {}

export function sizeText(bytes: number): string {
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} Ko`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace('.', ',')} Mo`;
}

/** Prépare un fichier choisi ; refuse ce qu'Atlas IA ne lit pas, avec une phrase pour l'écran. */
export async function prepareFile(file: File): Promise<PreparedFile> {
  if (file.type === PDF || /\.pdf$/i.test(file.name)) {
    if (file.size > MAX_TOTAL_BYTES) throw new AttachmentError(`« ${file.name} » dépasse 10 Mo.`);
    return { name: file.name, kind: 'PDF', size: file.size, data: await base64Of(file) };
  }
  if (!PHOTO_TYPES.includes(file.type)) {
    throw new AttachmentError(`« ${file.name} » : Atlas IA lit les PDF et les photos JPEG, PNG ou WebP.`);
  }
  const blob = await shrink(file).catch(() => {
    throw new AttachmentError(`« ${file.name} » n’a pas pu être lue. Essayez une photo JPEG ou PNG.`);
  });
  return { name: file.name, kind: 'PHOTO', size: blob.size, data: await base64Of(blob) };
}

/** Vérifie la liste complète avant l'envoi ; renvoie la phrase d'erreur, ou null. */
export function listProblem(files: PreparedFile[]): string | null {
  if (files.length > MAX_FILES) return 'Trois fichiers au plus par question.';
  if (files.reduce((n, f) => n + f.size, 0) > MAX_TOTAL_BYTES) return 'Les fichiers dépassent 10 Mo en tout.';
  return null;
}

async function shrink(file: File): Promise<Blob> {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
  if (scale === 1 && file.size <= 4 * 1024 * 1024) {
    bitmap.close();
    return file;
  }
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('toBlob'))), 'image/jpeg', 0.85),
  );
}

function base64Of(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).replace(/^data:[^,]*,/, ''));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}
