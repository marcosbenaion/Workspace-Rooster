export interface AuditLogEntry {
  id: number;
  actorEmail: string;
  action: string;
  targetType: string;
  targetId: string;
  details: string;
  createdAt: string;
}

export interface AuditActionOption {
  value: string;
  label: string;
}

export type AuditActionTone = 'created' | 'updated' | 'deleted' | 'status' | 'default';

export const AUDIT_ACTIONS: readonly AuditActionOption[] = [
  { value: 'USER_CREATED', label: 'User Created' },
  { value: 'USER_UPDATED', label: 'User Updated' },
  { value: 'USER_DELETED', label: 'User Deleted' },
  { value: 'ROLE_CREATED', label: 'Role Created' },
  { value: 'ROLE_UPDATED', label: 'Role Updated' },
  { value: 'ROLE_DELETED', label: 'Role Deleted' },
  { value: 'PRODUCT_CREATED', label: 'Product Created' },
  { value: 'PRODUCT_UPDATED', label: 'Product Updated' },
  { value: 'PRODUCT_DELETED', label: 'Product Deleted' },
  { value: 'ORDER_CREATED', label: 'Order Created' },
  { value: 'ORDER_STATUS_CHANGED', label: 'Order Status Changed' },
];

const ACTION_LABELS = new Map<string, string>(AUDIT_ACTIONS.map((a) => [a.value, a.label]));

export function auditActionLabel(action: string): string {
  return ACTION_LABELS.get(action) ?? action;
}

export function auditActionTone(action: string): AuditActionTone {
  if (action.endsWith('_CREATED')) return 'created';
  if (action.endsWith('_UPDATED')) return 'updated';
  if (action.endsWith('_DELETED')) return 'deleted';
  if (action === 'ORDER_STATUS_CHANGED') return 'status';
  return 'default';
}
