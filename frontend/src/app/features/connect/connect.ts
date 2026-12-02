import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { CoachApiService } from '../../api/coach-api.service';
import { SessionStore } from '../../state/session.store';

@Component({
  selector: 'app-connect',
  imports: [FormsModule],
  templateUrl: './connect.html',
  styleUrl: './connect.scss',
})
export class ConnectComponent {
  private api= inject(CoachApiService);
  public session= inject(SessionStore);
  private router= inject(Router);

  tokenInput= signal('');
  errorMsg= signal<string | null>(null);
  isLoading= signal(false);

  onConnect(){
    const token= this.tokenInput().trim();
    if(!token) return;

    this.isLoading.set(true);
    this.errorMsg.set(null);

    // The status probe is authenticated too, and the interceptor reads the
    // token from the store. Persist it first so the probe can carry it, then
    // roll back if the server rejects it.
    const previous= this.session.token();
    this.session.setToken(token);

    this.api.checkStatus().subscribe({
      next: (status)=>{
        this.session.setEngineConfigured(
          typeof status.engine === 'string' ? status.engine === 'CONFIGURED' : null,
        );
        this.session.markConnected();
        this.isLoading.set(false);
        this.router.navigate(['/']);
      },
      error: ()=>{
        if(previous) this.session.setToken(previous);
        else this.session.clearToken();
        this.isLoading.set(false);
        this.errorMsg.set('Failed connection. Verify the token or the server.');
      }
    });
  }
}
