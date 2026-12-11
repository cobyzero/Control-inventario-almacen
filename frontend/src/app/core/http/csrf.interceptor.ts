import { HttpBackend, HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { finalize, shareReplay, switchMap } from 'rxjs';

interface TokenCsrf {
  cabecera: string;
  token: string;
}

// Las primeras escrituras concurrentes comparten la obtención de la cookie.
let solicitud: ReturnType<typeof solicitar> | undefined;

function solicitar(backend: HttpBackend) {
  return new HttpClient(backend).get<TokenCsrf>('/api/v1/auth/csrf').pipe(
    finalize(() => { solicitud = undefined; }),
    shareReplay({ bufferSize: 1, refCount: true }),
  );
}

export const csrfInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith('/api/v1/') || ['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(req.method)) {
    return next(req);
  }
  const backend = inject(HttpBackend);
  solicitud ??= solicitar(backend);
  return solicitud.pipe(switchMap(({ cabecera, token }) =>
    next(req.clone({ setHeaders: { [cabecera]: token } }))));
};
