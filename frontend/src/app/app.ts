import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './auth/auth.service';
import { NotificationBell } from './notifications/notification-bell';
import { NotificationService } from './notifications/notification.service';
import { CartDrawer } from './orders/cart-drawer';
import { CartService } from './orders/cart.service';
import { ToastContainer } from './shared/toast-container';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, NotificationBell, CartDrawer, ToastContainer],
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly cart = inject(CartService);
  private readonly notifications = inject(NotificationService);

  protected readonly showRolesTab = computed(
    () => this.auth.hasPermission('MANAGE_ROLES') || this.auth.hasPermission('VIEW_USERS'),
  );
  protected readonly showAuditTab = computed(() => this.auth.hasPermission('VIEW_AUDIT_LOGS'));

  protected logout(): void {
    this.notifications.disconnect();
    this.cart.closeDrawer();
    this.auth.logout();
  }
}
