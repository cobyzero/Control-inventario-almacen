import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ApiService } from '../../core/http/api.service';
import { UiPageHeaderComponent } from '../../shared/ui/ui-page-header.component';

type Enlaces = Partial<Record<'sonar' | 'qallpameet', string | null>>;

@Component({
  selector: 'sgai-aplicaciones',
  imports: [UiPageHeaderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-page-header titulo="Aplicaciones" descripcion="Accesos para la administración del sistema." />
    @if (enlaces(); as urls) {
      <ul class="grid max-w-3xl gap-4 sm:grid-cols-2">
        @for (app of aplicaciones; track app.id) {
          <li class="flex flex-col items-start gap-4 rounded-xl border border-border bg-surface p-5 shadow-sm">
            <span class="grid size-16 place-items-center rounded-xl bg-brand-700 text-white">
              <svg class="size-9" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                   stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path [attr.d]="app.icono" />
              </svg>
            </span>
            <div class="flex-1">
              <h2 class="text-lg font-semibold text-fg">{{ app.nombre }}</h2>
              <p class="mt-1 text-sm text-fg-muted">{{ app.descripcion }}</p>
              @if (app.id === 'sonar' && esLocal(urls.sonar)) {
                <p class="mt-2 text-xs text-fg-muted">Disponible en la computadora donde está ejecutándose Docker.</p>
              }
            </div>
            @if (urls[app.id]; as url) {
              <a [href]="url" target="_blank" rel="noopener noreferrer"
                 class="rounded-lg border border-border px-3 py-2 text-sm font-semibold text-fg
                        transition-colors hover:bg-surface-muted">
                Abrir {{ app.nombre }} <span aria-hidden="true">↗</span>
                <span class="sr-only"> (nueva pestaña)</span>
              </a>
            } @else {
              <span class="text-sm text-fg-muted">Dirección pendiente de configurar</span>
            }
          </li>
        }
      </ul>
    } @else {
      <p role="status" class="text-sm text-fg-muted">{{ estado() }}</p>
    }
  `,
})
export class AplicacionesComponent {
  protected readonly enlaces = signal<Enlaces | null>(null);
  protected readonly estado = signal('Cargando aplicaciones…');
  protected readonly aplicaciones = [
    { id: 'qallpameet', nombre: 'Qallpameet', descripcion: 'Reuniones y videollamadas.',
      icono: 'M3 7h12v10H3zM15 10l6-3v10l-6-3' },
    { id: 'sonar', nombre: 'SonarQube', descripcion: 'Resultados de calidad y seguridad del código.',
      icono: 'M4 11a9 9 0 0 0 9 9M7 11a6 6 0 0 0 6 6M10 11a3 3 0 0 0 3 3M11 4a9 9 0 0 1 9 9M11 7a6 6 0 0 1 6 6' },
  ] as const;

  constructor() {
    inject(ApiService).get<Enlaces>('/aplicaciones').subscribe({
      next: (enlaces) => this.enlaces.set(enlaces),
      error: () => this.estado.set('No se pudieron cargar las aplicaciones. Vuelva a abrir el apartado.'),
    });
  }

  protected esLocal(url?: string | null): boolean {
    return !!url && ['localhost', '127.0.0.1', '[::1]'].includes(new URL(url).hostname);
  }
}
