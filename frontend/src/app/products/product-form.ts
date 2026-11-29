import {
  Component,
  ElementRef,
  OnDestroy,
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
import { API_BASE_URL } from '../auth/auth.service';
import {
  PRODUCT_CATEGORIES,
  Product,
  ProductInput,
  resolveProductImageUrl,
} from './product.models';
import { ProductApiError, ProductService } from './product.service';

const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
const ALLOWED_IMAGE_MIME_TYPES = new Set(['image/png', 'image/jpeg', 'image/webp']);

type FieldName =
  | 'sku'
  | 'name'
  | 'category'
  | 'brand'
  | 'priceBrl'
  | 'stockQuantity'
  | 'imageUrl'
  | 'description';

const LABELS: Record<FieldName, string> = {
  sku: 'SKU',
  name: 'Product name',
  category: 'Category',
  brand: 'Brand',
  priceBrl: 'Price (R$)',
  stockQuantity: 'Stock quantity',
  imageUrl: 'Image URL',
  description: 'Description',
};

function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length === 0 ? { blank: true } : null;
}

@Component({
  selector: 'app-product-form',
  imports: [ReactiveFormsModule],
  templateUrl: './product-form.html',
})
export class ProductForm implements OnDestroy {
  private readonly productService = inject(ProductService);

  readonly product = input<Product | null>(null);
  readonly saved = output<{ product: Product; wasEdit: boolean }>();
  readonly cancelled = output<void>();

  protected readonly categories = PRODUCT_CATEGORIES;
  protected readonly submitting = signal(false);
  protected readonly submitted = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly isEdit = computed(() => this.product() !== null);

  protected readonly selectedImageFile = signal<File | null>(null);
  protected readonly imageFileError = signal<string | null>(null);
  protected readonly previewLoadError = signal(false);
  private readonly filePreviewUrl = signal<string | null>(null);
  private readonly imageUrlDraft = signal('');
  protected readonly previewUrl = computed(
    () => this.filePreviewUrl() ?? resolveProductImageUrl(this.imageUrlDraft(), API_BASE_URL),
  );

  private readonly skuInput = viewChild<ElementRef<HTMLInputElement>>('skuInput');
  private readonly imageFileInput = viewChild<ElementRef<HTMLInputElement>>('imageFileInput');

