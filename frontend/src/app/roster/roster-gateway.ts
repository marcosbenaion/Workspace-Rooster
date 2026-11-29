import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { PageResponse } from '../shared/page.models';
import { ApiErrorBody, RosterMember, RosterMemberInput } from './roster.models';

export const ROSTER_API_URL = `${API_BASE_URL}/users`;

/** Normalised error thrown by every gateway call. */
export class RosterApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly fieldErrors: Readonly<Record<string, string>> = {},
  ) {
    super(message);
  }
}

/** Statuses the form shows inline, so they don't also go to the global banner. */
const INLINE_STATUSES = [400, 409];

export interface RosterLoadOptions {
  search?: string;
  page?: number;
  size?: number;
  sort?: string;
}

@Injectable({ providedIn: 'root' })
export class RosterGateway {
  private readonly http = inject(HttpClient);

  private readonly _members = signal<RosterMember[]>([]);
  private readonly _page = signal(0);
  private readonly _size = signal(10);
  private readonly _totalElements = signal(0);
  private readonly _totalPages = signal(0);
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  private lastSearch = '';
  private lastSort = 'id,asc';

  readonly members = this._members.asReadonly();
  readonly page = this._page.asReadonly();
  readonly size = this._size.asReadonly();
  readonly totalElements = this._totalElements.asReadonly();
  readonly totalPages = this._totalPages.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  /** Fetches paged roster members. Errors are surfaced through {@link error}, never thrown. */
  async load(options?: RosterLoadOptions): Promise<void> {
    if (options?.search !== undefined) this.lastSearch = options.search;
    if (options?.sort !== undefined) this.lastSort = options.sort;
    const targetPage = options?.page ?? this._page();
    const targetSize = options?.size ?? this._size();

    try {
      await this.run(async () => {
        let params = new HttpParams()
          .set('page', String(targetPage))
          .set('size', String(targetSize));
        if (this.lastSort) params = params.set('sort', this.lastSort);
        const search = this.lastSearch.trim();
        if (search) params = params.set('search', search);

        const res = await firstValueFrom(
          this.http.get<PageResponse<RosterMember>>(ROSTER_API_URL, { params }),
        );
        this._members.set(res.content);
        this._page.set(res.number);
        this._size.set(res.size);
        this._totalElements.set(res.totalElements);
        this._totalPages.set(res.totalPages);
        this._loaded.set(true);
      });
    } catch {
      /* already exposed via error() */
    }
  }

  create(input: RosterMemberInput): Promise<RosterMember> {
    return this.run(async () => {
      const created = await firstValueFrom(this.http.post<RosterMember>(ROSTER_API_URL, input));
      return created;
    }, INLINE_STATUSES);
  }

  update(id: number, input: RosterMemberInput): Promise<RosterMember> {
    return this.run(async () => {
      const updated = await firstValueFrom(
        this.http.put<RosterMember>(`${ROSTER_API_URL}/${id}`, input),
      );
      this._members.update((list) => list.map((m) => (m.id === id ? updated : m)));
      return updated;
    }, INLINE_STATUSES, id);
  }

  remove(id: number): Promise<void> {
    return this.run(async () => {
      await firstValueFrom(this.http.delete<void>(`${ROSTER_API_URL}/${id}`));
      this.dropLocal(id);
    }, [], id);
  }

  clearError(): void {
    this._error.set(null);
  }

  private dropLocal(id: number): void {
    this._members.update((list) => list.filter((m) => m.id !== id));
  }

  private async run<T>(
    op: () => Promise<T>,
    inlineStatuses: readonly number[] = [],
    targetId?: number,
  ): Promise<T> {
    this._pending.update((n) => n + 1);
    this._error.set(null);
    try {
      return await op();
    } catch (raw) {
      const err = toApiError(raw);
      // A 404 on a specific member means our list is stale: drop the row.
      if (err.status === 404 && targetId !== undefined) {
        this.dropLocal(targetId);
      }
      if (!inlineStatuses.includes(err.status)) {
        this._error.set(err.message);
      }
      throw err;
    } finally {
      this._pending.update((n) => n - 1);
    }
  }
}

function toApiError(raw: unknown): RosterApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new RosterApiError(
        0,
        `Cannot reach the roster API at ${ROSTER_API_URL}. Is the backend running?`,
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
