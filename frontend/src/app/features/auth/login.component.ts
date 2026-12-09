import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from '../../core/auth/auth.service';
import { ProblemDetail } from '../../core/models/api.model';
import { ThemeService } from '../../core/services/theme.service';
import { UiButtonComponent } from '../../shared/ui/ui-button.component';
import { TurnstileCaptchaComponent } from './turnstile-captcha.component';

/**
 * Pantalla de ingreso (HU-01). Una vez autenticado, la sesion se renueva de
 * forma transparente mientras el refresh token siga vigente, por lo que el
 * usuario no vuelve a pasar por aqui durante su turno.
 */
@Component({
  selector: 'sgai-login',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, UiButtonComponent, RouterLink, TurnstileCaptchaComponent],
  template: `
    <div class="login-shell grid min-h-dvh lg:grid-cols-[1.1fr_1fr]">
      <!-- Panel institucional con la identidad visual de Corporacion Integral de Dialisis -->
      <section class="login-brand-panel relative hidden overflow-hidden p-8 text-white sm:p-10 lg:flex
                      lg:flex-col lg:justify-between">
        <div class="login-brand-glow" aria-hidden="true"></div>
        <div class="login-brand-orbit login-brand-orbit-one" aria-hidden="true"></div>
        <div class="login-brand-orbit login-brand-orbit-two" aria-hidden="true"></div>

        <div class="relative z-10">
          <div class="login-logo-frame inline-flex items-center justify-center">
            <img src="/logo-cid-blanco.png" alt="Corporación Integral de Diálisis"
                 class="login-logo h-auto w-full" />
          </div>

          <div class="mt-10 max-w-lg">
            <span class="login-eyebrow">SISTEMA DE GESTION DE ALMACEN</span>
            <h1 class="mt-5 text-3xl font-semibold leading-tight tracking-tight xl:text-4xl">
              Control de almacen de insumos de hemodialisis
            </h1>
            <p class="mt-5 max-w-md text-sm leading-relaxed text-white/80">
              Trazabilidad por lote, vencimientos bajo control, reposicion a tiempo y kardex
              valorizado en linea para las sedes de Corporacion Integral de Dialisis S.A.C.
            </p>
          </div>
        </div>

        <ul class="relative z-10 space-y-4 text-sm text-white/90">
          @for (punto of beneficios; track punto) {
            <li class="flex items-start gap-3">
              <span class="login-benefit-dot mt-1.5 size-2 shrink-0 rounded-full" aria-hidden="true"></span>
              <span>{{ punto }}</span>
            </li>
          }
        </ul>

        <div class="relative z-10 flex items-center gap-2 text-xs text-white/65">
          <span class="login-footer-mark" aria-hidden="true"></span>
          SGAI-CID v1.0 · Departamento de Sistemas
        </div>
      </section>

      <!-- Formulario de acceso -->
      <section class="login-form-panel flex flex-col justify-center px-5 py-10 sm:px-10">
        <div class="mx-auto w-full max-w-sm animate-[aparecer_.4s_ease-out]">
          <div class="mb-8 flex items-center justify-between">
            <div class="login-mobile-logo-frame lg:hidden">
              <img src="/logo-cid.png" alt="Corporación Integral de Diálisis"
                   class="login-mobile-logo h-auto w-full" />
            </div>
            <button type="button" class="ml-auto rounded-lg p-2 text-fg-muted hover:bg-surface-muted"
                    [attr.aria-label]="tema.tema() === 'dark' ? 'Tema claro' : 'Tema oscuro'"
                    (click)="tema.alternar()">
              @if (tema.tema() === 'dark') {
                <svg class="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                     stroke-width="1.6" stroke-linecap="round">
                  <circle cx="12" cy="12" r="4" />
                  <path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5M17.5 17.5 19 19M19 5l-1.5 1.5M6.5 17.5 5 19" />
                </svg>
              } @else {
                <svg class="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                     stroke-width="1.6" stroke-linecap="round">
                  <path d="M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5Z" />
                </svg>
              }
            </button>
          </div>

          <h2 class="mt-2 text-2xl font-semibold tracking-tight text-fg">
            {{ desafioMfa() ? 'Verificación en dos pasos' : 'Iniciar sesión' }}
          </h2>
          <p class="mt-1.5 text-sm text-fg-muted">
            @if (desafioMfa()) {
              Ingrese el código de seis dígitos de su aplicación autenticadora.
            } @else {
              Use su usuario y contraseña institucionales.
            }
          </p>

          <form class="mt-7 space-y-4" [formGroup]="formulario" (ngSubmit)="ingresar()">
            @if (!desafioMfa()) {
            <label class="block">
              <span class="sgai-label">Usuario o correo</span>
              <input class="login-input" type="text" formControlName="usuario"
                     autocomplete="username" autocapitalize="none" spellcheck="false"
                     placeholder="almacenero.central"
                     [attr.aria-invalid]="invalido('usuario')" />
              @if (invalido('usuario')) {
                <span class="mt-1 block text-xs font-medium text-danger">
                  Ingrese su usuario o correo institucional.
                </span>
              }
            </label>

            <label class="block">
              <span class="sgai-label">Contrasena</span>
              <span class="relative block">
                <input class="login-input pr-11" [type]="verPassword() ? 'text' : 'password'"
                       formControlName="password" autocomplete="current-password"
                       placeholder="••••••••••"
                       [attr.aria-invalid]="invalido('password')" />
                <button type="button"
                        class="absolute right-1 top-1 rounded-lg p-2 text-fg-muted
                               hover:bg-surface-muted"
                        [attr.aria-label]="verPassword() ? 'Ocultar contrasena' : 'Mostrar contrasena'"
                        (click)="verPassword.set(!verPassword())">
                  <svg class="size-5" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                       stroke-width="1.6" stroke-linecap="round">
                    @if (verPassword()) {
                      <path d="M3 3l18 18M10.6 10.6A2 2 0 0 0 12 14a2 2 0 0 0 1.4-.6M9.9 5.2A9.5 9.5 0 0 1 12 5c5 0 9 4.5 9 7 0 .8-.6 2-1.7 3.2M6.5 6.9C4.4 8.4 3 10.5 3 12c0 2.5 4 7 9 7 1 0 2-.2 2.8-.5" />
                    } @else {
                      <path d="M3 12s3.5-7 9-7 9 7 9 7-3.5 7-9 7-9-7-9-7Z" />
                      <circle cx="12" cy="12" r="2.5" />
                    }
                  </svg>
                </button>
              </span>
              @if (invalido('password')) {
                <span class="mt-1 block text-xs font-medium text-danger">
                  Ingrese su contrasena.
                </span>
              }
            </label>

            @if (captchaEnabled()) {
              <div class="space-y-1">
                <span class="sgai-label">Verificación de seguridad</span>
                <sgai-turnstile-captcha [siteKey]="captchaSiteKey()" [resetKey]="captchaReset()"
                                        (tokenChange)="captchaToken.set($event)" />
              </div>
            }
            } @else {
              <label class="block">
                <span class="sgai-label">Código del autenticador</span>
                <input class="login-input" id="codigo-mfa" formControlName="codigoMfa"
                       inputmode="numeric" autocomplete="one-time-code" maxlength="6"
                       pattern="[0-9]{6}" required />
              </label>
              <label class="flex items-center gap-2 text-sm text-fg">
                <input type="checkbox" formControlName="recordarNavegador" />
                Recordar este navegador durante 7 días
              </label>
            }

            @if (mensajeError()) {
              <div class="rounded-lg border border-danger/30 bg-danger-soft px-3 py-2.5
                          text-sm text-danger" role="alert">
                {{ mensajeError() }}
              </div>
            }

            <ui-button variante="corporativo" tipo="submit" [bloque]="true" tamano="lg"
                       [cargando]="enviando()">
              {{ desafioMfa() ? 'Verificar e ingresar' : 'Ingresar' }}
            </ui-button>
            @if (desafioMfa()) {
              <button type="button" class="text-sm underline" [disabled]="enviando()"
                      (click)="volverAlInicio()">Volver al inicio de sesión</button>
            }
          </form>

          <div class="login-security-note mt-6 flex items-start gap-2.5">
            <svg class="mt-0.5 size-4 shrink-0" viewBox="0 0 24 24" fill="none"
                 stroke="currentColor" stroke-width="1.7" stroke-linecap="round"
                 stroke-linejoin="round" aria-hidden="true">
              <rect x="4" y="10" width="16" height="11" rx="2" />
              <path d="M8 10V7a4 4 0 0 1 8 0v3m-4 5v2" />
            </svg>
            <p class="text-xs leading-relaxed text-fg-subtle">
              El acceso es personal y queda registrado en la pista de auditoria. Si olvido su
              contrasena, solicite el reinicio al Departamento de Sistemas.
            </p>
          </div>
          <a routerLink="/login" class="sr-only">Recargar</a>
        </div>
      </section>
    </div>
  `,
  styles: [`
    :host { display: block; min-height: 100dvh; }

    @keyframes aparecer {
      from { opacity: 0; transform: translateY(8px); }
      to { opacity: 1; transform: none; }
    }

    .login-shell { background: #f4f7fc; }

    .login-brand-panel {
      isolation: isolate;
      background: linear-gradient(145deg, #0647b4 0%, #003ca7 48%, #002d7d 100%);
    }

    .login-brand-glow {
      position: absolute;
      z-index: -1;
      inset: 0;
      background:
        radial-gradient(ellipse 52% 42% at 93% 9%, rgb(255 214 0 / 20%), transparent 72%),
        radial-gradient(ellipse 52% 48% at 8% 88%, rgb(36 111 218 / 34%), transparent 70%);
      pointer-events: none;
    }

    .login-brand-orbit {
      position: absolute;
      z-index: -1;
      border: 1px solid rgb(255 214 0 / 16%);
      border-radius: 9999px;
      pointer-events: none;
    }

    .login-brand-orbit-one {
      width: 390px;
      height: 390px;
      top: -210px;
      right: -155px;
    }

    .login-brand-orbit-two {
      width: 520px;
      height: 520px;
      top: -275px;
      right: -220px;
      border-color: rgb(255 255 255 / 9%);
    }

    .login-logo-frame {
      width: min(100%, 340px);
      padding: 0;
      border: 0;
      border-radius: 0;
      background: transparent;
    }

    .login-logo {
      display: block;
      max-width: 100%;
      object-fit: contain;
      filter: drop-shadow(0 5px 14px rgb(0 20 65 / 12%));
    }

    .login-eyebrow,
    .login-form-eyebrow {
      display: inline-flex;
      align-items: center;
      gap: 9px;
      font-size: 0.68rem;
      font-weight: 750;
      letter-spacing: 0.13em;
    }

    .login-eyebrow { color: #ffe36a; }
    .login-eyebrow::before {
      width: 22px;
      height: 2px;
      border-radius: 999px;
      background: #ffd600;
      content: '';
    }

    .login-benefit-dot {
      background: #ffd600;
      box-shadow: 0 0 0 4px rgb(255 214 0 / 12%);
    }

    .login-footer-mark {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: #ffd600;
    }

    .login-form-panel {
      background: #f7f9fd;
    }

    .login-mobile-logo-frame {
      width: min(66vw, 235px);
      padding: 0;
      border: 0;
      border-radius: 0;
      background: transparent;
    }

    .login-mobile-logo { display: block; object-fit: contain; }

    .login-form-eyebrow { color: #003ca7; }
    .login-form-eyebrow::before {
      width: 7px;
      height: 7px;
      border-radius: 2px;
      background: #ffd600;
      content: '';
    }

    .login-input {
      display: block;
      width: 100%;
      border: 1px solid var(--color-border);
      border-radius: 0.625rem;
      background: var(--color-surface);
      padding: 0.625rem 0.75rem;
      color: var(--color-fg);
      font-size: 0.875rem;
      line-height: 1.35rem;
      transition: border-color 150ms ease, box-shadow 150ms ease, background-color 150ms ease;
    }

    .login-input::placeholder { color: var(--color-fg-subtle); }
    .login-input:focus {
      border-color: #003ca7;
      outline: none;
      box-shadow: 0 0 0 3px rgb(0 60 167 / 15%);
    }
    .login-input:disabled {
      cursor: not-allowed;
      background: var(--color-surface-muted);
      color: var(--color-fg-subtle);
    }
    .login-input[aria-invalid='true'] {
      border-color: var(--color-danger);
      box-shadow: 0 0 0 2px rgb(220 38 38 / 10%);
    }

    .login-security-note svg { color: #003ca7; }

    :host-context(.dark) .login-shell { background: #0f172a; }
    :host-context(.dark) .login-form-panel { background: #111b2e; }
    :host-context(.dark) .login-mobile-logo-frame { border-color: #263750; }

    @media (max-width: 1023px) {
      .login-form-panel { min-height: 100dvh; }
    }

    @media (prefers-reduced-motion: reduce) {
      .login-input { transition: none; }
    }
  `],
})
export class LoginComponent implements OnInit {
  protected readonly tema = inject(ThemeService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly beneficios = [
    'Saldo en linea por producto, lote, vencimiento y ubicacion.',
    'Despacho con FEFO: primero el lote que vence antes.',
    'Alertas de reposicion y de vencimiento por tramos.',
    'Kardex valorizado y trazabilidad para inspeccion sanitaria.',
  ];

  protected readonly formulario = this.fb.nonNullable.group({
    usuario: ['', [Validators.required, Validators.maxLength(150)]],
    password: ['', [Validators.required, Validators.maxLength(100)]],
    codigoMfa: [''],
    recordarNavegador: [false],
  });

  protected readonly enviando = signal(false);
  protected readonly verPassword = signal(false);
  protected readonly mensajeError = signal('');
  protected readonly puedeEnviar = computed(() => !this.enviando());
  protected readonly captchaEnabled = signal(false);
  protected readonly captchaSiteKey = signal('');
  protected readonly captchaToken = signal<string | null>(null);
  protected readonly captchaReset = signal(0);
  protected readonly desafioMfa = signal<string | null>(null);

  ngOnInit(): void {
    this.auth.obtenerConfiguracionCaptcha().subscribe({
      next: (config) => {
        this.captchaEnabled.set(config.enabled);
        this.captchaSiteKey.set(config.siteKey ?? '');
      },
      error: () => {
        // Si la configuracion no esta disponible, el servidor rechazara login si CAPTCHA es obligatorio.
        this.captchaEnabled.set(true);
      },
    });
  }

  constructor() {
    if (this.auth.autenticado()) {
      void this.router.navigate(['/dashboard']);
    }
  }

  protected invalido(campo: 'usuario' | 'password'): boolean {
    const control = this.formulario.controls[campo];
    return control.invalid && (control.dirty || control.touched);
  }

  protected ingresar(): void {
    this.mensajeError.set('');
    if (this.enviando()) return;
    const desafio = this.desafioMfa();
    if (desafio) {
      this.verificarCodigo(desafio);
      return;
    }
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();
      return;
    }
    if (this.captchaEnabled() && !this.captchaToken()) {
      this.mensajeError.set('Complete la verificacion de seguridad.');
      return;
    }
    this.enviando.set(true);
    const { usuario, password } = this.formulario.getRawValue();
    this.auth.login({ usuario, password, captchaToken: this.captchaToken() }).subscribe({
      next: (respuesta) => {
        this.enviando.set(false);
        if ('desafioMfa' in respuesta) {
          this.formulario.controls.password.reset();
          this.captchaToken.set(null);
          this.desafioMfa.set(respuesta.desafioMfa);
          requestAnimationFrame(() => document.getElementById('codigo-mfa')?.focus());
          return;
        }
        this.terminarIngreso(respuesta.usuario.debeCambiarPassword);
      },
      error: (error: unknown) => {
        this.enviando.set(false);
        this.mensajeError.set(this.traducir(error));
        this.formulario.controls.codigoMfa.reset();
        if (this.captchaEnabled()) {
          this.captchaToken.set(null);
          this.captchaReset.update(valor => valor + 1);
        }
      },
    });
  }

