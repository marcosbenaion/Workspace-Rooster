import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL } from '../auth/auth.service';
import { ApiErrorBody } from '../roster/roster.models';
import { PageResponse } from '../shared/page.models';
import { CsvImportResult, Product, ProductInput, ProductSummary } from './product.models';

export const PRODUCTS_API_URL = `${API_BASE_URL}/products`;

/** Normalised error thrown by ProductService calls. */
export class ProductApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly fieldErrors: Readonly<Record<string, string>> = {},
  ) {
    super(message);
  }
}

/** Statuses handled inline by the product form instead of the global banner. */
const INLINE_STATUSES = [400, 409];

export interface ProductLoadOptions {
  search?: string;
  category?: string;
  page?: number;
  size?: number;
  sort?: string;
}

@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly http = inject(HttpClient);

  private readonly _products = signal<Product[]>([]);
  private readonly _page = signal(0);
  private readonly _size = signal(10);
  private readonly _totalElements = signal(0);
  private readonly _totalPages = signal(0);
  private readonly _summary = signal<ProductSummary>({
    totalProducts: 0,
    activeProducts: 0,
    lowStockCount: 0,
    totalInventoryValueBrl: 0,
  });
  private readonly _pending = signal(0);
  private readonly _loaded = signal(false);
  private readonly _error = signal<string | null>(null);

  private lastSearch = '';
  private lastCategory = '';
  private lastSort = 'createdAt,desc';

  readonly products = this._products.asReadonly();
  readonly page = this._page.asReadonly();
  readonly size = this._size.asReadonly();
  readonly totalElements = this._totalElements.asReadonly();
  readonly totalPages = this._totalPages.asReadonly();
  readonly summary = this._summary.asReadonly();
  readonly loaded = this._loaded.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._pending() > 0);

  /** Fetches paged products with optional search text, category filter, and pagination params. */
  async load(filters?: ProductLoadOptions): Promise<void> {
    if (filters?.search !== undefined) this.lastSearch = filters.search;
    if (filters?.category !== undefined) this.lastCategory = filters.category;
    if (filters?.sort !== undefined) this.lastSort = filters.sort;
    const targetPage = filters?.page ?? this._page();
    const targetSize = filters?.size ?? this._size();

    try {
      await this.run(async () => {
        let params = new HttpParams()
          .set('page', String(targetPage))
          .set('size', String(targetSize));
        if (this.lastSort) params = params.set('sort', this.lastSort);
        const search = this.lastSearch.trim();
        const category = this.lastCategory.trim();
        if (search) params = params.set('search', search);
        if (category) params = params.set('category', category);

        const res = await firstValueFrom(
          this.http.get<PageResponse<Product>>(PRODUCTS_API_URL, { params }),
        );
        this._products.set(res.content);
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

  async loadSummary(): Promise<void> {
    try {
      const summary = await firstValueFrom(
        this.http.get<ProductSummary>(`${PRODUCTS_API_URL}/summary`),
      );
      this._summary.set(summary);
    } catch {
      /* keep existing summary if background KPI fetch fails */
    }
  }

  exportCsv(filters?: { search?: string; category?: string }): Promise<Blob> {
    return this.run(() => {
      let params = new HttpParams();
      const search = (filters?.search ?? this.lastSearch).trim();
      const category = (filters?.category ?? this.lastCategory).trim();
      if (search) params = params.set('search', search);
      if (category) params = params.set('category', category);

      return firstValueFrom(
        this.http.get(`${PRODUCTS_API_URL}/export/csv`, {
          params,
          responseType: 'blob',
        }),
      );
    });
  }

  importCsv(file: File): Promise<CsvImportResult> {
    const formData = new FormData();
    formData.append('file', file, file.name);
    return this.run(async () => {
      const result = await firstValueFrom(
        this.http.post<CsvImportResult>(`${PRODUCTS_API_URL}/import/csv`, formData),
      );
      void this.loadSummary();
      return result;
    }, INLINE_STATUSES);
  }

  getById(id: number): Promise<Product> {
    return this.run(() => firstValueFrom(this.http.get<Product>(`${PRODUCTS_API_URL}/${id}`)), [], id);
  }

  create(input: ProductInput): Promise<Product> {
    return this.run(async () => {
      const created = await firstValueFrom(this.http.post<Product>(PRODUCTS_API_URL, input));
      void this.loadSummary();
      return created;
    }, INLINE_STATUSES);
  }

  update(id: number, input: ProductInput): Promise<Product> {
    return this.run(async () => {
      const updated = await firstValueFrom(
        this.http.put<Product>(`${PRODUCTS_API_URL}/${id}`, input),
      );
      this._products.update((list) => list.map((p) => (p.id === id ? updated : p)));
      void this.loadSummary();
      return updated;
    }, INLINE_STATUSES, id);
  }

  uploadImage(id: number, file: File): Promise<Product> {
    const formData = new FormData();
    formData.append('file', file, file.name);
    return this.run(async () => {
      const updated = await firstValueFrom(
        this.http.post<Product>(`${PRODUCTS_API_URL}/${id}/image`, formData),
      );
      this._products.update((list) => list.map((p) => (p.id === id ? updated : p)));
      return updated;
    }, INLINE_STATUSES, id);
  }

  remove(id: number): Promise<void> {
    return this.run(async () => {
      await firstValueFrom(this.http.delete<void>(`${PRODUCTS_API_URL}/${id}`));
      this.dropLocal(id);
      void this.loadSummary();
    }, [], id);
  }

  clearError(): void {
    this._error.set(null);
  }

  private dropLocal(id: number): void {
    this._products.update((list) => list.filter((p) => p.id !== id));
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

function toApiError(raw: unknown): ProductApiError {
  if (raw instanceof HttpErrorResponse) {
    if (raw.status === 0) {
      return new ProductApiError(
        0,
        `Cannot reach the products API at ${PRODUCTS_API_URL}. Is the backend running?`,
      );
    }
    const body: Partial<ApiErrorBody> | null =
      raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
    return new ProductApiError(
      raw.status,
      body?.message ?? `Request failed (${raw.status} ${raw.statusText})`,
      body?.fieldErrors ?? {},
    );
  }
  return new ProductApiError(-1, raw instanceof Error ? raw.message : 'Unexpected error');
}
