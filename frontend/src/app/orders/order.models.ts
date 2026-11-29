export type OrderStatus = 'PENDING' | 'APPROVED' | 'SHIPPED' | 'CANCELLED';

export interface OrderItem {
  id: number;
  productId: number;
  productNameSnapshot: string;
  unitPriceBrlSnapshot: number;
  quantity: number;
  lineTotalBrl: number;
}

export interface Order {
  id: number;
  buyerEmail: string;
  status: OrderStatus;
  totalBrl: number;
  items: OrderItem[];
  createdAt: string;
  updatedAt: string;
}

export interface OrderItemInput {
  productId: number;
  quantity: number;
}

export interface OrderCreateInput {
  items: OrderItemInput[];
}

export interface OrderStatusUpdateInput {
  status: OrderStatus;
}

export interface CartItem {
  productId: number;
  sku: string;
  name: string;
  unitPriceBrl: number;
  quantity: number;
  maxStock: number;
}

export const ORDER_STATUSES: ReadonlyArray<{ value: OrderStatus; label: string }> = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'SHIPPED', label: 'Shipped' },
  { value: 'CANCELLED', label: 'Cancelled' },
];

export function orderStatusLabel(status: OrderStatus): string {
  return ORDER_STATUSES.find((s) => s.value === status)?.label ?? status;
}
