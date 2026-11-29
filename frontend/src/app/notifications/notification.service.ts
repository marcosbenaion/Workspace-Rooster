import { HttpClient } from '@angular/common/http';
import { DestroyRef, Injectable, computed, effect, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE_URL, AuthService } from '../auth/auth.service';
import { ToastService } from '../shared/toast.service';
import { NotificationEvent, NotificationItem } from './notification.models';

const MAX_ITEMS = 30;
const MAX_READ_IDS = 100;
const READ_STORAGE_PREFIX = 'workspace_roster_notifications_read:';

function readStorageKey(email: string | null | undefined): string | null {
  if (!email) return null;
  return `${READ_STORAGE_PREFIX}${email.trim().toLowerCase()}`;
}

function loadReadIds(email: string | null | undefined): string[] {
  const key = readStorageKey(email);
  if (!key || typeof localStorage === 'undefined') return [];
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((id): id is string => typeof id === 'string') : [];
  } catch {
    return [];
  }
}

function persistReadIds(email: string | null | undefined, ids: string[]): void {
  const key = readStorageKey(email);
  if (!key || typeof localStorage === 'undefined') return;
  try {
    localStorage.setItem(key, JSON.stringify(ids.slice(-MAX_READ_IDS)));
  } catch {
    /* ignore storage quota errors */
  }
}

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly _notifications = signal<NotificationItem[]>([]);
  private readonly _connected = signal(false);

  readonly notifications = this._notifications.asReadonly();
  readonly connected = this._connected.asReadonly();
  readonly unreadCount = computed(() => this._notifications().filter((item) => !item.read).length);

  private eventSource: EventSource | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectAttempt = 0;
  private activeToken: string | null = null;
  private activeEmail: string | null = null;
  private readIds = new Set<string>();

  constructor() {
    effect(() => {
      const token = this.auth.token();
      const email = this.auth.user()?.workEmail ?? null;
      if (token) {
        if (token !== this.activeToken) {
          this.connect(token, email);
        }
      } else {
        this.disconnect();
      }
    });

    this.destroyRef.onDestroy(() => this.disconnect());
  }

  markAsRead(id: string): void {
    if (!id) return;
    this.readIds.add(id);
    persistReadIds(this.activeEmail, Array.from(this.readIds));
    this._notifications.update((items) =>
      items.map((item) => (item.id === id ? { ...item, read: true } : item)),
    );
  }

  markAllRead(): void {
    const current = this._notifications();
    if (current.length === 0) return;
    for (const item of current) {
      this.readIds.add(item.id);
    }
    persistReadIds(this.activeEmail, Array.from(this.readIds));
    this._notifications.update((items) => items.map((item) => ({ ...item, read: true })));
  }

  disconnect(): void {
    this.clearReconnectTimer();
    this.closeEventSource();
    this.activeToken = null;
    this.activeEmail = null;
    this.reconnectAttempt = 0;
    this.readIds.clear();
    this._connected.set(false);
    this._notifications.set([]);
  }

  private connect(token: string, email: string | null): void {
    this.clearReconnectTimer();
    this.closeEventSource();
    this.activeToken = token;
    this.activeEmail = email;
    this.reconnectAttempt = 0;
    this.readIds = new Set(loadReadIds(email));

    void this.loadRecent(token);
    this.openStream(token);
  }

  private async loadRecent(token: string): Promise<void> {
    try {
      const recent = await firstValueFrom(
        this.http.get<NotificationEvent[]>(`${API_BASE_URL}/notifications/recent`),
      );
      if (this.activeToken !== token || !Array.isArray(recent)) return;
      this.mergeIncomingEvents(recent);
    } catch {
      /* ignore transient initial fetch failures; stream remains active */
    }
  }

  private openStream(token: string): void {
    if (typeof EventSource === 'undefined' || this.activeToken !== token) {
      return;
    }

    const url = `${API_BASE_URL}/notifications/stream?token=${encodeURIComponent(token)}`;
    const source = new EventSource(url);
    this.eventSource = source;

    source.onopen = () => {
      if (this.eventSource !== source) return;
      this.reconnectAttempt = 0;
      this._connected.set(true);
    };

    source.addEventListener('connected', () => {
      if (this.eventSource !== source) return;
      this.reconnectAttempt = 0;
      this._connected.set(true);
    });

    source.addEventListener('notification', (rawEvent: Event) => {
      if (this.eventSource !== source) return;
      const messageEvent = rawEvent as MessageEvent<string>;
      try {
        const payload = JSON.parse(messageEvent.data) as NotificationEvent;
        if (!payload || !payload.id) return;
        const inserted = this.prependLiveEvent(payload);
        if (inserted) {
          this.toast.info(`${payload.title}: ${payload.message}`);
        }
      } catch {
        /* ignore malformed SSE frames */
      }
    });

    source.onerror = () => {
      if (this.eventSource !== source) return;
      this.closeEventSource();
      this._connected.set(false);
      if (this.activeToken === token && this.auth.token() === token) {
        this.scheduleReconnect(token);
      }
    };
  }

  private scheduleReconnect(token: string): void {
    this.clearReconnectTimer();
    const delayMs = Math.min(30_000, 1_000 * 2 ** this.reconnectAttempt);
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      if (this.activeToken === token && this.auth.token() === token) {
        this.openStream(token);
      }
    }, delayMs);
  }

  private mergeIncomingEvents(events: NotificationEvent[]): void {
    this._notifications.update((existing) => {
      const byId = new Map<string, NotificationItem>();
      for (const item of existing) {
        byId.set(item.id, { ...item, read: item.read || this.readIds.has(item.id) });
      }
      for (const event of events) {
        const prev = byId.get(event.id);
        byId.set(event.id, {
          ...event,
          read: (prev?.read ?? false) || this.readIds.has(event.id),
        });
      }
      return Array.from(byId.values())
        .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))
        .slice(0, MAX_ITEMS);
    });
  }

  private prependLiveEvent(event: NotificationEvent): boolean {
    const exists = this._notifications().some((item) => item.id === event.id);
    const nextItem: NotificationItem = {
      ...event,
      read: this.readIds.has(event.id),
    };
    this._notifications.update((items) => {
      const filtered = items.filter((item) => item.id !== event.id);
      return [nextItem, ...filtered].slice(0, MAX_ITEMS);
    });
    return !exists;
  }

  private closeEventSource(): void {
    if (this.eventSource) {
      this.eventSource.close();
      this.eventSource = null;
    }
  }

  private clearReconnectTimer(): void {
    if (this.reconnectTimer !== null) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }
}
