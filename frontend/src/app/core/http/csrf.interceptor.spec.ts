import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { csrfInterceptor } from './csrf.interceptor';

describe('csrfInterceptor', () => {
  const rutaToken = '/api/v1/auth/csrf';
  const cabecera = 'X-XSRF-TOKEN';
  let cliente: HttpClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([csrfInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    cliente = TestBed.inject(HttpClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('omite la obtención del token para lecturas y URLs externas', () => {
    cliente.get('/api/v1/perfil').subscribe();
    cliente.post('https://example.test/operacion', {}).subscribe();
    http.expectNone(rutaToken);
    http.expectOne('/api/v1/perfil').flush({});
    const externa = http.expectOne('https://example.test/operacion');
    expect(externa.request.headers.has(cabecera)).toBeFalse();
    externa.flush({});
  });

  it('comparte una obtención para escrituras simultáneas y envía el token en ambas', () => {
    cliente.post('/api/v1/almacenes', { nombre: 'Prueba' }).subscribe();
    cliente.delete('/api/v1/almacenes/5').subscribe();
    http.expectNone('/api/v1/almacenes');
    http.expectNone('/api/v1/almacenes/5');
    http.expectOne({ method: 'GET', url: rutaToken }).flush({ cabecera, token: 'mascarado' });
    for (const url of ['/api/v1/almacenes', '/api/v1/almacenes/5']) {
      const escritura = http.expectOne(url);
      expect(escritura.request.headers.get(cabecera)).toBe('mascarado');
      escritura.flush({});
    }
  });

  it('impide la escritura si falla la obtención y permite reintentar después', () => {
    const ruta = '/api/v1/auth/login';
    const fallo = jasmine.createSpy('fallo');
    cliente.post(ruta, {}).subscribe({ error: fallo });
    http.expectOne(rutaToken).flush({}, { status: 503, statusText: 'Unavailable' });
    http.expectNone(ruta);
    expect(fallo).toHaveBeenCalledTimes(1);

    cliente.post(ruta, {}).subscribe();
    http.expectOne(rutaToken).flush({ cabecera, token: 'nuevo' });
    const escritura = http.expectOne(ruta);
    expect(escritura.request.headers.get(cabecera)).toBe('nuevo');
    escritura.flush({});
  });
});
