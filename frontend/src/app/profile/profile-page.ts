import { DatePipe } from '@angular/common';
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
import { RosterMember } from '../roster/roster.models';
import { ToastService } from '../shared/toast.service';
import { ActiveSession, ProfileApiError, ProfileService } from './profile.service';

function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length === 0 ? { blank: true } : null;
}

function passwordsMatch(group: AbstractControl): ValidationErrors | null {
  const next = group.get('newPassword')?.value as string | undefined;
  const confirm = group.get('confirmPassword')?.value as string | undefined;
  if (!next || !confirm) return null;
  return next === confirm ? null : { mismatch: true };
}

@Component({
  selector: 'app-profile-page',
  imports: [ReactiveFormsModule, DatePipe],
  templateUrl: './profile-page.html',
  styleUrl: './profile-page.css',
})
export class ProfilePage {
  private readonly profileService = inject(ProfileService);
  private readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);

  protected readonly profile = signal<RosterMember | null>(this.auth.user());
  protected readonly loading = signal(false);
  protected readonly loadError = signal<string | null>(null);

  protected readonly savingProfile = signal(false);
  protected readonly profileSubmitted = signal(false);
  protected readonly profileError = signal<string | null>(null);

  protected readonly changingPassword = signal(false);
  protected readonly passwordSubmitted = signal(false);
  protected readonly passwordError = signal<string | null>(null);

  protected readonly sessions = signal<ActiveSession[]>([]);
  protected readonly loadingSessions = signal(false);
  protected readonly sessionsError = signal<string | null>(null);
  protected readonly revokingSessionId = signal<number | null>(null);

  protected readonly initials = computed(() => {
    const name = this.profile()?.displayName ?? '';
    return name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]!.toUpperCase())
      .join('');
  });

  protected readonly profileForm = new FormGroup({
    displayName: new FormControl(this.auth.user()?.displayName ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(120), notBlank],
    }),
  });

  protected readonly passwordForm = new FormGroup(
    {
      currentPassword: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required],
      }),
      newPassword: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required, Validators.minLength(6), Validators.maxLength(100)],
      }),
      confirmPassword: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required],
      }),
    },
    { validators: passwordsMatch },
  );

  constructor() {
    void this.loadProfile();
  }

  protected async loadProfile(): Promise<void> {
    this.loading.set(true);
    this.loadError.set(null);
    const sessionsPromise = this.loadSessions();
    try {
      const me = await this.profileService.getMe();
      this.profile.set(me);
      this.profileForm.patchValue({ displayName: me.displayName });
    } catch (err) {
      this.loadError.set(err instanceof Error ? err.message : 'Unable to load profile.');
    } finally {
      this.loading.set(false);
    }
    await sessionsPromise;
  }

  protected async loadSessions(): Promise<void> {
    this.loadingSessions.set(true);
    this.sessionsError.set(null);
    try {
      const items = await this.profileService.listSessions();
      this.sessions.set(items);
    } catch (err) {
      this.sessionsError.set(err instanceof Error ? err.message : 'Unable to load active sessions.');
    } finally {
      this.loadingSessions.set(false);
    }
  }

  protected async revokeSession(session: ActiveSession): Promise<void> {
    this.revokingSessionId.set(session.id);
    this.sessionsError.set(null);
    try {
      await this.profileService.revokeSession(session.id);
      this.sessions.update((items) => items.filter((item) => item.id !== session.id));
      this.toast.success('Session revoked.');
    } catch (err) {
      const message = err instanceof ProfileApiError ? err.message : 'Unable to revoke session.';
      this.sessionsError.set(message);
      this.toast.error(message);
    } finally {
      this.revokingSessionId.set(null);
    }
  }

  protected showDisplayNameError(): boolean {
    const c = this.profileForm.controls.displayName;
    return c.invalid && (c.touched || this.profileSubmitted());
  }

  protected showPasswordFieldError(name: 'currentPassword' | 'newPassword' | 'confirmPassword'): boolean {
    const c = this.passwordForm.controls[name];
    return c.invalid && (c.touched || this.passwordSubmitted());
  }

  protected showMismatchError(): boolean {
    const confirm = this.passwordForm.controls.confirmPassword;
    return Boolean(
      this.passwordForm.hasError('mismatch') &&
        confirm.valid &&
        (confirm.touched || this.passwordSubmitted()),
    );
  }

  protected async submitProfile(): Promise<void> {
    this.profileSubmitted.set(true);
    this.profileError.set(null);
    if (this.profileForm.invalid) {
      this.profileForm.markAllAsTouched();
      return;
    }

    this.savingProfile.set(true);
    try {
      const updated = await this.profileService.updateProfile({
        displayName: this.profileForm.controls.displayName.value.trim(),
      });
      this.profile.set(updated);
      this.profileForm.patchValue({ displayName: updated.displayName });
      this.profileSubmitted.set(false);
      this.toast.success('Display name updated.');
    } catch (err) {
      const message =
        err instanceof ProfileApiError ? err.message : 'Unable to update display name.';
      this.profileError.set(message);
      this.toast.error(message);
    } finally {
      this.savingProfile.set(false);
    }
  }

  protected async submitPassword(): Promise<void> {
    this.passwordSubmitted.set(true);
    this.passwordError.set(null);
    if (this.passwordForm.invalid) {
      this.passwordForm.markAllAsTouched();
      return;
    }

    this.changingPassword.set(true);
    try {
      const { currentPassword, newPassword } = this.passwordForm.getRawValue();
      await this.profileService.changePassword({ currentPassword, newPassword });
      this.passwordForm.reset({ currentPassword: '', newPassword: '', confirmPassword: '' });
      this.passwordSubmitted.set(false);
      this.toast.success('Password changed successfully.');
    } catch (err) {
      let message = 'Unable to change password.';
      if (err instanceof ProfileApiError) {
        message = err.fieldErrors['currentPassword'] ?? err.message;
      }
      this.passwordError.set(message);
      this.toast.error(message);
    } finally {
      this.changingPassword.set(false);
    }
  }
}
