import { Routes } from '@angular/router';
import { ShellComponent } from './layout/shell/shell';
import { authGuard } from './core/auth.guard';

export const routes: Routes = [
  {
    path: 'connect',
    loadComponent: () => import('./features/connect/connect').then(m => m.ConnectComponent)
  },
  {
    path: '',
    component: ShellComponent,
    canActivate: [authGuard],
    children: [
      {
        path: '',
        loadComponent: () => import('./features/dashboard/dashboard').then(m => m.DashboardComponent)
      },
      {
        path: 'import',
        loadComponent: () => import('./features/import/import').then(m => m.ImportComponent)
      },
      {
        // ⚠️ C'EST CETTE LIGNE QUI MANQUE PROBABLEMENT
        path: 'review/:id', 
        loadComponent: () => import('./features/review/review').then(m => m.ReviewComponent)
      }
    ]
  },
  { path: '**', redirectTo: '' }
];