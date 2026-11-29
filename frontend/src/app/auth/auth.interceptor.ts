import {
  HttpContextToken,
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpRequest,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { API_BASE_URL, AuthService } from './auth.service';

const IS_RETRY = new HttpContextToken<boolean>(() => false);

function isAuthEndpoint(url: string): boolean {
  return (
    url.endsWith('/auth/login') ||
    url.endsWith('/auth/refresh') ||
    url.endsWith('/auth/logout')
  );
}

function withBearerToken(req: HttpRequest<unknown>, token: string, markRetry: boolean) {
  return req.clone({
    setHeaders: { Authorization: `Bearer ${token}` },
    context: markRetry ? req.context.set(IS_RETRY, true) : req.context,
  });
}

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const isApiRequest = req.url.startsWith(API_BASE_URL);
  const isAuthRequest = isAuthEndpoint(req.url);
  const token = auth.token();

  const outgoing =
    isApiRequest && !isAuthRequest && token ? withBearerToken(req, token, false) : req;

  return next(outgoing).pipe(
    catchError((err: unknown) => {
      if (!(err instanceof HttpErrorResponse) || err.status !== 401 || !isApiRequest || isAuthRequest) {
        return throwError(() => err);
      }

      if (req.context.get(IS_RETRY)) {
        auth.logout(true, false);
        return throwError(() => err);
      }

      const latestToken = auth.token();
      if (latestToken && token && latestToken !== token) {
        return next(withBearerToken(req, latestToken, true));
      }

      return auth.refreshAccessToken().pipe(
        switchMap((newToken) => next(withBearerToken(req, newToken, true))),
        catchError((refreshErr) => {
          auth.logout(true, false);
          return throwError(() => refreshErr);
        }),
      );
    }),
  );
};
