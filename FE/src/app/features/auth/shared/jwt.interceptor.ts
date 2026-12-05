import {
  HttpContextToken,
  HttpErrorResponse,
  HttpHandlerFn,
  HttpInterceptorFn,
  HttpRequest,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { EMPTY, catchError, switchMap, throwError } from 'rxjs';
import { ACCESS_TOKEN_KEY, AuthService, REFRESH_TOKEN_KEY } from './auth.service';

const PUBLIC_PATHS = [
  '/api/auth/login',
  '/api/auth/register',
  '/api/auth/refresh',
  '/api/auth/logout',
  '/api/auth/2fa/verify',
  '/api/auth/oauth2/exchange',
  '/api/auth/verify-email',
  '/api/auth/resend-code',
];

/** Marks a request that was already retried after a refresh, to avoid infinite loops. */
const ALREADY_RETRIED = new HttpContextToken<boolean>(() => false);

function isPublicPath(url: string): boolean {
  const path = new URL(url, 'http://x').pathname;
  return PUBLIC_PATHS.some((p) => path === p);
}

export const jwtInterceptor: HttpInterceptorFn = (
  req: HttpRequest<unknown>,
  next: HttpHandlerFn
) => {
  // inject() must be called at the top level of the interceptor function
  const authService = inject(AuthService);

  if (isPublicPath(req.url)) {
    return next(req);
  }

  const token = localStorage.getItem(ACCESS_TOKEN_KEY);
  const authReq = token
    ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
    : req;

  return next(authReq).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401) {
        const errorCode = (error.error as { error?: string })?.error;

        if (errorCode === 'SESSION_DISPLACED') {
          authService.forceLogout('session_displaced');
          return EMPTY;
        }

        if (
          !req.context.get(ALREADY_RETRIED) &&
          localStorage.getItem(REFRESH_TOKEN_KEY)
        ) {
          return authService.refresh().pipe(
            switchMap((tokens) => {
              const retried = req.clone({
                setHeaders: { Authorization: `Bearer ${tokens.accessToken}` },
                context: req.context.set(ALREADY_RETRIED, true),
              });
              return next(retried);
            }),
            catchError((refreshError: unknown) => {
              authService.logout();
              return throwError(() => refreshError);
            })
          );
        }
      }
      return throwError(() => error);
    })
  );
};
