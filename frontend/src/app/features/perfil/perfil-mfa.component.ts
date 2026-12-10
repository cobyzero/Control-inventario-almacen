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
  desafio: string;
  algoritmo: 'SHA1' | 'SHA256';
}

const EMISOR_MFA = 'SGAI-CID';

@Component({
  selector: 'sgai-perfil-mfa',
  imports: [ReactiveFormsModule, UiButtonComponent, UiCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto w-full" [class.max-w-2xl]="primerAcceso()"
             [class.px-4]="primerAcceso()" [class.py-10]="primerAcceso()">
      <ui-card titulo="Autenticación multifactor">
        @if (estado(); as estadoMfa) {
          @if (estadoMfa.activo) {
            <p class="rounded-lg border border-border bg-surface-muted p-4">
              <strong>Autenticador activo.</strong>
              Puede recordar este navegador durante siete días al verificar su código.
            </p>
          } @else if (estadoMfa.disponible) {
            <ol aria-label="Pasos de configuración"
                class="mb-6 grid gap-2 text-sm font-medium sm:grid-cols-3">
              @for (paso of pasos; track paso; let i = $index) {
                <li class="flex items-center gap-2 rounded-lg border border-border px-3 py-2"
                    [class.bg-surface-muted]="i <= pasoActual()"
                    [attr.aria-current]="i === pasoActual() ? 'step' : null">
                  <span class="grid size-6 shrink-0 place-items-center rounded-full border border-border text-xs">
                    {{ i < pasoActual() ? '✓' : i + 1 }}
                  </span>
                  <span [class.font-semibold]="i === pasoActual()">{{ paso }}</span>
                </li>
              }
            </ol>

            <form [formGroup]="formulario" (ngSubmit)="guardar()">
              <div class="mx-auto grid max-w-xl gap-5">
                @if (alta(); as configuracion) {
                  <div class="min-w-0 rounded-2xl border border-border bg-surface-muted px-4 py-6 text-center sm:px-8">
                    <h2 class="font-semibold">Escanee el QR</h2>
                    <p class="mt-1 text-sm text-fg-muted">
                      Abra su aplicación autenticadora, agregue una cuenta y elija escanear un código QR.
                    </p>
                    @if (codigoQr(); as imagenQr) {
                      <img [src]="imagenQr" width="224" height="224"
                           class="mx-auto my-5 block h-auto max-w-full rounded-xl border border-border bg-white shadow-sm"
                           alt="Código QR para agregar SGAI-CID a su aplicación autenticadora" />
                    } @else if (generandoQr()) {
                      <p class="py-6 text-sm text-fg-muted" role="status">Generando código QR…</p>
                    }
                    <details [open]="!codigoQr() && !generandoQr()" class="mx-auto mt-3 max-w-sm text-sm">
                      <summary class="cursor-pointer font-medium underline">Ingresar clave manualmente</summary>
                      <p class="mt-2">Agregue la cuenta {{ configuracion.cuenta }} con {{ configuracion.algoritmo }}, seis dígitos y 30 segundos.</p>
                      <code class="mt-2 block break-all select-all rounded-md border border-border p-2"
                            id="clave-mfa">{{ configuracion.secreto }}</code>
                    </details>
                  </div>
                }

                <div class="min-w-0 space-y-4 rounded-xl border border-border p-4 sm:p-5">
                  @if (alta()) {
                    <div>
                      <h2 class="font-semibold">Verifique su autenticador</h2>
                      <p class="mt-1 text-sm text-fg-muted">
                        Ingrese el código de seis dígitos que muestra su aplicación.
                        La configuración vence a los 10 minutos.
                      </p>
                    </div>
                    <label class="block">
                      <span class="sgai-label">Código de seis dígitos</span>
                      <input id="confirmar-mfa" class="sgai-input font-mono tracking-widest"
                             formControlName="codigo" inputmode="numeric"
                             autocomplete="one-time-code" maxlength="6" placeholder="000000" required />
                    </label>
                  } @else {
                    <div>
                      <h2 class="font-semibold">Confirme su contraseña</h2>
                      <p class="mt-1 text-sm text-fg-muted">
                        Tenga a mano su teléfono con una aplicación autenticadora para escanear el QR.
                      </p>
                    </div>
                  }
                  @if (!alta()) {
                    <label class="block">
                      <span class="sgai-label">Contraseña actual</span>
                      <input id="password-mfa" class="sgai-input" formControlName="password"
                             type="password" autocomplete="current-password" required />
                    </label>
                  }
                  <div class="flex flex-wrap items-center gap-3">
                    <ui-button variante="corporativo" tipo="submit" [cargando]="ocupado()">
                      {{ alta() ? 'Activar autenticador' : 'Generar código QR' }}
                    </ui-button>
                    @if (alta()) {
                      <button class="text-sm underline" type="button" [disabled]="ocupado()" (click)="cancelar()">
                        Reiniciar configuración
                      </button>
                    }
                  </div>
                  @if (alta()) {
                    <p class="text-xs text-fg-muted">Al activarlo, vuelva a iniciar sesión con un código nuevo.</p>
                  }
                </div>
              </div>
            </form>
          } @else {
            <p role="status">La configuración de MFA no está disponible. Contacte a Sistemas.</p>
          }
        } @else {
          <p class="text-sm text-fg-muted" role="status">Cargando el estado del autenticador…</p>
        }
      </ui-card>
    </section>
  `,
})
export class PerfilMfaComponent {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly primerAcceso = () => !!this.auth.usuario()?.configuracionMfaPendiente;
  protected readonly pasos = ['Confirmar contraseña', 'Escanear QR', 'Verificar código'];
  protected readonly generandoQr = signal(false);
  protected pasoActual(): number {
    if (!this.alta()) return 0;
    return this.formulario.controls.codigo.value ? 2 : 1;
  }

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
    const alta = this.alta();
    if (alta) {
      this.api.post<void>('/perfil/mfa/confirmar', { desafio: alta.desafio, codigo }).pipe(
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
        this.formulario.controls.codigo.addValidators([Validators.required, Validators.pattern(/^[0-9]{6}$/)]);
        this.formulario.controls.codigo.updateValueAndValidity();
        this.formulario.controls.password.disable();
        this.alta.set(alta);
        void this.generarQr(alta);
      },
      error: () => this.alta.set(null),
    });
  }

  protected cancelar(): void {
    this.alta.set(null);
    this.codigoQr.set(null);
    this.generandoQr.set(false);
    this.formulario.controls.password.enable();
    this.formulario.controls.codigo.clearValidators();
    this.formulario.reset();
  }

  private async generarQr(alta: AltaMfa): Promise<void> {
    this.generandoQr.set(true);
    const etiqueta = `${encodeURIComponent(EMISOR_MFA)}:${encodeURIComponent(alta.cuenta)}`;
    const parametros = new URLSearchParams({
      secret: alta.secreto,
      issuer: EMISOR_MFA,
      algorithm: alta.algoritmo,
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
    } finally {
      if (this.alta() === alta) this.generandoQr.set(false);
    }
  }
}
