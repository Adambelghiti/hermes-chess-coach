import { HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { of, delay } from 'rxjs';
import { MOCK_RESULT } from '../api/mock-data';

export const mockInterceptor: HttpInterceptorFn = (req, next) => {
  // Simule un délai réseau de 2 secondes pour voir ton spinner
  const mockDelay = 2000; 

  // 1. Simule le check du token (GET /api/coach/status)
  if (req.url.includes('/coach/status')) {
    return of(new HttpResponse({ status: 200, body: { status: 'UP' } })).pipe(delay(500));
  }

  // 2. Simule le lancement du job (POST /api/reviews/jobs)
  if (req.url.includes('/reviews/jobs') && req.method === 'POST') {
    return of(new HttpResponse({ status: 202, body: { jobId: 'mock-123' } })).pipe(delay(1000));
  }

  // 3. Simule le polling du statut (GET /api/reviews/jobs/mock-123)
  if (req.url.endsWith('/jobs/mock-123') && req.method === 'GET') {
    // On simule que ça passe de RUNNING à COMPLETED après quelques appels
    const isDone = Math.random() > 0.6; // 40% de chance de finir à chaque appel
    const status = isDone ? 'COMPLETED' : 'RUNNING';
    return of(new HttpResponse({ status: 200, body: { status } })).pipe(delay(500));
  }

  // 4. Simule le résultat final (GET /api/reviews/jobs/mock-123/result)
  if (req.url.endsWith('/result')) {
    return of(new HttpResponse({ status: 200, body: MOCK_RESULT })).pipe(delay(1000));
  }

  // Pour toutes les autres requêtes, on laisse passer au vrai backend
  return next(req);
};