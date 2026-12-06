import { Injectable, Injector, OnDestroy, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { CollectionService } from '../../../shared/services/collection.service';
import { DeckService } from '../../../shared/services/deck.service';
import { ChatService } from '../../../shared/services/chat.service';
import { FriendService } from '../../../shared/services/friend.service';
import { ShopService } from '../../../shared/services/shop.service';
import { SocialNotificationService } from '../../../shared/services/social-notification.service';
import { BehaviorSubject, Observable, catchError, finalize, map, of, shareReplay, switchMap, tap } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  AuthResponse,
  LoginRequest,
  LoginResponse,
  RegisterRequest,
  User,
  VerifyEmailRequest,
} from './auth.models';

export const ACCESS_TOKEN_KEY = 'codemon_access_token';
export const REFRESH_TOKEN_KEY = 'codemon_refresh_token';
export const SESSION_ID_KEY = 'codemon_session_id';
/**
 * Identificador de sesión propio de ESTA pestaña, guardado en `sessionStorage`.
 * A diferencia de `localStorage`, `sessionStorage` sobrevive a un reload (hard
 * refresh) pero NO se comparte entre pestañas. Esto permite distinguir un reload
 * de la pestaña dueña de la sesión (no debe desplazar a nadie) de una pestaña
 * nueva (sí debe reclamar la sesión y desplazar a las demás).
 */
export const TAB_SESSION_KEY = 'codemon_tab_session_id';
export const REMEMBERED_USERNAME_KEY = 'codemon_remembered_username';
export const PENDING_VERIFICATION_EMAIL_KEY = 'codemon_pending_verification_email';
export const PENDING_2FA_TOKEN_KEY = 'codemon_pending_2fa_token';
export const PENDING_RESET_EMAIL_KEY = 'codemon_pending_reset_email';
export const LAUNCHER_ENTRY_KEY = 'codemon_launcher_entry';

export interface RegisterResponse {
  message: string;
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
}

/**
 * Genera un identificador de sesión único.
 *
 * `crypto.randomUUID()` solo existe en secure contexts (HTTPS o localhost).
 * En el server desplegado por HTTP plano (dominio != localhost) no está
 * disponible y lanzaría TypeError, rompiendo el flujo de login. Por eso
 * usamos `crypto.getRandomValues()` (sí disponible en contextos no seguros)
 * como fallback para construir un UUID v4.
 */
function generateSessionId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40; // versión 4
  bytes[8] = (bytes[8] & 0x3f) | 0x80; // variante RFC 4122
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

