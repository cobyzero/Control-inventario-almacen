import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { UiCardComponent } from '../../shared/ui/ui-card.component';

interface EstadoMfa {
  disponible: boolean;
  activo: boolean;
}

interface AltaMfa {
  secreto: string;
  cuenta: string;
}

@Component({
  selector: 'sgai-perfil-mfa',
  imports: [ReactiveFormsModule, UiCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-card titulo="Autenticación multifactor">
      @if (estado(); as estadoMfa) {
        @if (estadoMfa.activo) {
          <p>Activa. Al ingresar, el sistema le pedirá el código de su autenticador.</p>
        } @else if (estadoMfa.disponible) {
          <form [formGroup]="formulario" (ngSubmit)="guardar()" class="max-w-lg space-y-3">
            @if (alta(); as configuracion) {
              <p>Agregue una cuenta basada en tiempo en su aplicación autenticadora.
                Use el nombre {{ configuracion.cuenta }} y esta clave durante los próximos 10 minutos.</p>
              <code class="block break-all select-all" id="clave-mfa">{{ configuracion.secreto }}</code>
              <label class="block">
                <span class="sgai-label">Código de seis dígitos</span>
                <input id="confirmar-mfa" class="sgai-input" formControlName="codigo"
                       inputmode="numeric" autocomplete="one-time-code" maxlength="6" required />
              </label>
            }
            <label class="block">
              <span class="sgai-label">Contraseña actual</span>
              <input id="password-mfa" class="sgai-input" formControlName="password"
                     type="password" autocomplete="current-password" required />
            </label>
            <button class="rounded-lg bg-corporativo px-4 py-2 text-white disabled:opacity-50"
                    type="submit" [disabled]="ocupado()">
              {{ alta() ? 'Confirmar y volver a iniciar sesión' : 'Configurar autenticador' }}
            </button>
            @if (alta()) {
              <button class="ml-3 underline" type="button" [disabled]="ocupado()" (click)="cancelar()">
                Reiniciar configuración
              </button>
            }
          </form>
        } @else {
          <p>La configuración de MFA no está disponible. Contacte a Sistemas.</p>
        }
      }
    </ui-card>
  `,
})
export class PerfilMfaComponent {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly estado = signal<EstadoMfa | null>(null);
  protected readonly alta = signal<AltaMfa | null>(null);
  protected readonly ocupado = signal(false);
  protected readonly formulario = this.fb.nonNullable.group({
    password: ['', [Validators.required, Validators.maxLength(100)]],
    codigo: [''],
  });

  constructor() {
    this.api.get<EstadoMfa>('/perfil/mfa').subscribe({
      next: (estado) => this.estado.set(estado),
      error: () => this.estado.set({ disponible: false, activo: false }),
    });
  }

  protected guardar(): void {
    if (this.ocupado() || this.formulario.invalid) return;
    const { password, codigo } = this.formulario.getRawValue();
    this.ocupado.set(true);
    if (this.alta()) {
      this.api.post<void>('/perfil/mfa/confirmar', { password, codigo }).pipe(
        finalize(() => this.ocupado.set(false)),
      ).subscribe({
        next: () => {
          this.cancelar();
          this.auth.limpiarSesion();
          void this.router.navigate(['/login']);
        },
        error: () => this.formulario.controls.codigo.reset(),
      });
      return;
    }
    this.api.post<AltaMfa>('/perfil/mfa/iniciar', { password }).pipe(
      finalize(() => {
        this.ocupado.set(false);
        this.formulario.controls.password.reset();
      }),
    ).subscribe({
      next: (alta) => this.alta.set(alta),
      error: () => this.alta.set(null),
    });
  }

  protected cancelar(): void {
    this.alta.set(null);
    this.formulario.reset();
  }
}
