import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import {
  AUDIT_ACTIONS,
  AuditActionTone,
  auditActionLabel,
  auditActionTone,
} from './audit.models';
import { AuditService } from './audit.service';

const DATE_FORMATTER = new Intl.DateTimeFormat('en-US', {
  dateStyle: 'medium',
  timeStyle: 'medium',
});

@Component({
  selector: 'app-audit-page',
  styleUrl: './audit-page.css',
  templateUrl: './audit-page.html',
})
export class AuditPage implements OnDestroy {
  protected readonly auditService = inject(AuditService);
  protected readonly auth = inject(AuthService);

  protected readonly actions = AUDIT_ACTIONS;
  protected readonly selectedAction = signal('');
  protected readonly actorQuery = signal('');

  protected readonly uniqueActorCount = computed(
    () => new Set(this.auditService.entries().map((e) => e.actorEmail)).size,
  );
  protected readonly uniqueTargetTypeCount = computed(
    () => new Set(this.auditService.entries().map((e) => e.targetType)).size,
  );
  protected readonly hasFilters = computed(
    () => this.selectedAction().length > 0 || this.actorQuery().trim().length > 0,
  );

  private searchTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    this.reload();
  }

  ngOnDestroy(): void {
    clearTimeout(this.searchTimer);
  }

  protected reload(): void {
    void this.auditService.load(this.selectedAction(), this.actorQuery());
  }

  protected onActionChange(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.selectedAction.set(value);
    this.reload();
  }

  protected onActorInput(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.actorQuery.set(value);
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.reload(), 200);
  }

  protected clearFilters(): void {
    clearTimeout(this.searchTimer);
    this.selectedAction.set('');
    this.actorQuery.set('');
    this.reload();
  }

  protected actionLabel(action: string): string {
    return auditActionLabel(action);
  }

  protected actionTone(action: string): AuditActionTone {
    return auditActionTone(action);
  }

  protected formatDate(iso: string): string {
    const parsed = new Date(iso);
    return Number.isNaN(parsed.getTime()) ? iso : DATE_FORMATTER.format(parsed);
  }
}
