import { Injectable, computed, signal } from '@angular/core';
import { Product } from '../products/product.models';
import { CartItem } from './order.models';

const CART_STORAGE_KEY = 'workspace_roster_cart';

function readStoredCart(): CartItem[] {
  if (typeof localStorage === 'undefined') return [];
  try {
    const raw = localStorage.getItem(CART_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (item): item is CartItem =>
        item &&
        typeof item.productId === 'number' &&
        typeof item.sku === 'string' &&
        typeof item.name === 'string' &&
        typeof item.unitPriceBrl === 'number' &&
        typeof item.quantity === 'number' &&
        item.quantity > 0 &&
        typeof item.maxStock === 'number',
    );
  } catch {
    return [];
  }
}

function writeStoredCart(items: CartItem[]): void {
  if (typeof localStorage === 'undefined') return;
  try {
    if (items.length === 0) {
      localStorage.removeItem(CART_STORAGE_KEY);
    } else {
      localStorage.setItem(CART_STORAGE_KEY, JSON.stringify(items));
    }
  } catch {
    /* ignore storage quota errors */
  }
}

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly _items = signal<CartItem[]>(readStoredCart());
  private readonly _drawerOpen = signal(false);

  readonly items = this._items.asReadonly();
  readonly drawerOpen = this._drawerOpen.asReadonly();

  readonly itemCount = computed(() =>
    this._items().reduce((sum, item) => sum + item.quantity, 0),
  );

  readonly totalBrl = computed(() =>
    this._items().reduce((sum, item) => sum + item.unitPriceBrl * item.quantity, 0),
  );

  readonly isEmpty = computed(() => this._items().length === 0);

  quantityFor(productId: number): number {
    return this._items().find((item) => item.productId === productId)?.quantity ?? 0;
  }

  addItem(product: Product, quantity = 1): void {
    if (!product.active || product.stockQuantity <= 0 || quantity <= 0) return;

    this.updateAndPersist((items) => {
      const existing = items.find((item) => item.productId === product.id);
      if (existing) {
        const nextQty = Math.min(product.stockQuantity, existing.quantity + quantity);
        return items.map((item) =>
          item.productId === product.id
            ? {
                ...item,
                sku: product.sku,
                name: product.name,
                unitPriceBrl: product.priceBrl,
                maxStock: product.stockQuantity,
                quantity: nextQty,
              }
            : item,
        );
      }
      const initialQty = Math.min(product.stockQuantity, quantity);
      return [
        ...items,
        {
          productId: product.id,
          sku: product.sku,
          name: product.name,
          unitPriceBrl: product.priceBrl,
          quantity: initialQty,
          maxStock: product.stockQuantity,
        },
      ];
    });
  }

  updateQuantity(productId: number, quantity: number): void {
    if (quantity <= 0) {
      this.removeItem(productId);
      return;
    }
    this.updateAndPersist((items) =>
      items.map((item) =>
        item.productId === productId
          ? { ...item, quantity: Math.min(item.maxStock, quantity) }
          : item,
      ),
    );
  }

  removeItem(productId: number): void {
    this.updateAndPersist((items) => items.filter((item) => item.productId !== productId));
  }

  clear(): void {
    this.updateAndPersist(() => []);
  }

  openDrawer(): void {
    this._drawerOpen.set(true);
  }

  closeDrawer(): void {
    this._drawerOpen.set(false);
  }

  toggleDrawer(): void {
    this._drawerOpen.update((open) => !open);
  }

  private updateAndPersist(updater: (current: CartItem[]) => CartItem[]): void {
    const next = updater(this._items());
    this._items.set(next);
    writeStoredCart(next);
  }
}
