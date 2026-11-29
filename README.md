# Workspace Roster

Full-stack workspace operations and catalog platform combining a **Spring Boot 4.2** REST API (`backend/`) and an **Angular 22** single-page application (`frontend/`). It provides dynamic RBAC, product catalog & inventory management (`R$` BRL), transactional cart & order fulfillment with PDF receipts, an executive analytics dashboard, real-time SSE notifications, an immutable audit trail, and account session management.

<img width="1477" height="1186" alt="image" src="https://github.com/user-attachments/assets/afc5b083-961d-4057-8444-4366c2a03e8b" />

<img width="2002" height="1266" alt="image" src="https://github.com/user-attachments/assets/109d0473-9c60-48fc-9333-43fb97e6823e" />

<img width="1482" height="1151" alt="image" src="https://github.com/user-attachments/assets/127c2025-d429-4101-9e64-152c73adf4cd" />




> For database ER diagrams, JWT + refresh token rotation sequences, RBAC permission matrices, and the SSE event lifecycle, see **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.

---

## Project Overview & Tech Stack

The repository is structured as a monorepo with independent `backend/` and `frontend/` applications, unified by root launch scripts (`start.bat`, `start.sh`) and a production `docker-compose.yml` stack.

| Layer | Technology |
| --- | --- |
| **Backend Core** | Java 21, Spring Boot 4.2.0, Spring Web MVC, Spring Data JPA, Jakarta Bean Validation |
| **Security & Auth** | Spring Security OAuth2 Resource Server (HS256 JWT via Nimbus, BCrypt passwords, SHA-256 single-use rotating refresh tokens) |
| **PDF & API Docs** | OpenPDF 2.0.3 (order receipts), SpringDoc OpenAPI 3.2.1 (`/swagger-ui.html`, `/v3/api-docs`) |
| **Database** | H2 file-backed persistence (`./data/roster_storage`) for local development; PostgreSQL 16 (`prod` profile) for Docker/production |
| **Frontend** | Angular 22 standalone components, Signals, Reactive Forms, Functional Route Guards & HTTP Interceptors |
| **Reverse Proxy** | Nginx (production container serving Angular static assets and proxying `/api`, `/uploads`, and SSE) |
| **Testing** | JUnit + Spring MockMvc (in-memory H2), Vitest 5, Playwright (`frontend/e2e/app.spec.ts`) |

---

## Core Features Implemented

### 1. Dynamic RBAC & Protected Admin Guards (`/users`, `/roles`)
- **Granular Permissions**: Six permissions (`VIEW_USERS`, `MANAGE_USERS`, `MANAGE_ROLES`, `MANAGE_PRODUCTS`, `MANAGE_ORDERS`, `VIEW_AUDIT_LOGS`) enforced by Spring `@PreAuthorize` and Angular UI/route guards.
- **Role Management**: Create, edit, and delete custom roles with selectable permission sets via slide-over drawers (`app-slide-drawer`).
- **Seeded Roles**: `ADMIN` (all permissions, `systemProtected = true`), `PRODUCT_MANAGER` (`VIEW_USERS`, `MANAGE_PRODUCTS`, `MANAGE_ORDERS`), and `STANDARD_USER` (`VIEW_USERS`).
- **Protection Invariants**:
  - `ADMIN` cannot be renamed, deleted, or stripped of `MANAGE_USERS` / `MANAGE_ROLES`.
  - `admin@local.dev` cannot be deleted or unassigned from the `ADMIN` role (`409 Conflict`).
  - Roles assigned to any user cannot be deleted until unassigned (`409 Conflict`).

### 2. Products Catalog (`/products`)
- **Catalog & Inventory CRUD**: Create, edit, and delete products via a slide-over drawer (`ProductForm`) with validation, SKU/category normalization, duplicate SKU rejection (`409 Conflict`), and `R$` (BRL) currency formatting.
- **Image Uploads**: Upload PNG, JPG, or WEBP product images (`<= 5 MB`) stored under `app.uploads.dir` (`./data/uploads/` locally, `/app/uploads` in Docker) and served via `/uploads/**` with an SVG placeholder fallback.
- **KPI Summary & Low-Stock Alerts**: 4-card summary header (`totalProducts`, `activeProducts`, `lowStockCount` for stock `<= 5`, `totalInventoryValueBrl`) with low-stock row highlighting.
- **CSV Export & Import**: Export filtered products to `products.csv` and bulk-import/upsert by SKU via CSV upload (`CsvImportResult` reports `created`, `updated`, and per-row `errors`).
- **Server-Side Filtering & Pagination**: Search, category filter (`TOYS`, `AUTOMOTIVE`, `FOOD_AND_BEVERAGE`, `ELECTRONICS`, `HOME`, `OTHER`), and reusable `<app-pagination-controls>`.

