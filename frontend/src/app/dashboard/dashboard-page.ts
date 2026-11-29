import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuditActionTone, auditActionLabel, auditActionTone } from '../audit/audit.models';
import { AuthService } from '../auth/auth.service';
import { OrderStatus, orderStatusLabel } from '../orders/order.models';
import { categoryLabel } from '../products/product.models';
import { DashboardService } from './dashboard.service';

const BRL_FORMATTER = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
});

const DATE_FORMATTER = new Intl.DateTimeFormat('en-US', {
  dateStyle: 'medium',
  timeStyle: 'short',
});

const DONUT_RADIUS = 46;
const DONUT_CIRCUMFERENCE = 2 * Math.PI * DONUT_RADIUS;

const STATUS_META: ReadonlyArray<{ status: OrderStatus; color: string }> = [
  { status: 'PENDING', color: '#d97706' },
  { status: 'APPROVED', color: '#4f46e5' },
  { status: 'SHIPPED', color: '#15803d' },
  { status: 'CANCELLED', color: '#dc2626' },
];

export interface RevenueBarView {
  date: string;
  shortLabel: string;
  showLabel: boolean;
  revenueBrl: number;
  orderCount: number;
  x: number;
  y: number;
  width: number;
  height: number;
  labelX: number;
}

export interface DonutSegmentView {
  status: OrderStatus;
  label: string;
  color: string;
  count: number;
  percent: number;
  dashArray: string;
  dashOffset: number;
}

@Component({
  selector: 'app-dashboard-page',
  imports: [RouterLink],
  styleUrl: './dashboard-page.css',
  templateUrl: './dashboard-page.html',
})
export class DashboardPage {
  protected readonly dashboardService = inject(DashboardService);
  protected readonly auth = inject(AuthService);

  protected readonly donutRadius = DONUT_RADIUS;
  protected readonly canManageOrders = computed(() =>
    this.auth.hasPermission('MANAGE_ORDERS'),
  );
  protected readonly canViewAuditLogs = computed(() =>
    this.auth.hasPermission('VIEW_AUDIT_LOGS'),
  );

  protected readonly totalInventoryValueBrl = computed(() => {
    const m = this.dashboardService.metrics();
    if (!m) return 0;
    return m.categoryBreakdown.reduce((sum, item) => sum + item.inventoryValueBrl, 0);
  });

  protected readonly activeOrdersCount = computed(() => {
    const m = this.dashboardService.metrics();
    if (!m) return 0;
    const cancelled = m.orderCountByStatus['CANCELLED'] ?? 0;
    return Math.max(0, m.totalOrders - cancelled);
  });

  protected readonly pendingOrdersCount = computed(
    () => this.dashboardService.metrics()?.orderCountByStatus['PENDING'] ?? 0,
  );

  protected readonly maxDailyRevenue = computed(() => {
    const points = this.dashboardService.metrics()?.dailyRevenue ?? [];
    return points.reduce((max, p) => Math.max(max, p.revenueBrl), 0);
  });

  protected readonly revenueBars = computed<RevenueBarView[]>(() => {
    const points = this.dashboardService.metrics()?.dailyRevenue ?? [];
    if (points.length === 0) return [];
    const maxRev = this.maxDailyRevenue();
    const plotLeft = 12;
    const plotBottom = 144;
    const plotHeight = 128;
    const slotWidth = 536 / points.length;
    const barWidth = Math.min(24, Math.max(12, slotWidth - 10));

    return points.map((point, index) => {
      const height =
        maxRev > 0 && point.revenueBrl > 0
          ? Math.max(4, (point.revenueBrl / maxRev) * plotHeight)
          : 0;
      const slotX = plotLeft + index * slotWidth;
      const x = slotX + (slotWidth - barWidth) / 2;
      const y = plotBottom - height;
      const shortLabel = point.date.length >= 10 ? `${point.date.slice(5, 7)}/${point.date.slice(8, 10)}` : point.date;
      return {
        date: point.date,
        shortLabel,
        showLabel: index % 2 === 0 || index === points.length - 1,
        revenueBrl: point.revenueBrl,
        orderCount: point.orderCount,
        x,
        y,
        width: barWidth,
        height,
        labelX: slotX + slotWidth / 2,
      };
    });
  });

  protected readonly statusSegments = computed<DonutSegmentView[]>(() => {
    const m = this.dashboardService.metrics();
    const total = m?.totalOrders ?? 0;
    let cumulative = 0;

    return STATUS_META.map(({ status, color }) => {
      const count = m?.orderCountByStatus[status] ?? 0;
      const percent = total > 0 ? Math.round((count / total) * 100) : 0;
      const length = total > 0 ? (count / total) * DONUT_CIRCUMFERENCE : 0;
      const segment: DonutSegmentView = {
        status,
        label: orderStatusLabel(status),
        color,
        count,
        percent,
        dashArray: `${length.toFixed(2)} ${DONUT_CIRCUMFERENCE.toFixed(2)}`,
        dashOffset: -cumulative,
      };
      cumulative += length;
      return segment;
    });
  });

  protected readonly maxCategoryValue = computed(() => {
    const items = this.dashboardService.metrics()?.categoryBreakdown ?? [];
    return items.reduce((max, item) => Math.max(max, item.inventoryValueBrl), 0);
  });

  protected readonly maxTopQuantity = computed(() => {
    const items = this.dashboardService.metrics()?.topProducts ?? [];
    return items.reduce((max, item) => Math.max(max, item.quantitySold), 0);
  });

  constructor() {
    void this.dashboardService.load();
  }

  protected reload(): void {
    void this.dashboardService.load();
  }

  protected categoryBarPercent(value: number): number {
    const max = this.maxCategoryValue();
    if (max <= 0 || value <= 0) return 0;
    return Math.max(4, (value / max) * 100);
  }

  protected topProductBarPercent(qty: number): number {
    const max = this.maxTopQuantity();
    if (max <= 0 || qty <= 0) return 0;
    return Math.max(6, (qty / max) * 100);
  }

  protected formatBrl(value: number): string {
    return BRL_FORMATTER.format(value);
  }

  protected formatDate(iso: string): string {
    const parsed = new Date(iso);
    return Number.isNaN(parsed.getTime()) ? iso : DATE_FORMATTER.format(parsed);
  }

  protected categoryLabel(category: string): string {
    return categoryLabel(category);
  }

  protected actionLabel(action: string): string {
    return auditActionLabel(action);
  }

  protected actionTone(action: string): AuditActionTone {
    return auditActionTone(action);
  }
}
