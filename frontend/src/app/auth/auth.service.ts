import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, isDevMode, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, finalize, firstValueFrom, map, shareReplay, throwError } from 'rxjs';
import { ApiErrorBody, LoginResponse, RosterMember } from '../roster/roster.models';

export const API_BASE_URL = isDevMode() ? 'http://localhost:8080/api' : '/api';
const STORAGE_KEY = 'workspace_roster_auth';

interface StoredSession {
  token: string;
  refreshToken: string;
  roles: string[];
  permissions: string[];
  user: RosterMember;
}

function readStoredSession(): StoredSession | null {
  if (typeof localStorage === 'undefined') return null;
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredSession>;
    if (
      parsed &&
      typeof parsed.token === 'string' &&
      Array.isArray(parsed.roles) &&
      Array.isArray(parsed.permissions) &&
      parsed.user &&
      Array.isArray(parsed.user.roles)
    ) {
      return {
        token: parsed.token,
        refreshToken: typeof parsed.refreshToken === 'string' ? parsed.refreshToken : '',
        roles: parsed.roles,
        permissions: parsed.permissions,
        user: parsed.user,
      };
    }
  } catch {
    /* ignore malformed or stale pre-RBAC storage */
  }
  return null;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly _session = signal<StoredSession | null>(readStoredSession());
  private refreshInFlight$: Observable<string> | null = null;

  readonly token = computed(() => this._session()?.token ?? null);
  readonly refreshToken = computed(() => this._session()?.refreshToken ?? null);
  readonly user = computed(() => this._session()?.user ?? null);
  readonly roles = computed(() => this._session()?.roles ?? []);
  readonly permissions = computed(() => this._session()?.permissions ?? []);
  readonly isAuthenticated = computed(() => this._session() !== null);

  hasPermission(permission: string): boolean {
    return this.permissions().includes(permission);
  }

  async login(email: string, password: string): Promise<RosterMember> {
    try {
      const response = await firstValueFrom(
        this.http.post<LoginResponse>(`${API_BASE_URL}/auth/login`, {
          email: email.trim(),
          password,
        }),
      );
      this.applyLoginResponse(response);
      return response.user;
    } catch (raw) {
      if (raw instanceof HttpErrorResponse) {
        if (raw.status === 0) {
          throw new Error(`Cannot reach the roster API at ${API_BASE_URL}. Is the backend running?`);
        }
        const body =
          raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
        throw new Error(body?.message ?? `Sign-in failed (${raw.status} ${raw.statusText})`);
      }
      throw new Error(raw instanceof Error ? raw.message : 'Unexpected sign-in error');
    }
  }

  refreshAccessToken(): Observable<string> {
    if (this.refreshInFlight$) {
      return this.refreshInFlight$;
    }

    const currentRefreshToken = this.refreshToken();
    if (!currentRefreshToken) {
      return throwError(() => new Error('No refresh token available'));
    }

    this.refreshInFlight$ = this.http
      .post<LoginResponse>(`${API_BASE_URL}/auth/refresh`, {
        refreshToken: currentRefreshToken,
      })
      .pipe(
        map((response) => {
          this.applyLoginResponse(response);
          return response.token;
        }),
        shareReplay(1),
        finalize(() => {
          this.refreshInFlight$ = null;
        }),
      );

    return this.refreshInFlight$;
  }

  logout(navigate = true, revokeServer = true): void {
    const currentRefreshToken = this.refreshToken();
    this._session.set(null);
    if (typeof localStorage !== 'undefined') {
      localStorage.removeItem(STORAGE_KEY);
    }
    if (revokeServer && currentRefreshToken) {
      this.http
        .post<void>(`${API_BASE_URL}/auth/logout`, { refreshToken: currentRefreshToken })
        .subscribe({ error: () => undefined });
    }
    if (navigate) {
      void this.router.navigate(['/login']);
    }
  }

  updateStoredUser(user: RosterMember): void {
    const current = this._session();
    if (!current) return;
    const nextSession: StoredSession = {
      token: current.token,
      refreshToken: current.refreshToken,
      roles: user.roles.map((r) => r.name),
      permissions: user.permissions ?? [],
      user,
    };
    this._session.set(nextSession);
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(nextSession));
    }
  }

  private applyLoginResponse(response: LoginResponse): StoredSession {
    const session: StoredSession = {
      token: response.token,
      refreshToken: response.refreshToken ?? '',
      roles: response.roles ?? [],
      permissions: response.permissions ?? [],
      user: response.user,
    };
    this._session.set(session);
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(session));
    }
    return session;
  }
}
