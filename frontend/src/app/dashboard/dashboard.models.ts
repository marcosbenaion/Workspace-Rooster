import { AuditLogEntry } from '../audit/audit.models';

export interface DailyRevenuePoint {
  date: string;
  revenueBrl: number;
  orderCount: number;
}

export interface CategoryBreakdownItem {
  category: string;
  productCount: number;
  totalStock: number;
  inventoryValueBrl: number;
}

export interface TopProductItem {
  productId: number;
  sku: string;
  productName: string;
  quantitySold: number;
  revenueBrl: number;
}

export interface LowStockProductItem {
  id: number;
  sku: string;
  name: string;
  category: string;
  stockQuantity: number;
  priceBrl: number;
}

export interface DashboardMetrics {
  totalRevenueBrl: number;
  totalOrders: number;
  orderCountByStatus: Record<string, number>;
  dailyRevenue: DailyRevenuePoint[];
  categoryBreakdown: CategoryBreakdownItem[];
  topProducts: TopProductItem[];
  lowStockProducts: LowStockProductItem[];
  totalProducts: number;
  activeProducts: number;
  totalUsers: number;
  recentAuditLogs: AuditLogEntry[];
}
