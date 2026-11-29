import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { AuditPage } from './audit/audit-page';
import { authGuard } from './auth/auth.guard';
import { AuthService } from './auth/auth.service';
import { DashboardPage } from './dashboard/dashboard-page';
import { LoginPage } from './auth/login-page';
import { OrdersPage } from './orders/orders-page';
import { ProductsPage } from './products/products-page';
import { ProfilePage } from './profile/profile-page';
import { RolesPage } from './roles/roles-page';
import { RosterPage } from './roster/roster-page';

const auditGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  if (auth.hasPermission('VIEW_AUDIT_LOGS')) {
    return true;
  }
  return inject(Router).createUrlTree(['/dashboard']);
};

export const routes: Routes = [
  { path: 'login', component: LoginPage },
  { path: 'dashboard', component: DashboardPage, canActivate: [authGuard] },
  { path: 'products', component: ProductsPage, canActivate: [authGuard] },
  { path: 'orders', component: OrdersPage, canActivate: [authGuard] },
  { path: 'users', component: RosterPage, canActivate: [authGuard] },
  { path: 'roles', component: RolesPage, canActivate: [authGuard] },
  { path: 'audit', component: AuditPage, canActivate: [authGuard, auditGuard] },
  { path: 'profile', component: ProfilePage, canActivate: [authGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  { path: '**', redirectTo: 'dashboard' },
];
