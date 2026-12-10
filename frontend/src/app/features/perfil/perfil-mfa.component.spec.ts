import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ApiService } from '../../core/http/api.service';
import { PerfilMfaComponent } from './perfil-mfa.component';

describe('PerfilMfaComponent', () => {
  it('muestra las instrucciones SHA-256 y genera un QR al iniciar una inscripción', async () => {
    const post = jasmine.createSpy('post').and.returnValue(of({
      secreto: 'GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA',
      cuenta: 'prueba',
      desafio: 'desafio-de-prueba',
      algoritmo: 'SHA256',
    }));
    TestBed.configureTestingModule({
      imports: [PerfilMfaComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { usuario: () => null } },
        { provide: ApiService, useValue: { get: () => of({ disponible: true, activo: false }), post } },
      ],
    });
    const fixture = TestBed.createComponent(PerfilMfaComponent);
    fixture.detectChanges();
    const vista: HTMLElement = fixture.nativeElement;
    const campo = vista.querySelector<HTMLInputElement>('#password-mfa')!;
    campo.value = 'clave-de-prueba';
    campo.dispatchEvent(new Event('input'));
    vista.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(post).toHaveBeenCalledOnceWith('/perfil/mfa/iniciar', { password: 'clave-de-prueba' });
    expect(vista.querySelector('details')?.textContent).toContain('SHA256');
    expect(vista.querySelector('img')?.getAttribute('src')).toMatch(/^data:image\/png;base64,/);
    expect(vista.querySelector('#password-mfa')).toBeNull();
  });
});
