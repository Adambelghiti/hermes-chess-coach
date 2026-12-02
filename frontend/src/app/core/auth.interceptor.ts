import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { SessionStore } from '../state/session.store';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';

/**
 * Set on requests that must handle their own 401 (for example the connect
 * screen probing a freshly pasted token). Without it the interceptor would
 * redirect away from the screen that is trying to recover.
 */
export const SKIP_AUTH_REDIRECT = new HttpContextToken<boolean>(() => false);

export const authInterceptor: HttpInterceptorFn = (req, next) =>{
    const sessionStore= inject(SessionStore);
    const router= inject(Router);
    const token= sessionStore.token();

    const authReq= token
        ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
        : req;

    return next(authReq).pipe(
        catchError((error: HttpErrorResponse) =>{
            if(error.status === 401 && !req.context.get(SKIP_AUTH_REDIRECT)){
                sessionStore.markExpired();
                router.navigate(['/connect'], { queryParams: { reason: 'expired' } });
            }
            return throwError(() => error);
        })
    )

}