### 3. Shopping Cart & Orders Workflow (`/orders`)
- **Slide-Over Cart Drawer**: `localStorage`-persisted cart (`CartService`) accessible from the header bar (`<app-cart-drawer>`), allowing users to add active products, adjust quantities, and submit orders.
- **Transactional Stock Deduction**: `POST /api/orders` acquires pessimistic write locks (`findByIdForUpdate`) in ascending product ID order, validates active status and available stock, snapshots product names/unit prices, deducts stock, and computes `totalBrl`.
- **Order Status Lifecycle**: `PENDING` -> `APPROVED` -> `SHIPPED`, or `CANCELLED` from `PENDING`/`APPROVED` (automatically restoring item stock). Status transitions and all-order visibility require `MANAGE_ORDERS`; standard buyers see their own orders.
- **PDF Receipts**: Authenticated buyers (for their own orders) and `MANAGE_ORDERS` holders can download `order-<id>.pdf` receipts generated with OpenPDF (`GET /api/orders/{id}/receipt.pdf`).

### 4. Executive Analytics Dashboard (`/dashboard`) & Real-Time SSE Notifications
- **Executive Dashboard**: Default post-login landing view (`/dashboard`) displaying KPI summary cards, a pure-SVG 14-day UTC revenue bar chart, an order status donut chart, category inventory & top-5 product meters, active low-stock alerts (`<= 5`), and the latest 8 audit logs (when holding `VIEW_AUDIT_LOGS`). Order metrics scope automatically to the caller's orders unless `MANAGE_ORDERS` is present.
- **Real-Time SSE Notifications**: `GET /api/notifications/stream?token=<jwt>` pushes live `NEW_ORDER` (to `MANAGE_ORDERS`), `ORDER_UPDATED` (to the buyer), and `LOW_STOCK` (to `MANAGE_PRODUCTS`) events after transaction commit. `GET /api/notifications/recent` hydrates the per-user 30-event buffer into `<app-notification-bell>` with unread counts persisted per email in `localStorage` and automatic exponential-backoff reconnection.

### 5. Audit Trail (`/audit`), Account Self-Service (`/profile`), & Global Toasts
- **Immutable Audit Trail**: Append-only `audit_logs` records all user, role, product, and order mutations (`actorEmail`, `action`, `targetType`, `targetId`, `details`, `createdAt`). The `/audit` view is gated by `VIEW_AUDIT_LOGS` and supports filtering by action and actor.
- **Account Self-Service (`/profile`)**: Authenticated users can inspect their profile (`GET /api/me`), update display name (`PATCH /api/me/profile`), change password (`POST /api/me/change-password`), and view or revoke active refresh-token sessions (`GET /api/me/sessions`, `DELETE /api/me/sessions/{id}`).
- **Global Toasts**: Signal-based `ToastService` and bottom-right `<app-toast-container>` surface feedback for mutations, errors, and incoming live SSE notifications.

---

## Repository Structure

