# AGENTS.md

## Stack & Run Commands

- **Backend**: Java 21, Spring Boot 4.2.0 (`backend/`), Spring Data JPA, Spring Security OAuth2 Resource Server (HS256 JWT), H2 file DB (`./data/roster_storage`, port `8080`).
- **Frontend**: Angular 22 standalone (`frontend/`), Signals, Reactive Forms, Vitest (dev server port `4200`).
- **Run both servers (repo root)**: `start.bat` (Windows) or `./start.sh` (macOS/Linux).
- **Docker Compose (prod)**: `docker compose up --build` (PostgreSQL 16 + Spring `prod` profile + Nginx on port `4200`).
- **Backend tests** (from `backend/`): `./mvnw test -q` (`.\mvnw.cmd test -q` on Windows).
- **Frontend build & E2E** (from `frontend/`): `npm run build -- --configuration=production` and `npm run e2e` (Playwright).

## Current Architecture & File Map

### Authentication & JWT Security (`backend/src/main/java/com/example/usercrud/security/`)
- `SecurityConfig.java`: Stateless `SecurityFilterChain`, `@EnableMethodSecurity`, BCrypt `PasswordEncoder`, Nimbus HS256 `JwtEncoder`/`JwtDecoder`, `JwtAuthenticationConverter` (maps `permissions` and `ROLE_` claims), custom `BearerTokenResolver` (`?token=<jwt>` on `GET /api/notifications/stream`), `DispatcherType.ASYNC` permitted, CORS (`http://localhost:4200`). Public: `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /api/health`, `GET /uploads/**`, `/h2-console/**`, `/v3/api-docs/**`, `/swagger-ui/**`.
- `JwtService.java`: Issues HS256 JWTs (`email`, `name`, `uid`, `roles`, `permissions`; TTL `app.jwt.expiration-seconds=900` / 15 min).
- `RefreshToken.java`, `RefreshTokenRepository.java`, `RefreshTokenService.java`: SHA-256 hashed 7-day (`app.jwt.refresh-expiration-seconds=604800`) refresh tokens (`refresh_tokens` table) with single-use rotation, revocation, and active session queries.
- `AuthController.java`: `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, and `GET /api/health` (DTOs: `LoginRequest`, `LoginResponse`, `RefreshTokenRequest`, `LogoutRequest`, `SessionView`).

### Users & RBAC (`backend/src/main/java/com/example/usercrud/`)
- `UserCrudApplication.java`: Spring Boot entry point.
- `roster/RosterMember.java`: Active user JPA entity (`roster_members`, M:N `roster_member_roles`, BCrypt `passwordHash`); DTOs & exceptions in `roster/` (`RosterMemberInput`, `RosterMemberView`, `RosterException`, `DuplicateWorkEmailException`, `ProtectedMemberException`, `RosterMemberNotFoundException`).
- `roster/RosterMemberRepository.java`: Spring Data JPA repository for `RosterMember` (includes paginated `search` query).
- `roster/RosterMemberService.java`: User CRUD, paginated search, role resolution, default password (`changeme123`), `admin@local.dev` protection.
- `roster/RosterMemberController.java`: `/api/users` REST CRUD (`VIEW_USERS` paged read, `MANAGE_USERS` write).
- `roster/DefaultAdminInitializer.java`: Idempotent `CommandLineRunner` seeding `ADMIN`, `STANDARD_USER`, `PRODUCT_MANAGER` roles, `admin@local.dev` (`admin123`) & `user@local.dev` (`user123`), and 4 sample products.
- `product/Product.java`: Generic catalog JPA entity (`products`: `sku`, `name`, `description`, `category`, `brand`, `priceBrl`, `stockQuantity`, `active`, `imageUrl`, `createdBy`, `createdAt`, `updatedAt`); DTOs & exceptions (`ProductInput`, `ProductView`, `ProductSummaryView`, `CsvImportError`, `CsvImportResult`, `ProductException`, `ProductNotFoundException`, `DuplicateSkuException`, `InvalidProductImageException`) + `ProductCsvHelper.java`.
- `product/ProductRepository.java`: Spring Data JPA repository with paged & list `search` queries, KPI summary aggregations, `findByIdForUpdate` pessimistic lock, & SKU uniqueness checks.
- `product/ProductService.java`: Paged product CRUD, KPI summary, CSV export/import (transactional SKU upsert), image uploads (`./data/uploads/`, PNG/JPG/WEBP <= 5 MB), SKU/category normalization, duplicate SKU check, BRL scaling.
- `product/ProductController.java`: `/api/products` REST API (`GET` paged list/summary/CSV export authenticated; `POST`/`PUT`/`DELETE`/CSV import/`POST /{id}/image` require `MANAGE_PRODUCTS`).
- `order/Order.java`, `order/OrderItem.java`, `order/OrderStatus.java`: Purchase request JPA entities (`orders`, `order_items`), status enum (`PENDING`, `APPROVED`, `SHIPPED`, `CANCELLED`), and snapshot/DTO/exception classes in `order/`.
- `order/OrderRepository.java`, `order/OrderService.java`, `order/OrderController.java`, `order/OrderReceiptPdfGenerator.java`: `/api/orders` transactional API (`POST` atomic stock deduction & BRL total, `GET` scoped by `MANAGE_ORDERS` or caller email, `PATCH /{id}/status` `MANAGE_ORDERS`-gated with stock restoration on cancel, `GET /{id}/receipt.pdf` OpenPDF receipt for buyer or `MANAGE_ORDERS`).
- `account/AccountController.java`, `account/AccountService.java`, `account/ProfileUpdateRequest.java`, `account/ChangePasswordRequest.java`, `account/InvalidCurrentPasswordException.java`: Authenticated self-service `/api/me` (`GET /api/me`, `PATCH /api/me/profile`, `POST /api/me/change-password`, `GET /api/me/sessions`, `DELETE /api/me/sessions/{id}`) derived strictly from JWT principal.
- `audit/AuditLog.java`, `audit/AuditLogView.java`, `audit/AuditLogRepository.java`, `audit/AuditLogService.java`, `audit/AuditLogController.java`: Immutable audit trail (`audit_logs` table) recording Users, Roles, Products, and Orders mutations (`SYSTEM` fallback) and serving `GET /api/audit-logs` (`VIEW_AUDIT_LOGS`-gated, newest-first, optional `action` & `actor` filters) + `findTop8ByOrderByCreatedAtDescIdDesc`.
- `dashboard/DashboardMetricsView.java`, `dashboard/DashboardService.java`, `dashboard/DashboardController.java`: `GET /api/dashboard/metrics` executive analytics (order metrics scoped by `MANAGE_ORDERS`, 14-day UTC revenue, category inventory, top 5 products, active low-stock `<= 5`, latest 8 audit logs if `VIEW_AUDIT_LOGS`).
- `notification/NotificationType.java`, `notification/NotificationEvent.java`, `notification/SseNotificationService.java`, `notification/NotificationController.java`: Real-time SSE notifications (`GET /api/notifications/stream?token=<jwt>`, `GET /api/notifications/recent`) with per-user 30-event ring buffers (`NEW_ORDER` -> `MANAGE_ORDERS`, `ORDER_UPDATED` -> buyer, `LOW_STOCK` -> `MANAGE_PRODUCTS`).
- `rbac/Permission.java`: Permission enum (`VIEW_USERS`, `MANAGE_USERS`, `MANAGE_ROLES`, `MANAGE_PRODUCTS`, `MANAGE_ORDERS`, `VIEW_AUDIT_LOGS`).
- `rbac/Role.java`: Role JPA entity (`roles`, `role_permissions`, `systemProtected`); DTOs & exceptions in `rbac/` (`RoleInput`, `RoleView`, `PermissionView`, `RbacException`, `DuplicateRoleNameException`, `ProtectedRoleException`, `RoleInUseException`, `RoleNotFoundException`).
- `rbac/RoleRepository.java`: Spring Data JPA repository for `Role`.
- `rbac/RoleService.java`: Role CRUD, protects system roles and core `ADMIN` permissions, blocks deleting in-use roles.
- `rbac/RoleController.java`: `/api/roles` CRUD and `/api/roles/permissions` (`VIEW_USERS` / `MANAGE_ROLES`).
- `web/ApiExceptionHandler.java`: `@RestControllerAdvice` mapping domain/validation/auth/upload errors to `web/ApiError.java` (`web/CorsConfig.java` mirrors `/api/**` CORS & serves `/uploads/**` from `./data/uploads/`).
- `web/OpenApiConfig.java`: SpringDoc OpenAPI 3 configuration exposing `bearerAuth` JWT security scheme for `/swagger-ui.html` & `/v3/api-docs`.
- `user/*`: Legacy unused `User` entity/service (`users` table, no controller); active user domain is `roster/`.
- `backend/src/main/resources/application.properties` (+ `application-prod.properties`): Default H2 (`./data/roster_storage`) and PostgreSQL `prod` profile (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `UPLOAD_DIR`).
- `backend/Dockerfile`, `docker-compose.yml`: Multi-stage backend image and full stack Compose (`postgres`, `backend`, `frontend`).
- `backend/src/test/java/com/example/usercrud/UserCrudApplicationTests.java`: MockMvc integration suite (in-memory H2) covering seeding, auth, RBAC, and admin protection.

### Frontend (`frontend/src/app/`)
- `app.config.ts`: Registers router and `provideHttpClient(withFetch(), withInterceptors([authInterceptor]))`.
- `app.routes.ts`: Routes `/login` (`LoginPage`), `/dashboard` (`DashboardPage`, default landing, `authGuard`), `/products` (`ProductsPage`, `authGuard`), `/orders` (`OrdersPage`, `authGuard`), `/users` (`RosterPage`, `authGuard`), `/roles` (`RolesPage`, `authGuard`), `/audit` (`AuditPage`, `authGuard` + `VIEW_AUDIT_LOGS` guard), `/profile` (`ProfilePage`, `authGuard`), wildcard -> `dashboard`.
- `app.ts` (+ `app.html`, `app.css`): Root shell, nav tabs (Dashboard, Products, Orders, Users, Roles shown for `MANAGE_ROLES`/`VIEW_USERS`, Audit Logs shown for `VIEW_AUDIT_LOGS`), clickable user bar -> `/profile`, `<app-notification-bell>`, cart trigger + `<app-cart-drawer>`, `<app-toast-container>`, logout.
- `auth/auth.service.ts`: Signal-based `AuthService` (`localStorage` key `workspace_roster_auth`, `API_BASE_URL` `http://localhost:8080/api` in dev or `/api` in prod, `login`, single-flight `refreshAccessToken`, `logout`, `hasPermission`, `updateStoredUser`).
- `auth/auth.interceptor.ts`: Functional interceptor attaching `Bearer` token to API calls, refreshing once on `401` (queuing concurrent requests) and retrying, or logging out on refresh failure.
- `auth/auth.guard.ts`: `CanActivateFn` redirecting unauthenticated users to `/login`.
- `auth/login-page.ts` (+ `login-page.html`): Sign-in form with demo account quick-fill.
- `products/product.models.ts`: Category constants (`PRODUCT_CATEGORIES`, `categoryLabel`), `resolveProductImageUrl`, & TypeScript DTOs (`Product`, `ProductInput`, `ProductSummary`, `CsvImportError`, `CsvImportResult`).
- `products/product.service.ts`: Signal-based `ProductService` & `ProductApiError` for `/api/products` (paged list, summary, CSV export/import, `uploadImage`).
- `products/products-page.ts` (+ `products-page.html`): Default `/products` catalog with 4-card KPI summary, product thumbnails with SVG placeholder fallback, low-stock highlighting, CSV export/import drawer, pagination, and `MANAGE_PRODUCTS`-gated CRUD.
- `products/product-form.ts` (+ `product-form.html`): Reactive create/edit form for products with validation, image URL & PNG/JPG/WEBP upload picker, and 409 SKU error handling.
- `products/product-confirm-dialog.ts`: Native `<dialog>` confirmation modal for product deletion.
- `orders/order.models.ts`, `orders/cart.service.ts`, `orders/order.service.ts`: Order DTOs, `localStorage`-persisted signal `CartService`, and `/api/orders` `OrderService` (including `downloadReceipt`).
- `orders/cart-drawer.ts` (+ `cart-drawer.html`), `orders/orders-page.ts` (+ `orders-page.html`): Slide-over cart drawer and `/orders` history/fulfillment page (`MANAGE_ORDERS`-gated filters & status transitions, per-order `order-<id>.pdf` receipt download).
- `roster/roster.models.ts`: Shared TypeScript DTOs (`RosterMember`, `RosterMemberInput`, `RoleView`, `RoleInput`, `PermissionName`, `LoginResponse`, `ApiErrorBody`).
- `roster/roster-gateway.ts`: Signal store & HTTP client for paged `/api/users` (`RosterGateway`, `RosterApiError`).
- `roster/roster-page.ts` (+ `roster-page.html`): Users directory with server-side search/pagination and create/edit/delete orchestration.
- `roster/roster-form.ts` (+ `roster-form.html`): User create/edit form (locks `ADMIN` role on `admin@local.dev`).
- `roster/confirm-dialog.ts`: Native `<dialog>` confirmation modal for user deletion.
- `roles/role-gateway.ts`: Signal store & HTTP client for `/api/roles` and `/api/roles/permissions` (`RoleGateway`).
- `roles/roles-page.ts` (+ `roles-page.html`): Role management UI (locks `ADMIN` name and `MANAGE_USERS`/`MANAGE_ROLES`).
- `audit/audit.models.ts`, `audit/audit.service.ts`, `audit/audit-page.ts` (+ `audit-page.html`, `audit-page.css`): `/audit` filterable audit trail view with action/actor filters and color-coded action badges.
- `dashboard/dashboard.models.ts`, `dashboard/dashboard.service.ts`, `dashboard/dashboard-page.ts` (+ `.html`, `.css`): `/dashboard` executive analytics page with KPI cards, pure-SVG 14-day revenue bar & order status donut charts, category/top-product meters, low-stock alerts, and `VIEW_AUDIT_LOGS`-gated activity feed.
- `profile/profile.service.ts`, `profile/profile-page.ts` (+ `profile-page.html`, `profile-page.css`): `/profile` account self-service page (`GET /api/me`, display name update, password change, active sessions list & revoke).
- `notifications/notification.models.ts`, `notifications/notification.service.ts`, `notifications/notification-bell.ts` (+ `.html`, `.css`): Signal-based `NotificationService` (`EventSource` `/api/notifications/stream?token=...` with reconnect backoff, `localStorage` read persistence, toast alerts) & navbar `<app-notification-bell>` dropdown.
- `shared/slide-drawer.ts` (+ `slide-drawer.html`, `slide-drawer.css`): Reusable right-side slide-over drawer (`app-slide-drawer`) used for create/edit/import forms across Products, Users, and Roles.
- `shared/toast.service.ts`, `shared/toast-container.ts` (+ `.html`, `.css`): Global Signal-based toast notification service and bottom-right `<app-toast-container>` stack.
- `shared/page.models.ts`, `shared/pagination-controls.ts` (+ `.html`, `.css`): Shared `PageResponse<T>` DTO and reusable `<app-pagination-controls>` bar.
- `frontend/Dockerfile`, `frontend/nginx.conf`: Multi-stage Angular + Nginx reverse-proxy (`/api`, `/uploads`, SSE).
- `frontend/playwright.config.ts`, `frontend/e2e/app.spec.ts`: Playwright E2E suite covering login/RBAC, product creation/image upload, cart/order stock deduction, and approval/dashboard metrics.

## System Invariants (Never Break)

- `admin@local.dev` must retain the `ADMIN` role and cannot be deleted or stripped of `MANAGE_USERS` / `MANAGE_ROLES` (enforced across `DefaultAdminInitializer`, `RosterMemberService`, `RoleService`, `RosterForm`, and `RolesPage`).
- Never scan `node_modules/`, `target/`, `data/`, or `.git/`.

## Self-Maintenance Rule

Whenever a new domain feature, entity, endpoint, permission, or Angular route/service is added or renamed, update the File Map in AGENTS.md in the same task while keeping the file concise (under 100 lines).
