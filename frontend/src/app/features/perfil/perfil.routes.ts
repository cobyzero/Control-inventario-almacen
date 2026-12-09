import { Routes } from '@angular/router';
import { cambioPasswordGuard } from '../../core/guards/cambio-password.guard';

export const PERFIL_ROUTES: Routes = [
  {
    path: '',
    canActivate: [cambioPasswordGuard],
    title: 'Mi perfil · SGAI-CID',
    loadComponent: () => import('./perfil.component').then((m) => m.PerfilComponent),
  },
  {
    path: 'cambiar-password',
    title: 'Cambiar contrasena · SGAI-CID',
    loadComponent: () =>
      import('./cambiar-password.component').then((m) => m.CambiarPasswordComponent),
  },
];
