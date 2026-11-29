import { expect, Page, test } from '@playwright/test';

const ONE_BY_ONE_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
  'base64',
);

async function loginAs(page: Page, email: string, password: string): Promise<void> {
  await page.goto('/login');
  await page.locator('#login-email').fill(email);
  await page.locator('#login-password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
}

async function logout(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Log out' }).click();
  await expect(page).toHaveURL(/\/login$/);
}

async function searchProduct(page: Page, term: string): Promise<void> {
  const searchInput = page.getByPlaceholder('Search SKU, name, brand…');
  await searchInput.fill(term);
  await expect(page.locator('tbody tr', { hasText: term })).toBeVisible();
}

async function readDonutCount(page: Page, statusLabel: string): Promise<number> {
  const item = page.locator('.donut-legend__item', { hasText: statusLabel });
  const text = await item.locator('.donut-legend__val strong').innerText();
  return Number.parseInt(text.trim(), 10);
}

test.describe.serial('Workspace Roster end-to-end flows', () => {
  const runId = Date.now().toString(36).toUpperCase();
  const sku = `E2E-${runId}`;
  const productName = `E2E Mechanical Keyboard ${runId}`;

  test('redirects unauthenticated users to /login and enforces STANDARD_USER read-only Users/Roles', async ({
    page,
  }) => {
    await page.goto('/products');
    await expect(page).toHaveURL(/\/login$/);

    await loginAs(page, 'user@local.dev', 'user123');
    await expect(page.locator('.user-bar')).toContainText('STANDARD_USER');
    await expect(page.locator('a.nav-tab', { hasText: 'Audit Logs' })).toHaveCount(0);

    await page.locator('a.nav-tab', { hasText: 'Users' }).click();
    await expect(page).toHaveURL(/\/users$/);
    await expect(page.getByRole('status')).toContainText('Read-only directory:');
    await expect(page.getByRole('button', { name: '+ Add User' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Edit' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Remove' })).toHaveCount(0);

    await page.locator('a.nav-tab', { hasText: 'Roles' }).click();
    await expect(page).toHaveURL(/\/roles$/);
    await expect(page.getByRole('status')).toContainText('Read-only view:');
    await expect(page.getByRole('button', { name: '+ Add Role' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Edit' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Delete' })).toHaveCount(0);

    await logout(page);
  });

  test('ADMIN creates a product in the slide-over drawer and uploads an image', async ({
    page,
  }) => {
    await loginAs(page, 'admin@local.dev', 'admin123');

    await page.locator('a.nav-tab', { hasText: 'Products' }).click();
    await expect(page).toHaveURL(/\/products$/);

    await page.getByRole('button', { name: '+ Add Product' }).click();
    await expect(page.locator('#prod-sku')).toBeVisible();

    await page.locator('#prod-sku').fill(sku);
    await page.locator('#prod-name').fill(productName);
    await page.locator('#prod-category').selectOption('ELECTRONICS');
    await page.locator('#prod-brand').fill('E2E Labs');
    await page.locator('#prod-price').fill('150');
    await page.locator('#prod-stock').fill('10');
    await page.locator('#prod-desc').fill('Automated Playwright E2E test product');
    await page.locator('#prod-image-file').setInputFiles({
      name: 'e2e-thumb.png',
      mimeType: 'image/png',
      buffer: ONE_BY_ONE_PNG,
    });

    await page.getByRole('button', { name: 'Add product', exact: true }).click();
    await expect(page.locator('#prod-sku')).toBeHidden();

    await searchProduct(page, sku);
    const row = page.locator('tbody tr', { hasText: sku });
    await expect(row).toContainText(productName);
    await expect(row.locator('[data-label="Stock"]')).toContainText('10');
    const thumb = row.locator('img.product-thumb');
    await expect(thumb).toBeVisible();
    await expect(thumb).toHaveAttribute('src', /\/uploads\//);

    await logout(page);
  });

  test('STANDARD_USER adds product to cart, submits order, and verifies stock deduction', async ({
    page,
  }) => {
    await loginAs(page, 'user@local.dev', 'user123');

    await page.locator('a.nav-tab', { hasText: 'Products' }).click();
    await expect(page).toHaveURL(/\/products$/);

    await searchProduct(page, sku);
    const addToCartBtn = page.getByRole('button', { name: `Add ${productName} to cart` });
    await addToCartBtn.click();
    await addToCartBtn.click();
    await expect(addToCartBtn).toContainText('Add to Cart (2)');

    await page.getByRole('button', { name: 'Open order cart' }).click();
    await expect(page.locator('.cart-item', { hasText: productName })).toBeVisible();
    await expect(page.locator('.cart-item .qty-stepper__value')).toHaveText('2');

    await page.getByRole('button', { name: 'Submit Order' }).click();
    await expect(page).toHaveURL(/\/orders$/);

    const orderCard = page.locator('article.order-card', { hasText: productName }).first();
    await expect(orderCard).toBeVisible();
    await expect(orderCard).toContainText('Pending');

    await page.locator('a.nav-tab', { hasText: 'Products' }).click();
    await expect(page).toHaveURL(/\/products$/);
    await searchProduct(page, sku);
    const row = page.locator('tbody tr', { hasText: sku });
    await expect(row.locator('[data-label="Stock"]')).toContainText('8');

    await logout(page);
  });

  test('ADMIN approves the order and verifies dashboard metrics update', async ({ page }) => {
    await loginAs(page, 'admin@local.dev', 'admin123');

    await expect(page.locator('.donut-legend__item', { hasText: 'Approved' })).toBeVisible();
    const initialApproved = await readDonutCount(page, 'Approved');
    const initialPending = await readDonutCount(page, 'Pending');

    await page.locator('a.nav-tab', { hasText: 'Orders' }).click();
    await expect(page).toHaveURL(/\/orders$/);

    const pendingOrderCard = page
      .locator('article.order-card', { hasText: productName })
      .filter({ hasText: 'Pending' })
      .first();
    await expect(pendingOrderCard).toBeVisible();
    const orderChipText = (await pendingOrderCard.locator('.order-card__meta .chip').innerText()).trim();
    const trackedOrderCard = page.locator('article.order-card', { hasText: orderChipText });

    await pendingOrderCard.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(trackedOrderCard).toContainText('Approved');

    await page.locator('a.nav-tab', { hasText: 'Dashboard' }).click();
    await expect(page).toHaveURL(/\/dashboard$/);

    await expect(async () => {
      const nextApproved = await readDonutCount(page, 'Approved');
      const nextPending = await readDonutCount(page, 'Pending');
      expect(nextApproved).toBe(initialApproved + 1);
      expect(nextPending).toBe(Math.max(0, initialPending - 1));
    }).toPass();

    const totalOrdersText = await page
      .locator('.kpi-card', { hasText: 'Total Orders' })
      .locator('.kpi-card__value')
      .innerText();
    expect(Number.parseInt(totalOrdersText.trim(), 10)).toBeGreaterThanOrEqual(1);
  });
});
