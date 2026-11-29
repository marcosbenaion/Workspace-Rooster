export interface ProductCategoryOption {
  value: string;
  label: string;
}

export const PRODUCT_CATEGORIES: readonly ProductCategoryOption[] = [
  { value: 'TOYS', label: 'Toys' },
  { value: 'AUTOMOTIVE', label: 'Automotive' },
  { value: 'FOOD_AND_BEVERAGE', label: 'Food & Beverage' },
  { value: 'ELECTRONICS', label: 'Electronics' },
  { value: 'HOME', label: 'Home' },
  { value: 'OTHER', label: 'Other' },
];

export function categoryLabel(category: string): string {
  const match = PRODUCT_CATEGORIES.find((c) => c.value === category.toUpperCase());
  if (match) return match.label;
  return category
    .toLowerCase()
    .split('_')
    .filter(Boolean)
    .map((part) => part[0]!.toUpperCase() + part.slice(1))
    .join(' ');
}

/** Mirrors backend ProductView (response payload). */
export interface Product {
  id: number;
  sku: string;
  name: string;
  description: string | null;
  category: string;
  brand: string | null;
  priceBrl: number;
  stockQuantity: number;
  active: boolean;
  imageUrl: string | null;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

/** Mirrors backend ProductInput (POST / PUT request payload). */
export interface ProductInput {
  sku: string;
  name: string;
  description?: string | null;
  category: string;
  brand?: string | null;
  priceBrl: number;
  stockQuantity: number;
  active: boolean;
  imageUrl?: string | null;
}

export function resolveProductImageUrl(
  imageUrl: string | null | undefined,
  apiBaseUrl: string,
): string | null {
  const trimmed = imageUrl?.trim();
  if (!trimmed) return null;
  if (trimmed.startsWith('/')) {
    return `${apiBaseUrl.replace(/\/api\/?$/, '')}${trimmed}`;
  }
  return trimmed;
}

/** Mirrors backend ProductSummaryView. */
export interface ProductSummary {
  totalProducts: number;
  activeProducts: number;
  lowStockCount: number;
  totalInventoryValueBrl: number;
}

/** Mirrors backend CsvImportError. */
export interface CsvImportError {
  row: number;
  message: string;
}

/** Mirrors backend CsvImportResult. */
export interface CsvImportResult {
  created: number;
  updated: number;
  errors: CsvImportError[];
}