  private verificarCodigo(desafio: string): void {
    const { codigoMfa, recordarNavegador } = this.formulario.getRawValue();
    if (!/^[0-9]{6}$/.test(codigoMfa)) {
      this.mensajeError.set('Ingrese los seis dígitos del autenticador.');
      return;
    }
    this.enviando.set(true);
    this.auth.verificarMfa(desafio, codigoMfa, recordarNavegador).subscribe({
      next: ({ usuario }) => this.terminarIngreso(usuario.debeCambiarPassword),
      error: (error: unknown) => {
        this.enviando.set(false);
        this.formulario.controls.codigoMfa.reset();
        if (error instanceof HttpErrorResponse && error.error?.codigo === 'MFA_DESAFIO_INVALIDO') {
          this.volverAlInicio();
        }
        this.mensajeError.set(this.traducir(error));
      },
    });
  }

  protected volverAlInicio(): void {
    this.desafioMfa.set(null);
    this.formulario.controls.codigoMfa.reset();
    this.formulario.controls.recordarNavegador.reset();
    this.captchaToken.set(null);
    this.mensajeError.set('');
  }

  private terminarIngreso(debeCambiarPassword: boolean): void {
    this.formulario.reset();
    this.desafioMfa.set(null);
    this.enviando.set(false);
    void this.router.navigateByUrl(debeCambiarPassword ? '/perfil/cambiar-password' : this.auth.usuario()?.configuracionMfaPendiente ? '/perfil/configurar-mfa' : this.retorno());
  }

