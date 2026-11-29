import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { ApiErrorBody } from '../roster/roster.models';
import { AuditLogEntry } from './audit.models';

export const AUDIT_API_URL = `${API_BASE_URL}/audit-logs`;

export class AuditApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

@Injectable({ providedIn: 'root' })
export class AuditService {
  private readonly http = inject(HttpClient);

  private readonly _entries = signal<AuditLogEntry[]>([]);
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  readonly entries = this._entries.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  async load(action?: string, actor?: string): Promise<void> {
    let params = new HttpParams();
    const cleanAction = action?.trim();
    const cleanActor = actor?.trim();
    if (cleanAction) {
      params = params.set('action', cleanAction);
    }
    if (cleanActor) {
      params = params.set('actor', cleanActor);
    }

    this._pending.update((n) => n + 1);
    this._error.set(null);
    try {
      const list = await firstValueFrom(
        this.http.get<AuditLogEntry[]>(AUDIT_API_URL, { params }),
      );
      this._entries.set(list);
      this._loaded.set(true);
    } catch (raw) {
      this._error.set(toApiError(raw).message);
    } finally {
      this._pending.update((n) => n - 1);
    }
  }

  clearError(): void {
    this._error.set(null);
  }
}

function toApiError(raw: unknown): AuditApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new AuditApiError(
        0,
        `Cannot reach the audit API at ${AUDIT_API_URL}. Is the backend running?`,
      );
    }
    const body: Partial<ApiErrorBody> | null =
      raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
    return new AuditApiError(
      raw.status,
      body?.message ?? `Request failed (${raw.status} ${raw.statusText})`,
    );
  }
  return new AuditApiError(-1, raw instanceof Error ? raw.message : 'Unexpected error');
}
