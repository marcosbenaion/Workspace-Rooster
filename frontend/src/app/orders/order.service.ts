import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { ApiErrorBody } from '../roster/roster.models';
import { Order, OrderCreateInput, OrderStatus } from './order.models';

export const ORDERS_API_URL = `${API_BASE_URL}/orders`;

/** Normalised error thrown by OrderService calls. */
export class OrderApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly fieldErrors: Readonly<Record<string, string>> = {},
  ) {
    super(message);
  }
}

@Injectable({ providedIn: 'root' })
export class OrderService {
  private readonly http = inject(HttpClient);

  private readonly _orders = signal<Order[]>([]);
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  readonly orders = this._orders.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  async load(): Promise<void> {
    try {
      await this.run(async () => {
        const list = await firstValueFrom(this.http.get<Order[]>(ORDERS_API_URL));
        this._orders.set(list);
        this._loaded.set(true);
      });
    } catch {
      /* already exposed via error() */
    }
  }

  create(input: OrderCreateInput): Promise<Order> {
    return this.run(async () => {
      const created = await firstValueFrom(this.http.post<Order>(ORDERS_API_URL, input));
      this._orders.update((list) => [created, ...list]);
      this._loaded.set(true);
      return created;
    }, [400, 404, 409]);
  }

  updateStatus(id: number, status: OrderStatus): Promise<Order> {
    return this.run(async () => {
      const updated = await firstValueFrom(
        this.http.patch<Order>(`${ORDERS_API_URL}/${id}/status`, { status }),
      );
      this._orders.update((list) => list.map((o) => (o.id === id ? updated : o)));
      return updated;
    });
  }

  downloadReceipt(id: number): Promise<Blob> {
    return this.run(() =>
      firstValueFrom(
        this.http.get(`${ORDERS_API_URL}/${id}/receipt.pdf`, {
          responseType: 'blob',
        }),
      ),
    );
  }

  clearError(): void {
    this._error.set(null);
  }

  private async run<T>(
    op: () => Promise<T>,
    inlineStatuses: readonly number[] = [],
  ): Promise<T> {
    this._pending.update((n) => n + 1);
    this._error.set(null);
    try {
      return await op();
    } catch (raw) {
      const err = toApiError(raw);
      if (!inlineStatuses.includes(err.status)) {
        this._error.set(err.message);
      }
      throw err;
    } finally {
      this._pending.update((n) => n - 1);
    }
  }
}

function toApiError(raw: unknown): OrderApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new OrderApiError(
        0,
        `Cannot reach the orders API at ${ORDERS_API_URL}. Is the backend running?`,
      );
    }
    const body: Partial<ApiErrorBody> | null =
      raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
    return new OrderApiError(
      raw.status,
      body?.message ?? `Request failed (${raw.status} ${raw.statusText})`,
      body?.fieldErrors ?? {},
    );
  }
  return new OrderApiError(-1, raw instanceof Error ? raw.message : 'Unexpected error');
}
