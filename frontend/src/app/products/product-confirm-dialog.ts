import { Component, ElementRef, afterRenderEffect, input, output, viewChild } from '@angular/core';
import { Product } from './product.models';

/** Modal confirmation for irreversible product deletions, built on native <dialog>. */
@Component({
  selector: 'app-product-confirm-dialog',
  template: `
    <dialog
      #dialog
      class="dialog"
      role="alertdialog"
      aria-labelledby="product-confirm-title"
      aria-describedby="product-confirm-desc"
      (cancel)="onCancel($event)"
    >
      @if (product(); as p) {
        <h2 id="product-confirm-title">Delete {{ p.name }}?</h2>
        <p id="product-confirm-desc">
          This permanently deletes SKU <strong>{{ p.sku }}</strong> from the catalog.
          This action cannot be undone.
        </p>
        <div class="dialog__actions">
          <button type="button" class="btn btn--ghost" autofocus [disabled]="busy()" (click)="cancelled.emit()">
            Keep product
          </button>
          <button type="button" class="btn btn--danger" [disabled]="busy()" (click)="confirmed.emit()">
            {{ busy() ? 'Deleting…' : 'Delete permanently' }}
          </button>
        </div>
      }
    </dialog>
  `,
})
export class ProductConfirmDialog {
  readonly product = input<Product | null>(null);
  readonly busy = input(false);
  readonly confirmed = output<void>();
  readonly cancelled = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    afterRenderEffect(() => {
      const el = this.dialog().nativeElement;
      const shouldOpen = this.product() !== null;
      if (shouldOpen && !el.open) el.showModal?.();
      if (!shouldOpen && el.open) el.close();
    });
  }

  protected onCancel(event: Event): void {
    event.preventDefault();
    if (!this.busy()) this.cancelled.emit();
  }
}
