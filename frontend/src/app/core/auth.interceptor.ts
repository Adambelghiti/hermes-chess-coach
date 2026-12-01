import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { SessionStore } from '../state/session.store';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';

export const authInterceptor: HttpInterceptorFn = (req, next) =>{
    const sessionStore= inject(SessionStore);
    const router= inject(Router);
    const token= sessionStore.token();

    const authReq= token
        ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) 
        : req;

    return next(authReq).pipe(
        catchError((error: HttpErrorResponse) =>{
            if(error.status === 401){
                sessionStore.clearToken();
                router.navigate(['/connect']);
            }
            return throwError(() => error);
        })
    )
        
}