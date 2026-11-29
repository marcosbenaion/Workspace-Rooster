import { DOCUMENT } from '@angular/common';
import { Component, DestroyRef, effect, inject, input, output } from '@angular/core';

@Component({
  selector: 'app-slide-drawer',
  templateUrl: './slide-drawer.html',
  styleUrl: './slide-drawer.css',
  host: {
    '(document:keydown.escape)': 'onEscape($event)',
  },
})
export class SlideDrawer {
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly title = input<string>('');
  readonly closed = output<void>();

  constructor() {
    effect(() => {
      this.document.body.style.overflow = this.open() ? 'hidden' : '';
    });

    this.destroyRef.onDestroy(() => {
      this.document.body.style.overflow = '';
    });
  }

  protected close(): void {
    this.closed.emit();
  }

  protected onBackdropClick(): void {
    this.closed.emit();
  }

  protected onEscape(event: Event): void {
    if (!this.open()) return;
    event.preventDefault();
    this.closed.emit();
  }
}
