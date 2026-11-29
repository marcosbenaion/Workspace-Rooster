import { Component, computed, inject, signal } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { ProductService } from '../products/product.service';
import { ToastService } from '../shared/toast.service';
import { ORDER_STATUSES, Order, OrderStatus, orderStatusLabel } from './order.models';
import { OrderService } from './order.service';

const BRL_FORMATTER = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
});

const DATE_FORMATTER = new Intl.DateTimeFormat('en-US', {
  dateStyle: 'medium',
  timeStyle: 'short',
});

@Component({
  selector: 'app-orders-page',
  templateUrl: './orders-page.html',
})
export class OrdersPage {
  protected readonly orderService = inject(OrderService);
  protected readonly auth = inject(AuthService);
  private readonly productService = inject(ProductService);
  private readonly toast = inject(ToastService);

  protected readonly canManageOrders = computed(() =>
    this.auth.hasPermission('MANAGE_ORDERS'),
  );
  protected readonly selectedStatus = signal<OrderStatus | 'ALL'>('ALL');
  protected readonly busyOrderId = signal<number | null>(null);
  protected readonly downloadingOrderId = signal<number | null>(null);
  protected readonly statusOptions = ORDER_STATUSES;

  protected readonly filteredOrders = computed(() => {
    const all = this.orderService.orders();
    if (!this.canManageOrders()) return all;
    const filter = this.selectedStatus();
    return filter === 'ALL' ? all : all.filter((o) => o.status === filter);
  });

  protected readonly pendingCount = computed(
    () => this.orderService.orders().filter((o) => o.status === 'PENDING').length,
  );

  protected readonly totalValueBrl = computed(() =>
    this.orderService
      .orders()
      .filter((o) => o.status !== 'CANCELLED')
      .reduce((sum, o) => sum + o.totalBrl, 0),
  );

  constructor() {
    void this.orderService.load();
  }

  protected reload(): void {
    void this.orderService.load();
  }

  protected setStatusFilter(status: OrderStatus | 'ALL'): void {
    this.selectedStatus.set(status);
  }

  protected countByStatus(status: OrderStatus | 'ALL'): number {
    const all = this.orderService.orders();
    return status === 'ALL' ? all.length : all.filter((o) => o.status === status).length;
  }

  protected async transition(order: Order, nextStatus: OrderStatus): Promise<void> {
    if (this.busyOrderId() !== null) return;
    this.busyOrderId.set(order.id);
    try {
      const updated = await this.orderService.updateStatus(order.id, nextStatus);
      if (nextStatus === 'CANCELLED' && this.productService.loaded()) {
        void this.productService.load();
      }
      this.toast.success(`Order #${updated.id} marked as ${orderStatusLabel(updated.status)}.`);
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : 'Unable to update order status.');
    } finally {
      this.busyOrderId.set(null);
    }
  }

  protected async downloadReceipt(order: Order): Promise<void> {
    if (this.downloadingOrderId() !== null) return;
    this.downloadingOrderId.set(order.id);
    try {
      const blob = await this.orderService.downloadReceipt(order.id);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = `order-${order.id}.pdf`;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
      this.toast.success(`Downloaded order-${order.id}.pdf.`);
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : 'Unable to download order receipt.');
    } finally {
      this.downloadingOrderId.set(null);
    }
  }

  protected formatBrl(value: number): string {
    return BRL_FORMATTER.format(value);
  }

  protected formatDate(iso: string): string {
    const parsed = new Date(iso);
    return Number.isNaN(parsed.getTime()) ? iso : DATE_FORMATTER.format(parsed);
  }

  protected statusLabel(status: OrderStatus | 'ALL'): string {
    return status === 'ALL' ? 'All' : orderStatusLabel(status);
  }
}
