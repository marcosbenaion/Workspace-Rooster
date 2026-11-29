import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { ApiErrorBody } from '../roster/roster.models';
import { DashboardMetrics } from './dashboard.models';

export const DASHBOARD_API_URL = `${API_BASE_URL}/dashboard/metrics`;

export class DashboardApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

@Injectable({ providedIn: 'root' })
export class DashboardService {
  private readonly http = inject(HttpClient);

  private readonly _metrics = signal<DashboardMetrics | null>(null);
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  readonly metrics = this._metrics.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  async load(): Promise<void> {
    this._pending.update((n) => n + 1);
    this._error.set(null);
    try {
      const data = await firstValueFrom(this.http.get<DashboardMetrics>(DASHBOARD_API_URL));
      this._metrics.set(data);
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

function toApiError(raw: unknown): DashboardApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new DashboardApiError(
        0,
        `Cannot reach the dashboard API at ${DASHBOARD_API_URL}. Is the backend running?`,
      );
    }
    const body: Partial<ApiErrorBody> | null =
      raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
    return new DashboardApiError(
      raw.status,
      body?.message ?? `Request failed (${raw.status} ${raw.statusText})`,
    );
  }
  return new DashboardApiError(-1, raw instanceof Error ? raw.message : 'Unexpected error');
}
