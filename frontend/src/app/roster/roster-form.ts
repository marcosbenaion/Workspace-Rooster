import {
  Component,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { RoleGateway } from '../roles/role-gateway';
import { RosterApiError, RosterGateway } from './roster-gateway';
import { RoleView, RosterMember, RosterMemberInput } from './roster.models';

type FieldName = 'displayName' | 'workEmail' | 'password';

const LABELS: Record<FieldName, string> = {
  displayName: 'Display name',
  workEmail: 'Work email',
  password: 'Password',
};

const DEFAULT_ADMIN_EMAIL = 'admin@local.dev';

/** Rejects whitespace-only values, matching the backend's @NotBlank. */
function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length === 0 ? { blank: true } : null;
}

@Component({
  selector: 'app-roster-form',
  imports: [ReactiveFormsModule],
  templateUrl: './roster-form.html',
})
export class RosterForm {
  private readonly gateway = inject(RosterGateway);
  protected readonly roleGateway = inject(RoleGateway);

  /** null = "add" mode; a member = "edit" mode. */
  readonly member = input<RosterMember | null>(null);
  readonly saved = output<{ member: RosterMember; wasEdit: boolean }>();
  readonly cancelled = output<void>();

  protected readonly submitting = signal(false);
  protected readonly submitted = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly selectedRoleIds = signal<number[]>([]);
  protected readonly isEdit = computed(() => this.member() !== null);
  protected readonly isProtectedAdmin = computed(
    () => this.member()?.workEmail.toLowerCase() === DEFAULT_ADMIN_EMAIL,
  );

  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  protected readonly form = new FormGroup({
    displayName: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(120), notBlank],
    }),
    workEmail: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(255)],
    }),
    password: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(100)],
    }),
  });

  constructor() {
    effect(() => {
      const member = this.member();
      const availableRoles = this.roleGateway.roles();
      untracked(() => this.resetTo(member, availableRoles));
    });
  }

  focusFirst(): void {
    this.nameInput()?.nativeElement.focus();
  }

  resetForm(): void {
    this.resetTo(this.member(), this.roleGateway.roles());
  }

  protected isRoleSelected(roleId: number): boolean {
    return this.selectedRoleIds().includes(roleId);
  }

  protected isRoleLocked(role: RoleView): boolean {
    return this.isProtectedAdmin() && role.name.toUpperCase() === 'ADMIN';
  }

  protected toggleRole(role: RoleView, checked: boolean): void {
    if (this.isRoleLocked(role)) return;
    this.selectedRoleIds.update((ids) => {
      if (checked) {
        return ids.includes(role.id) ? ids : [...ids, role.id];
      }
      return ids.filter((id) => id !== role.id);
    });
  }

  protected showError(name: FieldName): boolean {
    const control = this.form.controls[name];
    return control.invalid && (control.touched || this.submitted());
  }

  protected errorFor(name: FieldName): string {
    const errors = this.form.controls[name].errors ?? {};
    if (errors['server']) return errors['server'] as string;
    if (errors['required'] || errors['blank']) return `${LABELS[name]} is required.`;
    if (errors['email']) return 'Enter a valid email address.';
    if (errors['maxlength']) {
      return `${LABELS[name]} must be at most ${errors['maxlength'].requiredLength} characters.`;
    }
    return `${LABELS[name]} is invalid.`;
  }

  protected cancel(): void {
    this.resetTo(this.member(), this.roleGateway.roles());
    this.cancelled.emit();
  }

  protected async submit(): Promise<void> {
    this.submitted.set(true);
    this.formError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    let roleIds = this.selectedRoleIds();
    if (this.isProtectedAdmin()) {
      const adminRole = this.roleGateway.roles().find((r) => r.name.toUpperCase() === 'ADMIN');
      if (adminRole && !roleIds.includes(adminRole.id)) {
        roleIds = [...roleIds, adminRole.id];
      }
    }

    if (roleIds.length === 0) {
      this.formError.set('Assign at least one role.');
      return;
    }

    const raw = this.form.getRawValue();
    const payload: RosterMemberInput = {
      displayName: raw.displayName.trim(),
      workEmail: raw.workEmail.trim(),
      roleIds,
      ...(raw.password.trim() ? { password: raw.password } : {}),
    };
    const editing = this.member();

    this.submitting.set(true);
    try {
      const result = editing
        ? await this.gateway.update(editing.id, payload)
        : await this.gateway.create(payload);
      if (!editing) this.resetTo(null, this.roleGateway.roles());
      this.saved.emit({ member: result, wasEdit: editing !== null });
    } catch (err) {
      this.applyServerError(err);
    } finally {
      this.submitting.set(false);
    }
  }

  private applyServerError(err: unknown): void {
    if (!(err instanceof RosterApiError)) {
      this.formError.set('Something went wrong. Please try again.');
      return;
    }
    switch (err.status) {
      case 409:
        if (err.message.toLowerCase().includes('email')) {
          this.setServerError('workEmail', err.message);
        } else {
          this.formError.set(err.message);
        }
        break;
      case 400: {
        const entries = Object.entries(err.fieldErrors);
        entries.forEach(([field, message]) => {
          if (field in this.form.controls) this.setServerError(field as FieldName, message);
        });
        if (entries.length === 0) this.formError.set(err.message);
        break;
      }
      case 404:
        this.formError.set('This member no longer exists. It may have been removed elsewhere.');
        break;
      default:
        this.formError.set(err.message);
    }
  }

  /** Server errors clear automatically on the next edit (validators re-run). */
  private setServerError(name: FieldName, message: string): void {
    const control = this.form.controls[name];
    control.setErrors({ ...(control.errors ?? {}), server: message });
    control.markAsTouched();
  }

  private resetTo(member: RosterMember | null, availableRoles: readonly RoleView[]): void {
    this.form.reset(
      member
        ? {
            displayName: member.displayName,
            workEmail: member.workEmail,
            password: '',
          }
        : { displayName: '', workEmail: '', password: '' },
    );

    if (member) {
      this.selectedRoleIds.set(member.roles.map((r) => r.id));
    } else {
      const standardRole = availableRoles.find((r) => r.name.toUpperCase() === 'STANDARD_USER');
      const fallback = standardRole ?? availableRoles[0];
      this.selectedRoleIds.set(fallback ? [fallback.id] : []);
    }

    this.submitted.set(false);
    this.formError.set(null);
  }
}
