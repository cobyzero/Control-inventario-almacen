import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { LoginComponent } from './login.component';

describe('LoginComponent al iniciar', () => {
  const auth = jasmine.createSpyObj<AuthService>('AuthService', [
    'autenticado', 'obtenerConfiguracionCaptcha',
  ]);

  beforeEach(() => {
    auth.autenticado.calls.reset();
    auth.obtenerConfiguracionCaptcha.calls.reset();
    TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    });
  });

  it('redirige una sesión activa al tablero sin consultar CAPTCHA', () => {
    auth.autenticado.and.returnValue(true);
    const navegar = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    TestBed.createComponent(LoginComponent).detectChanges();
    expect(navegar).toHaveBeenCalledOnceWith(['/dashboard']);
    expect(auth.obtenerConfiguracionCaptcha).not.toHaveBeenCalled();
  });

  it('carga la configuración de CAPTCHA para una sesión nueva', () => {
    auth.autenticado.and.returnValue(false);
    auth.obtenerConfiguracionCaptcha.and.returnValue(of({ enabled: false, siteKey: null }));
    const navegar = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    TestBed.createComponent(LoginComponent).detectChanges();
    expect(auth.obtenerConfiguracionCaptcha).toHaveBeenCalledTimes(1);
    expect(navegar).not.toHaveBeenCalled();
  });
});
