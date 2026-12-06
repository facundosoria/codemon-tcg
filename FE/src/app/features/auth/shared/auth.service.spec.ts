import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { Router } from '@angular/router';

import { AuthService, ACCESS_TOKEN_KEY, REFRESH_TOKEN_KEY, REMEMBERED_USERNAME_KEY, SESSION_ID_KEY } from './auth.service';
import { AuthResponse, LoginResponse, LoginResponseChallenge, LoginResponseTokens, User } from './auth.models';

function buildMockToken(expOffset = 3600): string {
  const payload = btoa(
    JSON.stringify({ sub: '1', exp: Math.floor(Date.now() / 1000) + expOffset })
  );
  return `eyJhbGciOiJIUzI1NiJ9.${payload}.sig`;
}

const MOCK_USER: User = {
  id: 1,
  username: 'hernan',
  email: 'hernan@codemon.com',
  avatarUrl: null,
  emailVerified: true,
  twoFactorEnabled: false,
  virtualCurrencyBalance: 500,
  skillRating: 1000,
  wins: 0,
  losses: 0,
  draws: 0,
  experienceTotal: 0,
  accountLevel: 1,
  league: 'BRONZE',
};

const MOCK_AUTH_RESPONSE: AuthResponse = {
  accessToken: buildMockToken(),
  refreshToken: 'refresh-token-123',
  expiresIn: 900000,
};

const MOCK_LOGIN_RESPONSE: LoginResponseTokens = {
  requires2FA: false,
  accessToken: buildMockToken(),
  refreshToken: 'refresh-token-123',
  expiresIn: 900000,
};

