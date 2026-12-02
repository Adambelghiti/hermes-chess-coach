import { Component, inject } from '@angular/core';
import { RouterOutlet, RouterLink, RouterLinkActive, Router } from '@angular/router';
import { SessionStore } from '../../state/session.store';

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class ShellComponent {
  public session = inject(SessionStore);
  private router = inject(Router);

  logout() {
    this.session.clearToken();
    this.session.markConnected();
    this.router.navigate(['/connect']);
  }
}
