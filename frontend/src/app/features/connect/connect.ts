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
  private session= inject(SessionStore);
  private router= inject(Router);

  tokenInput= signal('');
  errorMsg= signal<String | null>(null);
  isLoading= signal(false);

  onConnect(){
    const token= this.tokenInput().trim();
    if(!token) return;

    this.isLoading.set(true);
    this.errorMsg.set(null);

    this.api.checkStatus(token).subscribe({
      next: ()=>{
        this.session.setToken(token);
        this.router.navigate(['/']);
      },
      error: (err)=>{
        this.isLoading.set(false);
        this.errorMsg.set('Failed connection. Verify the token or the server.');
      }
    });
  }
}
