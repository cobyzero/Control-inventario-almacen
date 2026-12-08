import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, EventEmitter,
         Input, OnChanges, OnDestroy, Output, SimpleChanges, ViewChild } from '@angular/core';

interface TurnstileApi {
  render(container: HTMLElement, options: {
    sitekey: string;
    callback: (token: string) => void;
    'expired-callback': () => void;
    'error-callback': () => void;
    theme?: 'light' | 'dark' | 'auto';
  }): string;
  remove(widgetId: string): void;
  reset(widgetId: string): void;
}

declare global {
  interface Window {
    turnstile?: TurnstileApi;
  }
}

/** Componente aislado para Cloudflare Turnstile; el backend siempre verifica el token. */
@Component({
  selector: 'sgai-turnstile-captcha',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: '<div #contenedor class="min-h-[65px]" aria-label="Verificación de seguridad"></div>',
})
export class TurnstileCaptchaComponent implements AfterViewInit, OnChanges, OnDestroy {
  @Input({ required: true }) siteKey = '';
  @Input() resetKey = 0;
  @Output() readonly tokenChange = new EventEmitter<string | null>();
  @ViewChild('contenedor', { static: true }) private readonly contenedor!: ElementRef<HTMLElement>;

  private widgetId: string | null = null;
  private resetKeyAnterior = 0;
  private static scriptPromise: Promise<void> | null = null;

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['resetKey'] && !changes['resetKey'].firstChange
        && this.resetKey !== this.resetKeyAnterior) {
      this.resetKeyAnterior = this.resetKey;
      if (this.widgetId && window.turnstile) {
        window.turnstile.reset(this.widgetId);
        this.tokenChange.emit(null);
      }
    }
  }

  ngAfterViewInit(): void {
    void this.cargarApi().then(() => this.renderizar()).catch(() => {
      TurnstileCaptchaComponent.scriptPromise = null;
      this.tokenChange.emit(null);
    });
  }

  ngOnDestroy(): void {
    if (this.widgetId && window.turnstile) {
      window.turnstile.remove(this.widgetId);
    }
  }

  private cargarApi(): Promise<void> {
    if (window.turnstile) return Promise.resolve();
    if (TurnstileCaptchaComponent.scriptPromise) return TurnstileCaptchaComponent.scriptPromise;

    TurnstileCaptchaComponent.scriptPromise = new Promise<void>((resolve, reject) => {
      const existente = document.getElementById('cloudflare-turnstile-script') as HTMLScriptElement | null;
      if (existente) {
        existente.addEventListener('load', () => resolve(), { once: true });
        existente.addEventListener('error', () => reject(new Error('No se pudo cargar Turnstile')), { once: true });
        if (window.turnstile) resolve();
        return;
      }
      const script = document.createElement('script');
      script.id = 'cloudflare-turnstile-script';
      script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
      script.async = true;
      script.defer = true;
      script.onload = () => resolve();
      script.onerror = () => reject(new Error('No se pudo cargar Turnstile'));
      document.head.appendChild(script);
    });
    return TurnstileCaptchaComponent.scriptPromise;
  }

  private renderizar(): void {
    if (!window.turnstile || !this.siteKey || !this.contenedor?.nativeElement) {
      this.tokenChange.emit(null);
      return;
    }
    this.widgetId = window.turnstile.render(this.contenedor.nativeElement, {
      sitekey: this.siteKey,
      theme: 'auto',
      callback: (token) => this.tokenChange.emit(token),
      'expired-callback': () => this.tokenChange.emit(null),
      'error-callback': () => this.tokenChange.emit(null),
    });
  }
}
