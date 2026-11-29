export type NotificationType = 'NEW_ORDER' | 'ORDER_UPDATED' | 'LOW_STOCK';

export interface NotificationEvent {
  id: string;
  type: NotificationType;
  title: string;
  message: string;
  link: string;
  createdAt: string;
}

export interface NotificationItem extends NotificationEvent {
  read: boolean;
}
