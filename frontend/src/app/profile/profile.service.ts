import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL, AuthService } from '../auth/auth.service';
import { ApiErrorBody, RosterMember } from '../roster/roster.models';

export interface ProfileUpdatePayload {
  displayName: string;
}

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
}

export interface ActiveSession {
  id: number;
  deviceInfo: string;
  createdAt: string;
  expiresAt: string;
}

export class ProfileApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly fieldErrors: Record<string, string> = {},
  ) {
    super(message);
    this.name = 'ProfileApiError';
  }
}

@Injectable({ providedIn: 'root' })
export class ProfileService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  async getMe(): Promise<RosterMember> {
    try {
      const user = await firstValueFrom(this.http.get<RosterMember>(`${API_BASE_URL}/me`));
      this.auth.updateStoredUser(user);
      return user;
    } catch (err) {
      throw this.toApiError(err, 'Unable to load your profile.');
    }
  }

  async updateProfile(payload: ProfileUpdatePayload): Promise<RosterMember> {
    try {
      const updated = await firstValueFrom(
        this.http.patch<RosterMember>(`${API_BASE_URL}/me/profile`, payload),
      );
      this.auth.updateStoredUser(updated);
      return updated;
    } catch (err) {
      throw this.toApiError(err, 'Unable to update display name.');
    }
  }

  async changePassword(payload: ChangePasswordPayload): Promise<void> {
    try {
      await firstValueFrom(
        this.http.post<void>(`${API_BASE_URL}/me/change-password`, payload),
      );
    } catch (err) {
      throw this.toApiError(err, 'Unable to change password.');
    }
  }

  async listSessions(): Promise<ActiveSession[]> {
    try {
      return await firstValueFrom(
        this.http.get<ActiveSession[]>(`${API_BASE_URL}/me/sessions`),
      );
    } catch (err) {
      throw this.toApiError(err, 'Unable to load active sessions.');
    }
  }

  async revokeSession(id: number): Promise<void> {
    try {
      await firstValueFrom(this.http.delete<void>(`${API_BASE_URL}/me/sessions/${id}`));
    } catch (err) {
      throw this.toApiError(err, 'Unable to revoke session.');
    }
  }

  private toApiError(raw: unknown, fallback: string): ProfileApiError {
    if (raw instanceof HttpErrorResponse) {
      if (raw.status === 0) {
        return new ProfileApiError(
          `Cannot reach the API at ${API_BASE_URL}. Is the backend running?`,
          0,
        );
      }
      const body =
        raw.error && typeof raw.error === 'object' ? (raw.error as Partial<ApiErrorBody>) : null;
      return new ProfileApiError(
        body?.message ?? `${fallback} (${raw.status} ${raw.statusText})`,
        raw.status,
        body?.fieldErrors ?? {},
      );
    }
    return new ProfileApiError(raw instanceof Error ? raw.message : fallback, 0);
  }
}