```text
.
├── AGENTS.md                           # AI agent & architecture reference rules
├── README.md                           # Project documentation (this file)
├── docker-compose.yml                  # PostgreSQL 16 + Spring Boot prod + Nginx stack
├── start.bat                           # Windows one-command local launcher
├── start.sh                            # Linux/macOS/Git Bash one-command local launcher
├── docs/
│   └── ARCHITECTURE.md                 # ER diagram, JWT rotation, RBAC matrix, SSE flow
├── backend/
│   ├── Dockerfile                      # Multi-stage Java 21 backend image
│   ├── pom.xml                         # Maven build & dependencies (Spring Boot 4.2.0)
│   └── src/
│       ├── main/
│       │   ├── java/com/example/usercrud/
│       │   │   ├── UserCrudApplication.java
│       │   │   ├── account/            # /api/me profile, password, and session revocation
│       │   │   ├── audit/              # Immutable audit_logs entity, service, /api/audit-logs
│       │   │   ├── dashboard/          # /api/dashboard/metrics analytics aggregation
│       │   │   ├── notification/       # SseNotificationService & /api/notifications/*
│       │   │   ├── order/              # Orders, stock locking, lifecycle, OpenPDF receipts
│       │   │   ├── product/            # Catalog CRUD, CSV import/export, image upload
│       │   │   ├── rbac/               # Permission enum, Role entity, /api/roles
│       │   │   ├── roster/             # RosterMember entity, /api/users, startup seeder
│       │   │   ├── security/           # SecurityConfig, JWT, refresh token rotation, /api/auth/*
│       │   │   ├── user/               # Legacy unused User entity/service (no controller)
│       │   │   └── web/                # ApiExceptionHandler, CorsConfig, OpenApiConfig
│       │   └── resources/
│       │       ├── application.properties       # Default local H2 & JWT config
│       │       └── application-prod.properties  # PostgreSQL prod profile config
│       └── test/java/com/example/usercrud/
│           └── UserCrudApplicationTests.java    # MockMvc integration suite (in-memory H2)
└── frontend/
    ├── Dockerfile                      # Multi-stage Angular build + Nginx runtime
    ├── nginx.conf                      # Reverse proxy for /api, /uploads, and SSE stream
    ├── package.json                    # Angular 22, Vitest, Playwright scripts
    ├── playwright.config.ts            # Playwright configuration (Chromium)
    ├── e2e/
    │   └── app.spec.ts                 # End-to-end Playwright test suite
    └── src/app/
        ├── app.config.ts               # Router & HttpClient (with authInterceptor)
        ├── app.routes.ts               # Routes (/login, /dashboard, /products, /orders, /users, /roles, /audit, /profile)
        ├── app.ts / .html / .css       # Root shell, navigation, bell, cart trigger, toasts
        ├── audit/                      # Audit trail page & service
        ├── auth/                       # Login page, AuthService, authGuard, authInterceptor
        ├── dashboard/                  # Analytics dashboard (SVG charts & metrics)
        ├── notifications/              # NotificationService (SSE) & navbar bell component
        ├── orders/                     # CartService, CartDrawer, OrdersPage, OrderService
        ├── products/                   # ProductsPage, ProductForm, ProductService, CSV/image UI
        ├── profile/                    # ProfilePage & ProfileService (sessions & password)
        ├── roles/                      # RolesPage & RoleGateway
        ├── roster/                     # RosterPage, RosterForm, RosterGateway
        └── shared/                     # SlideDrawer, PaginationControls, ToastService/Container
```

---

## Quick Start & Run Modes

### Prerequisites

- **Local Mode**: JDK 21+, Node.js 20.19+ or 22.12+, npm 10+ (Maven is bundled via `./mvnw` / `mvnw.cmd`).
- **Docker Mode**: Docker 24+ and Docker Compose v2+.

### Mode 1: Local One-Command Mode (H2 on Disk)

Starts the Spring Boot backend (`http://localhost:8080`) and Angular dev server (`http://localhost:4200`), automatically installs `frontend/node_modules` if missing, waits for `/api/health`, and opens the browser.

**Windows (PowerShell or Command Prompt):**

```powershell
.\start.bat
```

**macOS / Linux / Git Bash:**

```bash
chmod +x start.sh   # first time only on macOS/Linux
./start.sh
```

> Press `Ctrl+C` in `start.sh` to stop both servers cleanly (on Windows, close the backend console window and press `Ctrl+C` in the frontend terminal).
> To run manually in two terminals instead: run `.\mvnw.cmd spring-boot:run` (or `./mvnw spring-boot:run`) inside `backend/`, and `npm ci && npm start` inside `frontend/`.

#### Local Service URLs

| Service / Tool | URL | Notes |
| --- | --- | --- |
| **Frontend App** | http://localhost:4200 | Redirects unauthenticated visitors to `/login` |
| **Backend API** | http://localhost:8080 | CORS allows `http://localhost:4200` |
| **Swagger / OpenAPI** | http://localhost:8080/swagger-ui.html | OpenAPI 3 JSON at `/v3/api-docs` (Bearer JWT supported) |
| **Health Check** | http://localhost:8080/api/health | Public readiness endpoint (`{"status":"UP"}`) |
| **H2 Console** | http://localhost:8080/h2-console | JDBC URL `jdbc:h2:file:./data/roster_storage`, user `sa`, empty password |

