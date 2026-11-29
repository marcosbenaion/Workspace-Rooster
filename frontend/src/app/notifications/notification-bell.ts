import { DatePipe } from '@angular/common';
import { Component, ElementRef, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { NotificationItem, NotificationType } from './notification.models';
import { NotificationService } from './notification.service';

@Component({
  selector: 'app-notification-bell',
  imports: [DatePipe],
  templateUrl: './notification-bell.html',
  styleUrl: './notification-bell.css',
  host: {
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'close()',
  },
})
export class NotificationBell {
  private readonly elementRef = inject(ElementRef<HTMLElement>);
  private readonly router = inject(Router);
  protected readonly notificationService = inject(NotificationService);

  protected readonly isOpen = signal(false);
  protected readonly badgeLabel = computed(() => {
    const count = this.notificationService.unreadCount();
    return count > 99 ? '99+' : String(count);
  });

  protected toggle(): void {
    this.isOpen.update((open) => !open);
  }

  protected close(): void {
    this.isOpen.set(false);
  }

  protected markAllRead(): void {
    this.notificationService.markAllRead();
  }

  protected openItem(item: NotificationItem): void {
    this.notificationService.markAsRead(item.id);
    this.close();
    const target = item.link === '/products' ? '/products' : '/orders';
    void this.router.navigateByUrl(target);
  }

  protected typeLabel(type: NotificationType): string {
    switch (type) {
      case 'NEW_ORDER':
        return 'Order';
      case 'ORDER_UPDATED':
        return 'Status';
      case 'LOW_STOCK':
        return 'Stock';
    }
  }

  protected onDocumentClick(event: MouseEvent): void {
    if (!this.isOpen()) return;
    const target = event.target as Node | null;
    if (target && !this.elementRef.nativeElement.contains(target)) {
      this.close();
    }
  }
}
