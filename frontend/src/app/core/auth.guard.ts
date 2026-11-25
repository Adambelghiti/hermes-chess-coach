import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { SessionStore } from '../state/session.store';

export const authGuard: CanActivateFn = (route, state) =>{
    const sessionStore= inject(SessionStore);
    const router = inject(Router);

    if(sessionStore.isAuthenticated()){
        return true;
    }

    return router.parseUrl('/connect');
}