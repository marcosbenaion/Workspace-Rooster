import { Component, computed, input, output } from '@angular/core';

@Component({
  selector: 'app-pagination-controls',
  templateUrl: './pagination-controls.html',
  styleUrl: './pagination-controls.css',
})
export class PaginationControls {
  readonly page = input<number>(0);
  readonly size = input<number>(10);
  readonly totalElements = input<number>(0);
  readonly totalPages = input<number>(0);
  readonly disabled = input<boolean>(false);
  readonly pageSizes = input<readonly number[]>([10, 25, 50]);

  readonly pageChange = output<number>();
  readonly sizeChange = output<number>();

  protected readonly safeTotalPages = computed(() => Math.max(1, this.totalPages()));

  protected readonly rangeStart = computed(() => {
    if (this.totalElements() === 0) return 0;
    return this.page() * this.size() + 1;
  });

  protected readonly rangeEnd = computed(() => {
    if (this.totalElements() === 0) return 0;
    return Math.min(this.totalElements(), (this.page() + 1) * this.size());
  });

  protected readonly canPrev = computed(() => !this.disabled() && this.page() > 0);
  protected readonly canNext = computed(
    () => !this.disabled() && this.page() + 1 < this.totalPages(),
  );

  protected prev(): void {
    if (this.canPrev()) {
      this.pageChange.emit(this.page() - 1);
    }
  }

  protected next(): void {
    if (this.canNext()) {
      this.pageChange.emit(this.page() + 1);
    }
  }

  protected onSizeSelect(event: Event): void {
    const nextSize = Number((event.target as HTMLSelectElement).value);
    if (Number.isFinite(nextSize) && nextSize > 0 && nextSize !== this.size()) {
      this.sizeChange.emit(nextSize);
    }
  }
}
