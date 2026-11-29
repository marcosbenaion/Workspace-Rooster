import { Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ProductService } from '../products/product.service';
import { SlideDrawer } from '../shared/slide-drawer';
import { ToastService } from '../shared/toast.service';
import { CartService } from './cart.service';
import { OrderApiError, OrderService } from './order.service';

const BRL_FORMATTER = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
});

@Component({
  selector: 'app-cart-drawer',
  imports: [SlideDrawer],
  templateUrl: './cart-drawer.html',
})
export class CartDrawer {
  protected readonly cart = inject(CartService);
  private readonly orderService = inject(OrderService);
  private readonly productService = inject(ProductService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);

  protected readonly submitting = signal(false);
  protected readonly submitError = signal<string | null>(null);

  protected close(): void {
    this.submitError.set(null);
    this.cart.closeDrawer();
  }

  protected decrement(productId: number, currentQty: number): void {
    this.submitError.set(null);
    this.cart.updateQuantity(productId, currentQty - 1);
  }

  protected increment(productId: number, currentQty: number): void {
    this.submitError.set(null);
    this.cart.updateQuantity(productId, currentQty + 1);
  }

  protected remove(productId: number): void {
    this.submitError.set(null);
    this.cart.removeItem(productId);
  }

  protected clearCart(): void {
    this.submitError.set(null);
    this.cart.clear();
  }

  protected async submitOrder(): Promise<void> {
    if (this.cart.isEmpty() || this.submitting()) return;
    this.submitting.set(true);
    this.submitError.set(null);
    try {
      const created = await this.orderService.create({
        items: this.cart.items().map((item) => ({
          productId: item.productId,
          quantity: item.quantity,
        })),
      });
      this.cart.clear();
      this.cart.closeDrawer();
      if (this.productService.loaded()) {
        void this.productService.load();
      }
      this.toast.success(`Order #${created.id} submitted.`);
      await this.router.navigate(['/orders']);
    } catch (err) {
      const message =
        err instanceof OrderApiError
          ? err.message
          : err instanceof Error
            ? err.message
            : 'Unable to submit order.';
      this.submitError.set(message);
      this.toast.error(message);
    } finally {
      this.submitting.set(false);
    }
  }

  protected formatBrl(value: number): string {
    return BRL_FORMATTER.format(value);
  }
}
