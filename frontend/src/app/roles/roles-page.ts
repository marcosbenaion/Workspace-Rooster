import { Component, computed, inject, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { AuthService } from '../auth/auth.service';
import { RosterApiError } from '../roster/roster-gateway';
import { PermissionName, RoleInput, RoleView } from '../roster/roster.models';
import { SlideDrawer } from '../shared/slide-drawer';
import { ToastService } from '../shared/toast.service';
import { RoleGateway } from './role-gateway';

const REQUIRED_ADMIN_PERMS: readonly PermissionName[] = ['MANAGE_USERS', 'MANAGE_ROLES'];

function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length === 0 ? { blank: true } : null;
}

@Component({
  selector: 'app-roles-page',
  imports: [ReactiveFormsModule, SlideDrawer],
  templateUrl: './roles-page.html',
})
export class RolesPage {
  protected readonly gateway = inject(RoleGateway);
  protected readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);

  protected readonly canManageRoles = computed(() => this.auth.hasPermission('MANAGE_ROLES'));
  protected readonly editing = signal<RoleView | null>(null);
  protected readonly drawerOpen = signal(false);
  protected readonly drawerTitle = computed(() => (this.editing() ? 'Edit Role' : 'Add Role'));
  protected readonly pendingDelete = signal<RoleView | null>(null);
  protected readonly deleting = signal(false);
  protected readonly submitting = signal(false);
  protected readonly submitted = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly selectedPermissions = signal<PermissionName[]>(['VIEW_USERS']);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(64), notBlank],
    }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(255)],
    }),
  });

  constructor() {
    void this.gateway.load();
  }

  protected reload(): void {
    void this.gateway.load();
  }

  protected startCreate(): void {
    this.editing.set(null);
    this.form.controls.name.enable();
    this.form.reset({ name: '', description: '' });
    this.selectedPermissions.set(['VIEW_USERS']);
    this.submitted.set(false);
    this.formError.set(null);
    this.drawerOpen.set(true);
  }

  protected startEdit(role: RoleView): void {
    this.editing.set(role);
    this.form.reset({ name: role.name, description: role.description ?? '' });
    if (role.systemProtected) {
      this.form.controls.name.disable();
    } else {
      this.form.controls.name.enable();
    }
    this.selectedPermissions.set([...role.permissions]);
    this.submitted.set(false);
    this.formError.set(null);
    this.drawerOpen.set(true);
  }

  protected closeDrawer(): void {
    this.drawerOpen.set(false);
    this.editing.set(null);
    this.submitted.set(false);
    this.formError.set(null);
  }

  protected isPermissionSelected(perm: PermissionName): boolean {
    return this.selectedPermissions().includes(perm);
  }

  protected isPermissionLocked(perm: PermissionName): boolean {
    const current = this.editing();
    return Boolean(
      current?.systemProtected &&
        current.name.toUpperCase() === 'ADMIN' &&
        REQUIRED_ADMIN_PERMS.includes(perm),
    );
  }

  protected togglePermission(perm: PermissionName, checked: boolean): void {
    if (this.isPermissionLocked(perm)) return;
    this.selectedPermissions.update((list) => {
      if (checked) {
        return list.includes(perm) ? list : [...list, perm];
      }
      return list.filter((p) => p !== perm);
    });
  }

  protected showNameError(): boolean {
    const c = this.form.controls.name;
    return c.enabled && c.invalid && (c.touched || this.submitted());
  }

  protected async submit(): Promise<void> {
    this.submitted.set(true);
    this.formError.set(null);

    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (this.selectedPermissions().length === 0) {
      this.formError.set('Select at least one permission.');
      return;
    }

    const raw = this.form.getRawValue();
    const current = this.editing();
    const payload: RoleInput = {
      name: current?.systemProtected ? current.name : raw.name.trim(),
      description: raw.description.trim(),
      permissions: this.selectedPermissions(),
    };

    this.submitting.set(true);
    try {
      if (current) {
        const updated = await this.gateway.update(current.id, payload);
        this.toast.success(`Updated role ${updated.name}.`);
      } else {
        const created = await this.gateway.create(payload);
        this.toast.success(`Created role ${created.name}.`);
      }
      this.closeDrawer();
    } catch (err) {
      const message =
        err instanceof RosterApiError ? err.message : 'Unable to save role. Please try again.';
      this.formError.set(message);
      this.toast.error(message);
    } finally {
      this.submitting.set(false);
    }
  }

  protected async confirmDelete(): Promise<void> {
    const target = this.pendingDelete();
    if (!target) return;
    this.deleting.set(true);
    try {
      await this.gateway.remove(target.id);
      if (this.editing()?.id === target.id) {
        this.closeDrawer();
      }
      this.toast.success(`Deleted role ${target.name}.`);
    } catch (err) {
      this.toast.error(err instanceof Error ? err.message : `Unable to delete role ${target.name}.`);
    } finally {
      this.deleting.set(false);
      this.pendingDelete.set(null);
    }
  }
}
