import { Injectable, signal, computed } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class SessionStore {

    private _token= signal<string | null>(sessionStorage.getItem('hermes_token'));
    public token= this._token.asReadonly();
    public isAuthenticated= computed( ()=> !!this._token());

    setToken(newToken: string){
        this._token.set(newToken);
        sessionStorage.setItem('hermes_token', newToken)
    }

    clearToken(){
        this._token.set(null);
        sessionStorage.removeItem('hermes_token');
    }
}