@Injectable({ providedIn: 'root' })
export class AuthService implements OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly collectionService = inject(CollectionService);
  private readonly deckService = inject(DeckService);
  // Resolved lazily via Injector to avoid a DI cycle: Chat/Friend/Social depend on AuthService.
  private readonly injector = inject(Injector);

  private readonly currentUserSubject = new BehaviorSubject<User | null>(null);

  readonly currentUser$: Observable<User | null> =
    this.currentUserSubject.asObservable();

  readonly sessionDisplacedByTab = signal(false);

  /** Fires a proactive refresh this many ms before the access token expires. */
  private static readonly PROACTIVE_LEAD_MS = 60_000;

  /** Shared in-flight refresh observable — single-flight across concurrent callers. */
  private refreshInFlight: Observable<AuthResponse> | null = null;

  /** Scheduled handle for the next proactive refresh; null when not scheduled. */
  private proactiveRefreshTimer: ReturnType<typeof setTimeout> | null = null;
  private pendingSessionDisplacement = false;

  /**
   * Stored handler references so they can be detached in {@link ngOnDestroy}.
   * Without cleanup, every AuthService instance leaks listeners on `window`/
   * `document`; in unit tests a destroyed instance's listener would still fire
   * and call into its already-destroyed injector (NG0205).
   */
  private readonly onStorage = (event: StorageEvent): void => {
    if (
      event.key === SESSION_ID_KEY &&
      event.newValue !== null &&
      this.getCurrentUser() !== null
    ) {
      this.handleSessionDisplacement();
    }
    if (
      event.key === ACCESS_TOKEN_KEY &&
      event.newValue === null &&
      this.getCurrentUser() !== null
    ) {
      this.forceLogout('logout_other_tab');
    }
  };
  private readonly onShowPendingDisplacement = (): void => this.showPendingSessionDisplacement();

  constructor() {
    // Schedule a proactive refresh on app load so a returning user with a still-valid
    // (but soon-to-expire) token refreshes before the first HTTP 401 happens.
    this.scheduleProactiveRefresh();
    if (typeof window !== 'undefined') {
      window.addEventListener('storage', this.onStorage);
      window.addEventListener('focus', this.onShowPendingDisplacement);
      document.addEventListener('visibilitychange', this.onShowPendingDisplacement);
    }
  }

  ngOnDestroy(): void {
    this.clearProactiveRefresh();
    if (typeof window !== 'undefined') {
      window.removeEventListener('storage', this.onStorage);
      window.removeEventListener('focus', this.onShowPendingDisplacement);
      document.removeEventListener('visibilitychange', this.onShowPendingDisplacement);
    }
  }

  isAuthenticated(): boolean {
    try {
      const token = localStorage.getItem(ACCESS_TOKEN_KEY);
      if (!token) return false;
      const parts = token.split('.');
      if (parts.length < 2) return false;
      const payload = JSON.parse(atob(parts[1]));
      return payload.exp * 1000 > Date.now();
    } catch {
      return false;
    }
  }

  getMe(): Observable<User> {
    return this.http.get<User>(`${environment.apiUrl}/users/me`);
  }

  setCurrentUser(user: User | null): void {
    this.currentUserSubject.next(user);
  }

  /**
   * Patches the in-memory current user so UI bound to `currentUser$`
   * (topbar avatar/name, home greeting) updates without a full reload.
   */
  patchCurrentUser(changes: Partial<User>): void {
    const current = this.currentUserSubject.getValue();
    if (current) {
      this.currentUserSubject.next({ ...current, ...changes });
    }
  }

  getCurrentUser(): User | null {
    return this.currentUserSubject.getValue();
  }

  claimSession(force = false): void {
    if (!force && !this.isActiveDocument()) return;
    const sessionId = generateSessionId();
    localStorage.setItem(SESSION_ID_KEY, sessionId);
    // Recordar que ESTA pestaña es la dueña de la sesión, para que un futuro
    // reload no la confunda con una pestaña nueva y vuelva a reclamarla.
    try {
      sessionStorage.setItem(TAB_SESSION_KEY, sessionId);
    } catch {
      /* sessionStorage no disponible: degradar sin romper el login */
    }
  }

  /**
   * Se invoca al inicializar la app con una sesión ya existente (token válido).
   * Si esta pestaña ya era la dueña de la sesión (su id de `sessionStorage`
   * coincide con el de `localStorage`), se trata de un reload: NO reclama una
   * sesión nueva, así no dispara un `storage` event que desplazaría a las demás
   * pestañas. En cambio, una pestaña nueva (sin id propio o con id desactualizado)
   * sí reclama la sesión para desplazar a las anteriores.
   */
  adoptOrClaimSession(): void {
    let tabSessionId: string | null = null;
    try {
      tabSessionId = sessionStorage.getItem(TAB_SESSION_KEY);
    } catch {
      /* sessionStorage no disponible */
    }
    const currentSessionId = localStorage.getItem(SESSION_ID_KEY);
    if (tabSessionId !== null && tabSessionId === currentSessionId) {
      // Reload de la pestaña dueña: conservar la sesión, no desplazar a nadie.
      return;
    }
    // Pestaña nueva (o reclamada por otra): reclamar y desplazar a las demás.
    this.claimSession(true);
  }

  login(request: LoginRequest): Observable<LoginResponse> {
    return this.http
      .post<LoginResponse>(`${environment.apiUrl}/auth/login`, request)
      .pipe(
        switchMap((r) => {
          if (request.rememberMe) {
            localStorage.setItem(REMEMBERED_USERNAME_KEY, request.usernameOrEmail);
          } else {
            localStorage.removeItem(REMEMBERED_USERNAME_KEY);
          }
          if (r.requires2FA) {
            return of(r);
          }
          localStorage.setItem(ACCESS_TOKEN_KEY, r.accessToken);
          localStorage.setItem(REFRESH_TOKEN_KEY, r.refreshToken);
          this.claimSession(true);
          this.scheduleProactiveRefresh();
          return this.getMe().pipe(
            tap((user) => this.currentUserSubject.next(user)),
            catchError(() => of(null)),
            map(() => r)
          );
        })
      );
  }

  verify2FA(verificationToken: string, code: string): Observable<AuthResponse> {
    return this.http
      .post<AuthResponse>(`${environment.apiUrl}/auth/2fa/verify`, { verificationToken, code })
      .pipe(
        tap((r) => {
          localStorage.setItem(ACCESS_TOKEN_KEY, r.accessToken);
          localStorage.setItem(REFRESH_TOKEN_KEY, r.refreshToken);
          this.claimSession(true);
          this.scheduleProactiveRefresh();
        }),
        switchMap((r) =>
          this.getMe().pipe(
            tap((user) => this.currentUserSubject.next(user)),
            catchError(() => of(null)),
            map(() => r)
          )
        )
      );
  }

  /** Canjea el código de un solo uso del callback de login social por los tokens. */
  exchangeOAuthCode(code: string): Observable<AuthResponse> {
    return this.http
      .post<AuthResponse>(`${environment.apiUrl}/auth/oauth2/exchange`, { code })
      .pipe(
        tap((r) => {
          localStorage.setItem(ACCESS_TOKEN_KEY, r.accessToken);
          localStorage.setItem(REFRESH_TOKEN_KEY, r.refreshToken);
        }),
      );
  }

  // Backend POST /api/auth/register returns tokens (auto-login after register).
  register(request: RegisterRequest): Observable<RegisterResponse> {
    return this.http
      .post<RegisterResponse>(`${environment.apiUrl}/auth/register`, request)
      .pipe(
        tap((r) => {
          localStorage.setItem(ACCESS_TOKEN_KEY, r.accessToken);
          localStorage.setItem(REFRESH_TOKEN_KEY, r.refreshToken);
          this.claimSession(true);
          this.scheduleProactiveRefresh();
        }),
        switchMap((r) =>
          this.getMe().pipe(
            tap((user) => this.currentUserSubject.next(user)),
            catchError(() => of(null)),
            map(() => r)
          )
        )
      );
  }

  refresh(): Observable<AuthResponse> {
    // Single-flight: if a refresh is already in flight, every caller waits on
    // the same observable instead of firing parallel POST /auth/refresh that
    // would race each other and rotate the refresh token multiple times.
    if (this.refreshInFlight) {
      return this.refreshInFlight;
    }
    const refreshToken = localStorage.getItem(REFRESH_TOKEN_KEY);
    this.refreshInFlight = this.http
      .post<AuthResponse>(`${environment.apiUrl}/auth/refresh`, { refreshToken })
      .pipe(
        tap((response) => {
          localStorage.setItem(ACCESS_TOKEN_KEY, response.accessToken);
          localStorage.setItem(REFRESH_TOKEN_KEY, response.refreshToken);
          this.scheduleProactiveRefresh();
        }),
        finalize(() => {
          this.refreshInFlight = null;
        }),
        shareReplay({ bufferSize: 1, refCount: false })
      );
    return this.refreshInFlight;
  }

  /**
   * Schedules a single setTimeout to refresh the access token shortly before it
   * expires. Cancels any previously scheduled refresh. If the token is already
   * expired (or about to be), fires the refresh immediately.
   */
  private scheduleProactiveRefresh(): void {
    this.clearProactiveRefresh();
    const token = localStorage.getItem(ACCESS_TOKEN_KEY);
    if (!token) return;
    const expMs = this.readJwtExpiryMs(token);
    if (expMs == null) return;
    const delay = expMs - Date.now() - AuthService.PROACTIVE_LEAD_MS;
    if (delay <= 0) {
      this.refresh().subscribe({ error: () => {} });
      return;
    }
    this.proactiveRefreshTimer = setTimeout(() => {
      this.proactiveRefreshTimer = null;
      this.refresh().subscribe({ error: () => {} });
    }, delay);
  }

  private clearProactiveRefresh(): void {
    if (this.proactiveRefreshTimer != null) {
      clearTimeout(this.proactiveRefreshTimer);
      this.proactiveRefreshTimer = null;
    }
  }

  private readJwtExpiryMs(token: string): number | null {
    try {
      const parts = token.split('.');
      if (parts.length < 2) return null;
      const payload = JSON.parse(atob(parts[1]));
      return typeof payload.exp === 'number' ? payload.exp * 1000 : null;
    } catch {
      return null;
    }
  }

  verifyEmail(email: string, code: string): Observable<AuthResponse> {
    const request: VerifyEmailRequest = { email, code };
    return this.http.post<AuthResponse>(
      `${environment.apiUrl}/auth/verify-email`,
      request
    );
  }

  toggle2FA(enabled: boolean): Observable<void> {
    return this.http.post<void>(`${environment.apiUrl}/users/me/2fa`, { enabled }).pipe(
      tap(() => {
        const current = this.currentUserSubject.getValue();
        if (current) {
          this.currentUserSubject.next({ ...current, twoFactorEnabled: enabled });
        }
      })
    );
  }

  resendCode(email: string): Observable<void> {
    return this.http.post<void>(
      `${environment.apiUrl}/auth/resend-code`,
      { email }
    );
  }

  verifyResetCode(email: string, code: string): Observable<void> {
    return this.http.post<void>(
      `${environment.apiUrl}/auth/verify-reset-code`,
      { email, code }
    );
  }

  forgotPassword(email: string): Observable<void> {
    return this.http.post<void>(
      `${environment.apiUrl}/auth/forgot-password`,
      { email }
    );
  }

  resetPassword(email: string, code: string, newPassword: string): Observable<void> {
    return this.http.post<void>(
      `${environment.apiUrl}/auth/reset-password`,
      { email, code, newPassword }
    );
  }

  getRememberedUsername(): string | null {
    return localStorage.getItem(REMEMBERED_USERNAME_KEY);
  }

  reinitializeSession(): void {
    this.getMe().pipe(
      tap(user => this.currentUserSubject.next(user)),
      catchError(() => of(null))
    ).subscribe();
    this.pendingSessionDisplacement = false;
    this.sessionDisplacedByTab.set(false);
    // Escribir nuevo session ID desplaza la otra pestaña que inició este evento
    this.claimSession(true);
  }

  private handleSessionDisplacement(): void {
    if (this.isActiveDocument()) {
      this.pendingSessionDisplacement = false;
      this.sessionDisplacedByTab.set(true);
      return;
    }
    this.pendingSessionDisplacement = true;
  }

  private showPendingSessionDisplacement(): void {
    if (
      this.pendingSessionDisplacement &&
      this.getCurrentUser() !== null &&
      this.isActiveDocument()
    ) {
      this.pendingSessionDisplacement = false;
      this.sessionDisplacedByTab.set(true);
    }
  }

  private isActiveDocument(): boolean {
    if (typeof document === 'undefined') return true;
    return document.visibilityState === 'visible' && document.hasFocus();
  }

  dismissTabSession(): void {
    this.currentUserSubject.next(null);
    this.pendingSessionDisplacement = false;
    this.sessionDisplacedByTab.set(false);
    this.router.navigate(['/auth/login']);
  }

  /**
   * Clears all in-memory per-user state held by root singletons. SPA logout/login
   * are router navigations (no page reload), so these singletons survive and would
   * otherwise leak the previous user's data (decks, collection, chat, friends,
   * balance) and keep the previous user's WebSocket open until a hard refresh.
   */
  private clearSessionState(): void {
    this.collectionService.invalidateAll();
    this.deckService.invalidateAll();
    this.injector.get(SocialNotificationService).disconnect();
    this.injector.get(ChatService).reset();
    this.injector.get(FriendService).reset();
    this.injector.get(ShopService).reset();
  }

  forceLogout(reason: string): void {
    this.clearSessionState();
    localStorage.removeItem(ACCESS_TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    this.currentUserSubject.next(null);
    this.router.navigate(['/auth/login'], { queryParams: { reason } });
  }

  logout(): void {
    const refreshToken = localStorage.getItem(REFRESH_TOKEN_KEY);
    if (refreshToken) {
      // Fire-and-forget: revoke refresh token in DB.
      this.http
        .post(`${environment.apiUrl}/auth/logout`, { refreshToken })
        .subscribe({ error: () => {} });
    }
    this.clearSessionState();
    this.clearProactiveRefresh();
    localStorage.removeItem(ACCESS_TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    this.currentUserSubject.next(null);
    this.router.navigate(['/auth/login']);
  }
}