  /** Vuelve a la pantalla que el usuario intentaba abrir antes de la sesion. */
  private retorno(): string {
    const parametros = new URLSearchParams(window.location.search);
    const retorno = parametros.get('retorno');
    return retorno && retorno.startsWith('/') ? retorno : '/dashboard';
  }

  private traducir(error: unknown): string {
    if (!(error instanceof HttpErrorResponse)) {
      return 'No se pudo conectar con el servidor. Intente nuevamente.';
    }
    const problema = (error.error ?? {}) as ProblemDetail;
    switch (problema.codigo) {
      case 'CUENTA_BLOQUEADA':
        return problema.detail
          ?? 'Cuenta bloqueada temporalmente por intentos fallidos.';
      case 'CUENTA_INACTIVA':
        return 'Su cuenta esta inactiva. Comuniquese con el Departamento de Sistemas.';
      case 'DEMASIADAS_PETICIONES':
        return 'Demasiados intentos desde esta red. Espere un minuto.';
      case 'CREDENCIALES_INVALIDAS':
        return 'Usuario o contrasena incorrectos.';
      case 'MFA_DESAFIO_INVALIDO':
        return 'La verificación venció o la cuenta está bloqueada. Vuelva a iniciar sesión.';
      case 'MFA_INVALIDO':
        return 'Use un código nuevo de su aplicación autenticadora.';
      case 'CAPTCHA_INVALIDO':
        this.captchaToken.set(null);
        return 'No se pudo validar la verificacion. Complete nuevamente el CAPTCHA.';
      default:
        return error.status === 0
          ? 'Sin conexion con el servidor.'
          : 'No se pudo iniciar sesion. Intente nuevamente.';
    }
  }
}
