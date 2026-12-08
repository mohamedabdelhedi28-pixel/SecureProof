export const maxPdfBytes = 20 * 1024 * 1024
const pdfSignature = [0x25, 0x50, 0x44, 0x46, 0x2d]

export async function validatePdf(file: File): Promise<string | null> {
  if (file.size <= pdfSignature.length) return 'Ce fichier est vide ou trop court pour être un PDF.'
  if (file.size > maxPdfBytes) return 'Le fichier dépasse la limite de 20 Mio.'

  try {
    const header = new Uint8Array(await file.slice(0, pdfSignature.length).arrayBuffer())
    return pdfSignature.every((byte, index) => header[index] === byte) ? null : 'La signature du fichier ne correspond pas à un PDF.'
  } catch {
    return 'Impossible de lire ce fichier. Sélectionnez-le à nouveau.'
  }
}
