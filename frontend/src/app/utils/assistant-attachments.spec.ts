import { AttachmentError, listProblem, prepareFile, sizeText } from './assistant-attachments';

const pdf = (bytes: number, name = 'mandat.pdf') => new File([new Uint8Array(bytes).fill(37)], name, { type: 'application/pdf' });

describe('pièces jointes d’Atlas IA', () => {
  it('un PDF part tel quel, en base64 sans préfixe', async () => {
    const f = await prepareFile(new File(['%PDF-1.7'], 'mandat.pdf', { type: 'application/pdf' }));
    expect(f).toEqual({ name: 'mandat.pdf', kind: 'PDF', size: 8, data: btoa('%PDF-1.7') });
  });

  it('refuse un tableur ou un PDF de plus de 10 Mo avec une phrase pour l’écran', async () => {
    await expect(prepareFile(new File(['x'], 'budget.xlsx', { type: 'application/vnd.ms-excel' })))
      .rejects.toThrow(/lit les PDF et les photos/);
    await expect(prepareFile(pdf(10 * 1024 * 1024 + 1))).rejects.toBeInstanceOf(AttachmentError);
  });

  it('une photo illisible par le navigateur est refusée sans casser l’écran', async () => {
    await expect(prepareFile(new File(['pas une image'], 'salon.png', { type: 'image/png' })))
      .rejects.toThrow(/n’a pas pu être lue/);
  });

  it('trois fichiers et 10 Mo en tout au plus', () => {
    const f = (size: number) => ({ name: 'a', kind: 'PDF' as const, size, data: '' });
    expect(listProblem([f(1), f(1), f(1)])).toBeNull();
    expect(listProblem([f(1), f(1), f(1), f(1)])).toContain('Trois fichiers');
    expect(listProblem([f(6 * 1024 * 1024), f(5 * 1024 * 1024)])).toContain('10 Mo');
  });

  it('écrit les tailles à la française', () => {
    expect(sizeText(2048)).toBe('2 Ko');
    expect(sizeText(2.5 * 1024 * 1024)).toBe('2,5 Mo');
  });
});
