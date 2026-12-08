import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { toDataURL } from 'qrcode';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { UiCardComponent } from '../../shared/ui/ui-card.component';
import { UiButtonComponent } from '../../shared/ui/ui-button.component';

interface EstadoMfa {
  disponible: boolean;
  activo: boolean;
}

interface AltaMfa {
  secreto: string;
  cuenta: string;
}

const EMISOR_MFA = 'SGAI-CID';

@Component({
  selector: 'sgai-perfil-mfa',
  imports: [ReactiveFormsModule, UiButtonComponent, UiCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-card titulo="Autenticación multifactor">
      @if (estado(); as estadoMfa) {
        @if (estadoMfa.activo) {
          <p>Activa. Puede recordar su navegador durante siete días al verificar su código.</p>
        } @else if (estadoMfa.disponible) {
          <form [formGroup]="formulario" (ngSubmit)="guardar()" class="max-w-lg space-y-3">
            @if (alta(); as configuracion) {
              @if (codigoQr(); as imagenQr) {
                <p>Escanee este código con su aplicación autenticadora y confirme el alta en 10 minutos.</p>
                <img [src]="imagenQr" width="224" height="224" class="rounded-lg bg-white"
                     alt="Código QR para agregar SGAI-CID a su aplicación autenticadora" />
              } @else {
                <p>Use la clave manual para agregar su cuenta y confirme el alta en 10 minutos.</p>
              }
              <details [open]="!codigoQr()">
                <summary class="cursor-pointer">Ingresar clave manualmente</summary>
                <p class="mt-2">Agregue una cuenta basada en tiempo con el nombre {{ configuracion.cuenta }}.</p>
                <code class="block break-all select-all" id="clave-mfa">{{ configuracion.secreto }}</code>
              </details>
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
            <ui-button variante="corporativo" tipo="submit" [cargando]="ocupado()">
              {{ alta() ? 'Confirmar y volver a iniciar sesión' : 'Configurar autenticador' }}
            </ui-button>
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
  protected readonly codigoQr = signal<string | null>(null);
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
      next: (alta) => {
        this.alta.set(alta);
        void this.generarQr(alta);
      },
      error: () => this.alta.set(null),
    });
  }

  protected cancelar(): void {
    this.alta.set(null);
    this.codigoQr.set(null);
    this.formulario.reset();
  }

  private async generarQr(alta: AltaMfa): Promise<void> {
    const etiqueta = `${encodeURIComponent(EMISOR_MFA)}:${encodeURIComponent(alta.cuenta)}`;
    const parametros = new URLSearchParams({
      secret: alta.secreto,
      issuer: EMISOR_MFA,
      algorithm: 'SHA1',
      digits: '6',
      period: '30',
    });
    try {
      const imagen = await toDataURL(`otpauth://totp/${etiqueta}?${parametros}`, { width: 224 });
      if (this.alta() === alta) {
        this.codigoQr.set(imagen);
      }
    } catch {
      // La clave manual sigue visible si el navegador no puede generar la imagen.
    }
  }
}
