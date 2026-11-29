import { HttpErrorResponse } from '@angular/common/http';

export function getApiErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const message = error.error?.message;
    if (typeof message === 'string' && message.trim()) {
      return message;
    }
    if (error.status === 0) {
      return 'Impossible de joindre le serveur. Verifiez que le backend est demarre.';
    }
    return error.message || `Erreur HTTP ${error.status}`;
  }
  return error instanceof Error ? error.message : 'Une erreur inattendue est survenue.';
}
