import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { SessionStore } from '../state/session.store';

export const authInterceptor: HttpInterceptorFn = (req, next) =>{
    const sessionStore= inject(SessionStore);
    const token= sessionStore.token();

    if(token){
        const cloneReq = req.clone({
            setHeaders:{
                Authorization: `Bearer: ${token}`
            }
        });
        return next(cloneReq);
    }

    return next(req);
}