  protected readonly form = new FormGroup({
    sku: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(64), notBlank],
    }),
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(160), notBlank],
    }),
    category: new FormControl('TOYS', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(60), notBlank],
    }),
    brand: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(120)],
    }),
    priceBrl: new FormControl<number | null>(null, {
      validators: [Validators.required, Validators.min(0)],
    }),
    stockQuantity: new FormControl<number | null>(0, {
      validators: [Validators.required, Validators.min(0), Validators.pattern(/^\d+$/)],
    }),
    imageUrl: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(500)],
    }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(1000)],
    }),
    active: new FormControl(true, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      const target = this.product();
      untracked(() => this.resetTo(target));
    });
  }

  ngOnDestroy(): void {
    this.revokeFilePreview();
  }

  focusFirst(): void {
    this.skuInput()?.nativeElement.focus();
  }

  resetForm(): void {
    this.resetTo(this.product());
  }

  protected showError(name: FieldName): boolean {
    const control = this.form.controls[name];
    return control.invalid && (control.touched || this.submitted());
  }

  protected errorFor(name: FieldName): string {
    const errors = this.form.controls[name].errors ?? {};
    if (errors['server']) return errors['server'] as string;
    if (errors['required'] || errors['blank']) return `${LABELS[name]} is required.`;
    if (errors['min']) return `${LABELS[name]} must be zero or greater.`;
    if (errors['pattern']) return `${LABELS[name]} must be a whole number.`;
    if (errors['maxlength']) {
      return `${LABELS[name]} must be at most ${errors['maxlength'].requiredLength} characters.`;
    }
    return `${LABELS[name]} is invalid.`;
  }

  protected cancel(): void {
    this.resetTo(this.product());
    this.cancelled.emit();
  }

  protected onImageUrlInput(): void {
    this.imageUrlDraft.set(this.form.controls.imageUrl.value);
    this.previewLoadError.set(false);
  }

  protected onImageFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files && input.files.length > 0 ? input.files[0] : null;
    this.revokeFilePreview();
    this.previewLoadError.set(false);

    if (!file) {
      this.selectedImageFile.set(null);
      this.imageFileError.set(null);
      return;
    }

    if (!ALLOWED_IMAGE_MIME_TYPES.has(file.type.toLowerCase())) {
      this.selectedImageFile.set(null);
      this.imageFileError.set('Please select a PNG, JPG, or WEBP image.');
      input.value = '';
      return;
    }

    if (file.size > MAX_IMAGE_BYTES) {
      this.selectedImageFile.set(null);
      this.imageFileError.set('Image file must be 5 MB or smaller.');
      input.value = '';
      return;
    }

    this.imageFileError.set(null);
    this.selectedImageFile.set(file);
    this.filePreviewUrl.set(URL.createObjectURL(file));
  }

  protected clearSelectedImage(): void {
    this.revokeFilePreview();
    this.selectedImageFile.set(null);
    this.imageFileError.set(null);
    this.previewLoadError.set(false);
    const inputEl = this.imageFileInput()?.nativeElement;
    if (inputEl) inputEl.value = '';
  }

  protected onPreviewError(): void {
    this.previewLoadError.set(true);
  }

  protected async submit(): Promise<void> {
    this.submitted.set(true);
    this.formError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const raw = this.form.getRawValue();
    const payload: ProductInput = {
      sku: raw.sku.trim().toUpperCase(),
      name: raw.name.trim(),
      category: raw.category.trim().toUpperCase(),
      brand: raw.brand.trim() || null,
      description: raw.description.trim() || null,
      priceBrl: Number(raw.priceBrl ?? 0),
      stockQuantity: Number(raw.stockQuantity ?? 0),
      active: raw.active,
      imageUrl: raw.imageUrl.trim() || null,
    };

    const editing = this.product();
    const imageFile = this.selectedImageFile();
    this.submitting.set(true);
    try {
      let result = editing
        ? await this.productService.update(editing.id, payload)
        : await this.productService.create(payload);
      if (imageFile) {
        result = await this.productService.uploadImage(result.id, imageFile);
      }
      if (!editing) {
        this.resetTo(null);
      } else {
        this.clearSelectedImage();
      }
      this.saved.emit({ product: result, wasEdit: editing !== null });
    } catch (err) {
      this.applyServerError(err);
    } finally {
      this.submitting.set(false);
    }
  }

  private applyServerError(err: unknown): void {
    if (!(err instanceof ProductApiError)) {
      this.formError.set('Something went wrong. Please try again.');
      return;
    }
    switch (err.status) {
      case 409:
        this.setServerError('sku', err.message);
        break;
      case 400: {
        const entries = Object.entries(err.fieldErrors);
        entries.forEach(([field, message]) => {
          if (field in this.form.controls && field !== 'active') {
            this.setServerError(field as FieldName, message);
          }
        });
        if (entries.length === 0) this.formError.set(err.message);
        break;
      }
      case 404:
        this.formError.set('This product no longer exists. It may have been deleted elsewhere.');
        break;
      default:
        this.formError.set(err.message);
    }
  }

  private setServerError(name: FieldName, message: string): void {
    const control = this.form.controls[name];
    control.setErrors({ ...(control.errors ?? {}), server: message });
    control.markAsTouched();
  }

  private resetTo(product: Product | null): void {
    this.clearSelectedImage();
    this.imageUrlDraft.set(product?.imageUrl ?? '');
    this.form.reset(
      product
        ? {
            sku: product.sku,
            name: product.name,
            category: product.category,
            brand: product.brand ?? '',
            priceBrl: product.priceBrl,
            stockQuantity: product.stockQuantity,
            imageUrl: product.imageUrl ?? '',
            description: product.description ?? '',
            active: product.active,
          }
        : {
            sku: '',
            name: '',
            category: 'TOYS',
            brand: '',
            priceBrl: null,
            stockQuantity: 0,
            imageUrl: '',
            description: '',
            active: true,
          },
    );
    this.submitted.set(false);
    this.formError.set(null);
  }

  private revokeFilePreview(): void {
    const existing = this.filePreviewUrl();
    if (existing) {
      URL.revokeObjectURL(existing);
      this.filePreviewUrl.set(null);
    }
  }
}
