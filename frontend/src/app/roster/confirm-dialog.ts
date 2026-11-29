import { Component, ElementRef, afterRenderEffect, input, output, viewChild } from '@angular/core';
import { RosterMember } from './roster.models';

/** Modal confirmation for irreversible deletes, built on the native <dialog> element. */
@Component({
  selector: 'app-confirm-dialog',
  template: `
    <dialog
      #dialog
      class="dialog"
      role="alertdialog"
      aria-labelledby="confirm-title"
      aria-describedby="confirm-desc"
      (cancel)="onCancel($event)"
    >
      @if (member(); as m) {
        <h2 id="confirm-title">Remove {{ m.displayName }}?</h2>
        <p id="confirm-desc">
          This permanently deletes <strong>{{ m.workEmail }}</strong> from the roster.
          This action cannot be undone.
        </p>
        <div class="dialog__actions">
          <button type="button" class="btn btn--ghost" autofocus [disabled]="busy()" (click)="cancelled.emit()">
            Keep member
          </button>
          <button type="button" class="btn btn--danger" [disabled]="busy()" (click)="confirmed.emit()">
            {{ busy() ? 'Removing…' : 'Remove permanently' }}
          </button>
        </div>
      }
    </dialog>
  `,
})
export class ConfirmDialog {
  readonly member = input<RosterMember | null>(null);
  readonly busy = input(false);
  readonly confirmed = output<void>();
  readonly cancelled = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    afterRenderEffect(() => {
      const el = this.dialog().nativeElement;
      const shouldOpen = this.member() !== null;
      if (shouldOpen && !el.open) el.showModal?.();
      if (!shouldOpen && el.open) el.close();
    });
  }

  /** Esc key: treat as "keep", unless a delete is already in flight. */
  protected onCancel(event: Event): void {
    event.preventDefault();
    if (!this.busy()) this.cancelled.emit();
  }
}
