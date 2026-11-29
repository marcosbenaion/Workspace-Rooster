import { Component, OnDestroy, computed, inject, signal, viewChild } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { RoleGateway } from '../roles/role-gateway';
import { PaginationControls } from '../shared/pagination-controls';
import { SlideDrawer } from '../shared/slide-drawer';
import { ToastService } from '../shared/toast.service';
import { ConfirmDialog } from './confirm-dialog';
import { RosterForm } from './roster-form';
import { RosterGateway } from './roster-gateway';
import { RosterMember } from './roster.models';

@Component({
  selector: 'app-roster-page',
  imports: [RosterForm, ConfirmDialog, SlideDrawer, PaginationControls],
  templateUrl: './roster-page.html',
})
export class RosterPage implements OnDestroy {
  protected readonly gateway = inject(RosterGateway);
  protected readonly roleGateway = inject(RoleGateway);
  protected readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);

  protected readonly canManageUsers = computed(() => this.auth.hasPermission('MANAGE_USERS'));
  protected readonly query = signal('');
  protected readonly editing = signal<RosterMember | null>(null);
  protected readonly drawerOpen = signal(false);
  protected readonly drawerTitle = computed(() => (this.editing() ? 'Edit User' : 'Add User'));
  protected readonly pendingDelete = signal<RosterMember | null>(null);
  protected readonly deleting = signal(false);

  private readonly formRef = viewChild(RosterForm);
  private searchTimer?: ReturnType<typeof setTimeout>;

  protected readonly adminCount = computed(
    () =>
      this.gateway.members().filter((m) => m.roles.some((r) => r.name === 'ADMIN')).length,
  );

  constructor() {
    void this.fetchMembers(0);
    if (this.canManageUsers()) {
      void this.roleGateway.load();
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.searchTimer);
  }

  protected reload(): void {
    void this.fetchMembers(this.gateway.page());
    if (this.canManageUsers()) {
      void this.roleGateway.load();
    }
  }

  protected onSearch(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.query.set(value);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => {
      void this.fetchMembers(0);
    }, 200);
  }

  protected onPageChange(nextPage: number): void {
    void this.fetchMembers(nextPage);
  }

  protected onSizeChange(nextSize: number): void {
    void this.gateway.load({
      search: this.query(),
      page: 0,
      size: nextSize,
    });
  }

  protected startCreate(): void {
    this.editing.set(null);
    this.formRef()?.resetForm();
    this.drawerOpen.set(true);
    setTimeout(() => this.formRef()?.focusFirst(), 50);
  }

  protected startEdit(member: RosterMember): void {
    this.editing.set(member);
    this.drawerOpen.set(true);
    setTimeout(() => this.formRef()?.focusFirst(), 50);
  }

  protected closeDrawer(): void {
    this.drawerOpen.set(false);
    this.editing.set(null);
  }

  protected onSaved(event: { member: RosterMember; wasEdit: boolean }): void {
    this.drawerOpen.set(false);
    this.editing.set(null);
    if (!event.wasEdit) {
      void this.fetchMembers(this.gateway.page());
    }
    this.toast.success(
      event.wasEdit
        ? `Saved changes to ${event.member.displayName}.`
        : `Added ${event.member.displayName} to the roster.`,
    );
  }

  protected async confirmDelete(): Promise<void> {
    const target = this.pendingDelete();
    if (!target) return;
    this.deleting.set(true);
    try {
      const currentPage = this.gateway.page();
      const wasLastOnPage = this.gateway.members().length === 1 && currentPage > 0;
      await this.gateway.remove(target.id);
      if (this.editing()?.id === target.id) this.closeDrawer();
      await this.fetchMembers(wasLastOnPage ? currentPage - 1 : currentPage);
      this.toast.success(`Removed ${target.displayName}.`);
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : `Unable to remove ${target.displayName}.`);
    } finally {
      this.deleting.set(false);
      this.pendingDelete.set(null);
    }
  }

  protected initials(name: string): string {
    return name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]!.toUpperCase())
      .join('');
  }

  private fetchMembers(page: number): Promise<void> {
    return this.gateway.load({
      search: this.query(),
      page,
    });
  }
}
