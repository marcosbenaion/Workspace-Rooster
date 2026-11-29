import { Component, OnDestroy, computed, inject, signal, viewChild } from '@angular/core';
import { API_BASE_URL, AuthService } from '../auth/auth.service';
import { CartService } from '../orders/cart.service';
import { PaginationControls } from '../shared/pagination-controls';
import { SlideDrawer } from '../shared/slide-drawer';
import { ToastService } from '../shared/toast.service';
import { ProductConfirmDialog } from './product-confirm-dialog';
import { ProductForm } from './product-form';
import {
  CsvImportResult,
  PRODUCT_CATEGORIES,
  Product,
  categoryLabel,
  resolveProductImageUrl,
} from './product.models';
import { ProductApiError, ProductService } from './product.service';

const BRL_FORMATTER = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
});

@Component({
  selector: 'app-products-page',
  imports: [ProductForm, ProductConfirmDialog, SlideDrawer, PaginationControls],
  templateUrl: './products-page.html',
})
export class ProductsPage implements OnDestroy {
  protected readonly productService = inject(ProductService);
  protected readonly auth = inject(AuthService);
  protected readonly cart = inject(CartService);
  private readonly toast = inject(ToastService);

  protected readonly categories = PRODUCT_CATEGORIES;
  protected readonly canManageProducts = computed(() =>
    this.auth.hasPermission('MANAGE_PRODUCTS'),
  );
  protected readonly query = signal('');
  protected readonly selectedCategory = signal('');
  protected readonly editing = signal<Product | null>(null);
  protected readonly drawerOpen = signal(false);
  protected readonly drawerTitle = computed(() => (this.editing() ? 'Edit Product' : 'Add Product'));
  protected readonly pendingDelete = signal<Product | null>(null);
  protected readonly deleting = signal(false);
  protected readonly failedImageIds = signal<ReadonlySet<number>>(new Set());

  protected readonly exportingCsv = signal(false);
  protected readonly importDrawerOpen = signal(false);
  protected readonly selectedCsvFile = signal<File | null>(null);
  protected readonly importingCsv = signal(false);
  protected readonly importError = signal<string | null>(null);
  protected readonly importResult = signal<CsvImportResult | null>(null);

  private readonly formRef = viewChild(ProductForm);
  private searchTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    void this.fetchProducts(0);
    void this.productService.loadSummary();
  }

  ngOnDestroy(): void {
    clearTimeout(this.searchTimer);
  }

  protected reload(): void {
    this.failedImageIds.set(new Set());
    void this.fetchProducts(this.productService.page());
    void this.productService.loadSummary();
  }

  protected onSearch(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.query.set(value);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => {
      void this.fetchProducts(0);
    }, 200);
  }

  protected onCategoryChange(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.selectedCategory.set(value);
    void this.fetchProducts(0);
  }

  protected onPageChange(nextPage: number): void {
    void this.fetchProducts(nextPage);
  }

  protected onSizeChange(nextSize: number): void {
    void this.productService.load({
      search: this.query(),
      category: this.selectedCategory(),
      page: 0,
      size: nextSize,
    });
  }

  protected startCreate(): void {
    this.editing.set(null);
    this.formRef()?.resetForm();
    this.drawerOpen.set(true);
    setTimeout(() => this.formRef()?.focusFirst(), 50);
  }

  protected startEdit(product: Product): void {
    this.editing.set(product);
    this.drawerOpen.set(true);
    setTimeout(() => this.formRef()?.focusFirst(), 50);
  }

  protected closeDrawer(): void {
    this.drawerOpen.set(false);
    this.editing.set(null);
  }

  protected onSaved(event: { product: Product; wasEdit: boolean }): void {
    this.drawerOpen.set(false);
    this.editing.set(null);
    this.failedImageIds.update((current) => {
      if (!current.has(event.product.id)) return current;
      const next = new Set(current);
      next.delete(event.product.id);
      return next;
    });
    if (!event.wasEdit) {
      void this.fetchProducts(0);
    }
    this.toast.success(
      event.wasEdit
        ? `Saved changes to ${event.product.name}.`
        : `Added ${event.product.name} (${event.product.sku}) to the catalog.`,
    );
  }

  protected async confirmDelete(): Promise<void> {
    const target = this.pendingDelete();
    if (!target) return;
    this.deleting.set(true);
    try {
      const currentPage = this.productService.page();
      const wasLastOnPage = this.productService.products().length === 1 && currentPage > 0;
      await this.productService.remove(target.id);
      if (this.editing()?.id === target.id) this.closeDrawer();
      await this.fetchProducts(wasLastOnPage ? currentPage - 1 : currentPage);
      this.toast.success(`Deleted ${target.name} (${target.sku}).`);
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : `Unable to delete ${target.name}.`);
    } finally {
      this.deleting.set(false);
      this.pendingDelete.set(null);
    }
  }

  protected async exportCsv(): Promise<void> {
    if (this.exportingCsv()) return;
    this.exportingCsv.set(true);
    try {
      const blob = await this.productService.exportCsv({
        search: this.query(),
        category: this.selectedCategory(),
      });
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = 'products.csv';
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
      this.toast.success('Exported products.csv.');
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : 'Unable to export CSV.');
    } finally {
      this.exportingCsv.set(false);
    }
  }

  protected openImportDrawer(): void {
    this.selectedCsvFile.set(null);
    this.importError.set(null);
    this.importResult.set(null);
    this.importDrawerOpen.set(true);
  }

  protected closeImportDrawer(): void {
    this.importDrawerOpen.set(false);
  }

  protected onCsvFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files && input.files.length > 0 ? input.files[0] : null;
    this.selectedCsvFile.set(file);
    this.importError.set(null);
  }

  protected async submitCsvImport(): Promise<void> {
    const file = this.selectedCsvFile();
    if (!file || this.importingCsv()) return;

    this.importingCsv.set(true);
    this.importError.set(null);
    try {
      const result = await this.productService.importCsv(file);
      this.importResult.set(result);
      if (result.created > 0 || result.updated > 0) {
        void this.fetchProducts(0);
        this.toast.success(
          `CSV import complete: ${result.created} created, ${result.updated} updated.`,
        );
      } else {
        this.toast.info('CSV import finished with 0 changes.');
      }
    } catch (err) {
      const message =
        err instanceof ProductApiError
          ? err.message
          : 'Unable to import CSV file. Please try again.';
      this.importError.set(message);
      this.toast.error(message);
    } finally {
      this.importingCsv.set(false);
    }
  }

  protected addToCart(product: Product): void {
    this.cart.addItem(product, 1);
    this.toast.info(`Added ${product.name} to cart.`);
  }

  protected formatBrl(value: number): string {
    return BRL_FORMATTER.format(value);
  }

  protected categoryLabel(category: string): string {
    return categoryLabel(category);
  }

  protected productImageUrl(product: Product): string | null {
    if (this.failedImageIds().has(product.id)) return null;
    return resolveProductImageUrl(product.imageUrl, API_BASE_URL);
  }

  protected onImageError(productId: number): void {
    this.failedImageIds.update((current) => {
      if (current.has(productId)) return current;
      const next = new Set(current);
      next.add(productId);
      return next;
    });
  }

  private fetchProducts(page: number): Promise<void> {
    return this.productService.load({
      search: this.query(),
      category: this.selectedCategory(),
      page,
    });
  }
}