const MOCK_2FA_RESPONSE: LoginResponseChallenge = {
  requires2FA: true,
  verificationToken: 'tok-abc',
};

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        AuthService,
      ],
    });

    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.match(() => true);
    localStorage.clear();
    sessionStorage.clear();
  });

  // ── login_persiste_token_en_localStorage ─────────────────────────────────

  it('login_persiste_token_en_localStorage', fakeAsync(() => {
    // Given
    const loginCredentials = { usernameOrEmail: 'hernan', password: 'pass1234', rememberMe: false };

    // When
    let result: LoginResponse | undefined;
    service.login(loginCredentials).subscribe((r) => { result = r; });

    httpMock.expectOne('/api/auth/login').flush(MOCK_LOGIN_RESPONSE);
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    // Then
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).not.toBeNull();
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBe('refresh-token-123');
    expect(result).toEqual(MOCK_LOGIN_RESPONSE);
  }));

  // ── login_popula_currentUser_con_datos_del_servidor ──────────────────────

  it('login_popula_currentUser_con_datos_del_servidor', fakeAsync(() => {
    // Given
    let currentUser: User | null | undefined;
    service.currentUser$.subscribe((u) => { currentUser = u; });

    // When
    service.login({ usernameOrEmail: 'hernan', password: 'pass1234', rememberMe: false }).subscribe();

    httpMock.expectOne('/api/auth/login').flush(MOCK_LOGIN_RESPONSE);
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    // Then
    expect(currentUser?.username).toBe('hernan');
    expect(currentUser?.id).toBe(1);
  }));

  // ── register_popula_currentUser_con_datos_del_servidor ───────────────────

  it('register_popula_currentUser_con_datos_del_servidor', fakeAsync(() => {
    // Given
    const registerBody = {
      message: 'User registered successfully',
      accessToken: buildMockToken(),
      refreshToken: 'refresh-register-456',
      expiresIn: 900000,
    };
    let currentUser: User | null | undefined;
    service.currentUser$.subscribe((u) => { currentUser = u; });

    // When
    service.register({
      username: 'hernan',
      email: 'hernan@codemon.com',
      password: 'pass1234',
      confirmPassword: 'pass1234',
    }).subscribe();

    httpMock.expectOne('/api/auth/register').flush(registerBody, { status: 201, statusText: 'Created' });
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    // Then
    expect(currentUser?.username).toBe('hernan');
    expect(localStorage.getItem(SESSION_ID_KEY)).not.toBeNull();
  }));

  it('storage_session_id_difiere_modal_hasta_que_documento_recupera_foco', () => {
    // Given
    service.setCurrentUser(MOCK_USER);
    let hasFocus = false;
    spyOnProperty(document, 'visibilityState', 'get').and.returnValue('visible');
    spyOn(document, 'hasFocus').and.callFake(() => hasFocus);

    // When
    window.dispatchEvent(new StorageEvent('storage', {
      key: SESSION_ID_KEY,
      newValue: 'otra-sesion',
    }));

    // Then: no interrumpe mientras el usuario está en la barra de direcciones u otra pestaña
    expect(service.sessionDisplacedByTab()).toBeFalse();

    // When: al volver a esta pestaña, se muestra el desplazamiento pendiente
    hasFocus = true;
    window.dispatchEvent(new Event('focus'));

    // Then
    expect(service.sessionDisplacedByTab()).toBeTrue();
  });

  it('storage_session_id_muestra_modal_si_documento_esta_activo', () => {
    // Given
    service.setCurrentUser(MOCK_USER);
    spyOnProperty(document, 'visibilityState', 'get').and.returnValue('visible');
    spyOn(document, 'hasFocus').and.returnValue(true);

    // When
    window.dispatchEvent(new StorageEvent('storage', {
      key: SESSION_ID_KEY,
      newValue: 'otra-sesion',
    }));

    // Then
    expect(service.sessionDisplacedByTab()).toBeTrue();
  });

  // ── login_mantiene_sesion_si_getMe_falla ─────────────────────────────────

  it('login_mantiene_sesion_si_getMe_falla', fakeAsync(() => {
    // Given
    let emittedError = false;
    let result: LoginResponse | undefined;
    service.login({ usernameOrEmail: 'hernan', password: 'pass1234', rememberMe: false }).subscribe({
      next: (r) => { result = r; },
      error: () => { emittedError = true; },
    });

    // When
    httpMock.expectOne('/api/auth/login').flush(MOCK_LOGIN_RESPONSE);
    httpMock.expectOne('/api/users/me').flush({ error: 'Internal Server Error' }, { status: 500, statusText: 'Internal Server Error' });
    tick();

    // Then — login completa exitosamente a pesar del error en getMe
    expect(emittedError).toBeFalse();
    expect(result).toEqual(MOCK_LOGIN_RESPONSE);
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).not.toBeNull();
  }));

  // ── getMe_hace_GET_a_users_me ────────────────────────────────────────────

  it('getMe_hace_GET_a_users_me', fakeAsync(() => {
    // Given
    localStorage.setItem(ACCESS_TOKEN_KEY, buildMockToken());
    let result: User | undefined;

    // When
    service.getMe().subscribe((u) => { result = u; });

    const req = httpMock.expectOne('/api/users/me');
    expect(req.request.method).toBe('GET');
    req.flush(MOCK_USER);
    tick();

    // Then
    expect(result?.username).toBe('hernan');
  }));

  // ── isAuthenticated_falso_con_token_expirado ──────────────────────────────

  it('isAuthenticated_falso_con_token_expirado', () => {
    // Given: token with exp in the past
    localStorage.setItem(ACCESS_TOKEN_KEY, buildMockToken(-100));

    // When / Then
    expect(service.isAuthenticated()).toBeFalse();
  });

  it('isAuthenticated_verdadero_con_token_valido', () => {
    // Given
    localStorage.setItem(ACCESS_TOKEN_KEY, buildMockToken(3600));

    // When / Then
    expect(service.isAuthenticated()).toBeTrue();
  });

  // ── rememberMe_true_guarda_username_aunque_requiera_2FA ──────────────────

  it('rememberMe_true_guarda_username_aunque_requiera_2FA', fakeAsync(() => {
    // Given
    const loginCredentials = { usernameOrEmail: 'otra-cuenta', password: 'pass1234', rememberMe: true };

    // When
    service.login(loginCredentials).subscribe();
    httpMock.expectOne('/api/auth/login').flush(MOCK_2FA_RESPONSE);
    tick();

    // Then — username guardado aunque el login no haya completado (2FA pendiente)
    expect(localStorage.getItem(REMEMBERED_USERNAME_KEY)).toBe('otra-cuenta');
  }));

  // ── rememberMe_false_limpia_username_aunque_requiera_2FA ─────────────────

  it('rememberMe_false_limpia_username_aunque_requiera_2FA', fakeAsync(() => {
    // Given — hay un username previo guardado
    localStorage.setItem(REMEMBERED_USERNAME_KEY, 'cuenta-anterior');
    const loginCredentials = { usernameOrEmail: 'otra-cuenta', password: 'pass1234', rememberMe: false };

    // When
    service.login(loginCredentials).subscribe();
    httpMock.expectOne('/api/auth/login').flush(MOCK_2FA_RESPONSE);
    tick();

    // Then — username previo eliminado aunque el login requiera 2FA
    expect(localStorage.getItem(REMEMBERED_USERNAME_KEY)).toBeNull();
  }));

  // ── rememberMe_cambia_cuenta_actualiza_username_guardado ─────────────────

  it('rememberMe_cambia_cuenta_actualiza_username_guardado', fakeAsync(() => {
    // Given — primera cuenta recordada
    localStorage.setItem(REMEMBERED_USERNAME_KEY, 'mi-email@codemon.com');

    // When — login con otra cuenta y rememberMe=true
    service.login({ usernameOrEmail: 'otra-cuenta', password: 'pass1234', rememberMe: true }).subscribe();
    httpMock.expectOne('/api/auth/login').flush(MOCK_LOGIN_RESPONSE);
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    // Then — username actualizado al de la nueva cuenta
    expect(localStorage.getItem(REMEMBERED_USERNAME_KEY)).toBe('otra-cuenta');
  }));

  // ── logout_limpia_localStorage_y_navega ──────────────────────────────────

  it('logout_limpia_localStorage_y_navega', fakeAsync(() => {
    // Given
    localStorage.setItem(ACCESS_TOKEN_KEY, buildMockToken());
    localStorage.setItem(REFRESH_TOKEN_KEY, 'some-refresh-token');
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    // When
    service.logout();

    const req = httpMock.expectOne('/api/auth/logout');
    expect(req.request.method).toBe('POST');
    req.flush(null);
    tick();

    // Then
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
  }));

  // ── logout_sin_refreshToken_no_llama_al_endpoint ─────────────────────────

  it('logout_sin_refreshToken_no_llama_al_endpoint', fakeAsync(() => {
    // Given — no refresh token in storage
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    // When
    service.logout();
    tick();

    // Then — no logout HTTP call
    httpMock.expectNone('/api/auth/logout');
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
  }));

  // ── isAuthenticated_falso_sin_token ──────────────────────────────────────

  it('isAuthenticated_falso_sin_token', () => {
    expect(service.isAuthenticated()).toBeFalse();
  });

  it('isAuthenticated_falso_con_token_malformado', () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'not.a.token.structure');
    expect(service.isAuthenticated()).toBeFalse();
  });

  it('isAuthenticated_falso_con_token_sin_punto', () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'nodots');
    expect(service.isAuthenticated()).toBeFalse();
  });

  // ── patchCurrentUser_actualiza_usuario_existente ──────────────────────────

  it('patchCurrentUser_actualiza_usuario_existente', () => {
    service.setCurrentUser(MOCK_USER);
    service.patchCurrentUser({ username: 'nuevo-nombre' });

    let current: User | null | undefined;
    service.currentUser$.subscribe(u => current = u);
    expect(current?.username).toBe('nuevo-nombre');
    expect(current?.id).toBe(1);
  });

  it('patchCurrentUser_no_hace_nada_si_no_hay_usuario', () => {
    service.setCurrentUser(null);
    expect(() => service.patchCurrentUser({ username: 'x' })).not.toThrow();
    expect(service.getCurrentUser()).toBeNull();
  });

  // ── getCurrentUser ──────────────────────────────────────────────────────

  it('getCurrentUser_retorna_null_cuando_no_hay_usuario', () => {
    expect(service.getCurrentUser()).toBeNull();
  });

  it('getCurrentUser_retorna_el_usuario_actual', () => {
    service.setCurrentUser(MOCK_USER);
    expect(service.getCurrentUser()?.username).toBe('hernan');
  });

  // ── getRememberedUsername ─────────────────────────────────────────────────

  it('getRememberedUsername_retorna_null_si_no_hay_nada', () => {
    expect(service.getRememberedUsername()).toBeNull();
  });

  it('getRememberedUsername_retorna_el_username_guardado', () => {
    localStorage.setItem(REMEMBERED_USERNAME_KEY, 'facundo');
    expect(service.getRememberedUsername()).toBe('facundo');
  });

  // ── exchangeOAuthCode ────────────────────────────────────────────────────

  it('exchangeOAuthCode_envia_el_codigo_por_post_y_guarda_tokens', () => {
    service.exchangeOAuthCode('one-time').subscribe();

    const req = httpMock.expectOne(r => r.url.endsWith('/auth/oauth2/exchange'));
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ code: 'one-time' });
    req.flush(MOCK_AUTH_RESPONSE);

    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBe(MOCK_AUTH_RESPONSE.accessToken);
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBe(MOCK_AUTH_RESPONSE.refreshToken);
  });

  // ── verify2FA ────────────────────────────────────────────────────────────

  it('verify2FA_guarda_tokens_y_popula_usuario', fakeAsync(() => {
    let result: AuthResponse | undefined;
    service.verify2FA('tok-abc', '123456').subscribe(r => result = r);

    httpMock.expectOne('/api/auth/2fa/verify').flush(MOCK_AUTH_RESPONSE);
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).not.toBeNull();
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBe('refresh-token-123');
    expect(result).toEqual(MOCK_AUTH_RESPONSE);
  }));

  it('verify2FA_completa_aunque_getMe_falle', fakeAsync(() => {
    let emittedError = false;
    service.verify2FA('tok-abc', '000000').subscribe({ error: () => emittedError = true });

    httpMock.expectOne('/api/auth/2fa/verify').flush(MOCK_AUTH_RESPONSE);
    httpMock.expectOne('/api/users/me').flush({}, { status: 500, statusText: 'err' });
    tick();

    expect(emittedError).toBeFalse();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).not.toBeNull();
  }));

  // ── toggle2FA ────────────────────────────────────────────────────────────

  it('toggle2FA_actualiza_campo_twoFactorEnabled_del_usuario_actual', fakeAsync(() => {
    service.setCurrentUser({ ...MOCK_USER, twoFactorEnabled: false });

    service.toggle2FA(true).subscribe();
    httpMock.expectOne('/api/users/me/2fa').flush(null);
    tick();

    expect(service.getCurrentUser()?.twoFactorEnabled).toBeTrue();
  }));

  it('toggle2FA_no_falla_sin_usuario_actual', fakeAsync(() => {
    service.setCurrentUser(null);
    service.toggle2FA(true).subscribe();
    httpMock.expectOne('/api/users/me/2fa').flush(null);
    tick();
    expect(service.getCurrentUser()).toBeNull();
  }));

  // ── verifyEmail, resendCode, verifyResetCode, forgotPassword, resetPassword ─

  it('verifyEmail_hace_POST', fakeAsync(() => {
    service.verifyEmail('u@u.com', '1234').subscribe();
    const req = httpMock.expectOne('/api/auth/verify-email');
    expect(req.request.method).toBe('POST');
    req.flush(MOCK_AUTH_RESPONSE);
    tick();
  }));

  it('resendCode_hace_POST', fakeAsync(() => {
    service.resendCode('u@u.com').subscribe();
    const req = httpMock.expectOne('/api/auth/resend-code');
    expect(req.request.method).toBe('POST');
    req.flush(null);
    tick();
  }));

  it('verifyResetCode_hace_POST', fakeAsync(() => {
    service.verifyResetCode('u@u.com', '4321').subscribe();
    const req = httpMock.expectOne('/api/auth/verify-reset-code');
    expect(req.request.method).toBe('POST');
    req.flush(null);
    tick();
  }));

  it('forgotPassword_hace_POST', fakeAsync(() => {
    service.forgotPassword('u@u.com').subscribe();
    const req = httpMock.expectOne('/api/auth/forgot-password');
    expect(req.request.method).toBe('POST');
    req.flush(null);
    tick();
  }));

  it('resetPassword_hace_POST', fakeAsync(() => {
    service.resetPassword('u@u.com', '4321', 'newPass').subscribe();
    const req = httpMock.expectOne('/api/auth/reset-password');
    expect(req.request.method).toBe('POST');
    req.flush(null);
    tick();
  }));

  // ── refresh_single_flight ─────────────────────────────────────────────────

  it('refresh_hace_POST_con_refreshToken', fakeAsync(() => {
    localStorage.setItem(REFRESH_TOKEN_KEY, 'old-refresh');
    let result: AuthResponse | undefined;
    service.refresh().subscribe(r => result = r);

    const req = httpMock.expectOne('/api/auth/refresh');
    expect(req.request.method).toBe('POST');
    req.flush(MOCK_AUTH_RESPONSE);
    tick();

    expect(result).toEqual(MOCK_AUTH_RESPONSE);
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).not.toBeNull();
  }));

  it('refresh_single_flight_multiples_llamadas_comparten_observable', fakeAsync(() => {
    localStorage.setItem(REFRESH_TOKEN_KEY, 'old-refresh');
    let count = 0;
    service.refresh().subscribe(() => count++);
    service.refresh().subscribe(() => count++);

    // Only one HTTP request should be in flight
    const reqs = httpMock.match('/api/auth/refresh');
    expect(reqs.length).toBe(1);
    reqs[0].flush(MOCK_AUTH_RESPONSE);
    tick();

    expect(count).toBe(2);
  }));

  // ── forceLogout ───────────────────────────────────────────────────────────

  it('forceLogout_limpia_tokens_y_navega_con_razon', fakeAsync(() => {
    localStorage.setItem(ACCESS_TOKEN_KEY, buildMockToken());
    localStorage.setItem(REFRESH_TOKEN_KEY, 'tok');
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    service.forceLogout('session_expired');
    tick();

    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login'], { queryParams: { reason: 'session_expired' } });
  }));

  // ── dismissTabSession ─────────────────────────────────────────────────────

  it('dismissTabSession_limpia_usuario_y_navega', fakeAsync(() => {
    service.setCurrentUser(MOCK_USER);
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    service.dismissTabSession();
    tick();

    expect(service.getCurrentUser()).toBeNull();
    expect(service.sessionDisplacedByTab()).toBeFalse();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
  }));

  // ── reinitializeSession ───────────────────────────────────────────────────

  it('reinitializeSession_recarga_usuario_y_resetea_flag', fakeAsync(() => {
    service.setCurrentUser(MOCK_USER);
    service.sessionDisplacedByTab.set(true);

    service.reinitializeSession();
    httpMock.expectOne('/api/users/me').flush(MOCK_USER);
    tick();

    expect(service.sessionDisplacedByTab()).toBeFalse();
    expect(service.getCurrentUser()?.username).toBe('hernan');
  }));

  // ── storage_event_access_token_logout_otra_pestaña ───────────────────────

  it('storage_event_access_token_null_fuerza_logout_si_hay_usuario', fakeAsync(() => {
    service.setCurrentUser(MOCK_USER);
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    window.dispatchEvent(new StorageEvent('storage', {
      key: ACCESS_TOKEN_KEY,
      newValue: null,
    }));
    tick();

    expect(router.navigate).toHaveBeenCalledWith(
      ['/auth/login'],
      jasmine.objectContaining({ queryParams: { reason: 'logout_other_tab' } })
    );
  }));

  it('storage_event_access_token_null_no_actua_sin_usuario', fakeAsync(() => {
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));

    window.dispatchEvent(new StorageEvent('storage', {
      key: ACCESS_TOKEN_KEY,
      newValue: null,
    }));
    tick();

    expect(router.navigate).not.toHaveBeenCalled();
  }));

  // ── claimSession ──────────────────────────────────────────────────────────

  it('claimSession_force_true_siempre_guarda_session_id', () => {
    service.claimSession(true);
    expect(localStorage.getItem(SESSION_ID_KEY)).not.toBeNull();
  });

  it('claimSession_force_false_no_guarda_si_documento_no_tiene_foco', () => {
    spyOnProperty(document, 'visibilityState', 'get').and.returnValue('hidden');
    service.claimSession(false);
    expect(localStorage.getItem(SESSION_ID_KEY)).toBeNull();
  });

  // ── adoptOrClaimSession ─────────────────────────────────────────────────────

  it('adoptOrClaimSession_reload_de_la_pestana_duena_no_genera_nuevo_session_id', () => {
    // Simula que esta pestaña ya era dueña de la sesión (login previo).
    service.claimSession(true);
    const ownedId = localStorage.getItem(SESSION_ID_KEY);
    // Un reload no debe reclamar una sesión nueva (no desplazar a otras pestañas).
    service.adoptOrClaimSession();
    expect(localStorage.getItem(SESSION_ID_KEY)).toBe(ownedId);
  });

  it('adoptOrClaimSession_pestana_nueva_reclama_la_sesion', () => {
    // Otra pestaña ya tenía la sesión; ésta no tiene id propio en sessionStorage.
    localStorage.setItem(SESSION_ID_KEY, 'sesion-de-otra-pestana');
    service.adoptOrClaimSession();
    expect(localStorage.getItem(SESSION_ID_KEY)).not.toBe('sesion-de-otra-pestana');
    expect(localStorage.getItem(SESSION_ID_KEY)).not.toBeNull();
  });
});
