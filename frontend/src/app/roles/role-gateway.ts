import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { RosterApiError } from '../roster/roster-gateway';
import { ApiErrorBody, PermissionInfo, RoleInput, RoleView } from '../roster/roster.models';

export const ROLES_API_URL = `${API_BASE_URL}/roles`;

const INLINE_STATUSES = [400, 409];

@Injectable({ providedIn: 'root' })
export class RoleGateway {
  private readonly http = inject(HttpClient);

  private readonly _roles = signal<RoleView[]>([]);
  private readonly _permissions = signal<PermissionInfo[]>([]);
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  readonly roles = this._roles.asReadonly();
  readonly permissions = this._permissions.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  async load(): Promise<void> {
    try {
      await this.run(async () => {
        const [roleList, permList] = await Promise.all([
          firstValueFrom(this.http.get<RoleView[]>(ROLES_API_URL)),
          firstValueFrom(this.http.get<PermissionInfo[]>(`${ROLES_API_URL}/permissions`)),
        ]);
        this._roles.set(roleList);
        this._permissions.set(permList);
        this._loaded.set(true);
      });
    } catch {
      /* surfaced via error() */
    }
  }

  create(input: RoleInput): Promise<RoleView> {
    return this.run(async () => {
      const created = await firstValueFrom(this.http.post<RoleView>(ROLES_API_URL, input));
      this._roles.update((list) => [...list, created]);
      return created;
    }, INLINE_STATUSES);
  }

  update(id: number, input: RoleInput): Promise<RoleView> {
    return this.run(async () => {
      const updated = await firstValueFrom(
        this.http.put<RoleView>(`${ROLES_API_URL}/${id}`, input),
      );
      this._roles.update((list) => list.map((r) => (r.id === id ? updated : r)));
      return updated;
    }, INLINE_STATUSES);
  }

  remove(id: number): Promise<void> {
    return this.run(async () => {
      await firstValueFrom(this.http.delete<void>(`${ROLES_API_URL}/${id}`));
      this._roles.update((list) => list.filter((r) => r.id !== id));
    });
  }

  clearError(): void {
    this._error.set(null);
  }

  private async run<T>(op: () => Promise<T>, inlineStatuses: readonly number[] = []): Promise<T> {
    this._pending.update((n) => n + 1);
    this._error.set(null);
    try {
      return await op();
    } catch (raw) {
      const err = toRoleApiError(raw);
      if (!inlineStatuses.includes(err.status)) {
        this._error.set(err.message);
      }
      throw err;
    } finally {
      this._pending.update((n) => n - 1);
    }
  }
}

function toRoleApiError(raw: unknown): RosterApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new RosterApiError(
        0,
        `Cannot reach the roles API at ${ROLES_API_URL}. Is the backend running?`,
      );
    }
    const body: Partial<ApiErrorBody> | null =
      raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
    return new RosterApiError(
      raw.status,
      body?.message ?? `Request failed (${raw.status} ${raw.statusText})`,
      body?.fieldErrors ?? {},
    );
  }
  return new RosterApiError(-1, raw instanceof Error ? raw.message : 'Unexpected error');
}