#### Seeded Accounts & Sample Data

`DefaultAdminInitializer` seeds roles (`ADMIN`, `STANDARD_USER`, `PRODUCT_MANAGER`), two accounts, and 4 sample products (`TOY-BLK-001`, `AUTO-DASH-204`, `FOOD-COF-012`, `ELEC-ANC-510`) automatically if missing:

| Account | Email | Password | Role | Access |
| --- | --- | --- | --- | --- |
| **System Admin** | `admin@local.dev` | `admin123` | `ADMIN` | Full access to dashboard, products, orders, users, roles, and audit logs (protected) |
| **Standard User** | `user@local.dev` | `user123` | `STANDARD_USER` | Read-only catalog & directory (`VIEW_USERS`); can place/view own orders and manage own profile |

*(To reset local H2 data, stop the backend and delete `backend/data/roster_storage.mv.db`.)*

---

### Mode 2: Docker + PostgreSQL Mode

Runs three containers defined in [docker-compose.yml](docker-compose.yml):
1. **`postgres`**: PostgreSQL 16 Alpine with persistent volume `postgres_data`.
2. **`backend`**: Spring Boot (`SPRING_PROFILES_ACTIVE=prod`) connected to PostgreSQL, storing uploaded images in `backend_uploads` (`/app/uploads`).
3. **`frontend`**: Nginx serving the Angular production bundle on `http://localhost:4200` and proxying `/api/`, `/api/notifications/stream` (unbuffered SSE), and `/uploads/` to `backend:8080`.

```bash
docker compose up --build
```

#### Environment Variables (`application-prod.properties` & `docker-compose.yml`)

| Variable | Default in Compose / `prod` | Description |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://postgres:5432/workspace_roster` | PostgreSQL JDBC connection URL |
| `DB_USERNAME` | `roster` | PostgreSQL username |
| `DB_PASSWORD` | `roster_secret` | PostgreSQL password |
| `JWT_SECRET` | `workspace-roster-prod-jwt-secret-key-min-32-chars` | HS256 signing key (minimum 32 characters) |
| `UPLOAD_DIR` | `/app/uploads` | Directory for uploaded product images |
| `JPA_DDL_AUTO` | `update` | Hibernate DDL mode (`application-prod.properties`) |

Example with custom credentials:

```bash
DB_PASSWORD=strong-db-pass JWT_SECRET=your-256-bit-production-jwt-secret-key docker compose up --build -d
```

Stop containers:

```bash
docker compose down       # stop containers, keep volumes
docker compose down -v    # stop containers and remove database/upload volumes
```

---

## Testing & Verification

### Backend Integration Tests (MockMvc + In-Memory H2)

```bash
cd backend
./mvnw test -q
```

*(Windows PowerShell/CMD: `.\mvnw.cmd test -q`)*

### Frontend Production Build

```bash
cd frontend
npm ci
npm run build -- --configuration=production
```

Build output is written to `frontend/dist/frontend/`.

### Playwright End-to-End Tests

The E2E suite in [frontend/e2e/app.spec.ts](frontend/e2e/app.spec.ts) covers unauthenticated `/login` redirects, `STANDARD_USER` RBAC enforcement, `ADMIN` product creation & image upload, cart checkout & stock deduction, order approval, and dashboard metric updates.

1. Install Playwright Chromium (first time):

   ```bash
   cd frontend
   npm ci
   npx playwright install chromium
   cd ..
   ```

2. Ensure the app is running (via `.\start.bat`, `./start.sh`, or `docker compose up --build`).

3. Run the suite from `frontend/`:

   ```bash
   cd frontend
   npm run e2e
   ```

   Optional flags/scripts:
   - `npm run e2e:ui` — open Playwright's interactive UI runner.
   - `E2E_BASE_URL=http://localhost:4200 npm run e2e` — target a custom base URL.

---

## Further Reading

- **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** — Entity relationships, JWT & refresh token rotation flow, RBAC permission matrix, and SSE notification lifecycle.
- **API Explorer** — http://localhost:8080/swagger-ui.html (when the backend is running).
