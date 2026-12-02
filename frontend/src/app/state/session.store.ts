import { Injectable, signal, computed } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class SessionStore {

    private _token= signal<string | null>(sessionStorage.getItem('hermes_token'));
    public token= this._token.asReadonly();
    public isAuthenticated= computed( ()=> !!this._token());

    /**
     * null until the backend tells us. A false value means the server is
     * reachable but has no usable Stockfish binary, so analysis will fail.
     */
    public engineConfigured= signal<boolean | null>(null);

    /** True when the last session ended because the server rejected the token. */
    public sessionExpired= signal(false);

    setToken(newToken: string){
        this._token.set(newToken);
        sessionStorage.setItem('hermes_token', newToken)
    }

    clearToken(){
        this._token.set(null);
        sessionStorage.removeItem('hermes_token');
    }

    setEngineConfigured(configured: boolean | null){
        this.engineConfigured.set(configured);
    }

    /** Called after a successful connection so stale expiry notices disappear. */
    markConnected(){
        this.sessionExpired.set(false);
    }

    /** Called by the interceptor when a request is rejected with 401. */
    markExpired(){
        this.clearToken();
        this.sessionExpired.set(true);
    }
}
