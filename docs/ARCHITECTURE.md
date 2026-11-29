# Architecture Guide

This document describes the internal architecture of **Workspace Roster** across its database schema, authentication & token rotation lifecycle, RBAC authorization model, and real-time Server-Sent Events (SSE) pipeline.

---

## 1. Database Entity Relationships

The active domain model is managed via Spring Data JPA (`hibernate.ddl-auto=update`). In local development, entities persist to a file-backed H2 database (`./data/roster_storage`); in the `prod` Spring profile, they persist to PostgreSQL 16.

```mermaid
erDiagram
    roster_members {
        bigint id PK
        varchar display_name
        varchar work_email UK
        varchar password_hash
    }

    roles {
        bigint id PK
        varchar name UK
        varchar description
        boolean system_protected
    }

    roster_member_roles {
        bigint member_id PK, FK
        bigint role_id PK, FK
    }

    role_permissions {
        bigint role_id FK
        varchar permission
    }

    products {
        bigint id PK
        varchar sku UK
        varchar name
        varchar description
        varchar category
        varchar brand
        decimal price_brl
        integer stock_quantity
        boolean active
        varchar image_url
        varchar created_by
        timestamp created_at
        timestamp updated_at
    }

    orders {
        bigint id PK
        varchar buyer_email
        varchar status
        decimal total_brl
        timestamp created_at
        timestamp updated_at
    }

    order_items {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        varchar product_name_snapshot
        decimal unit_price_brl_snapshot
        integer quantity
    }

    refresh_tokens {
        bigint id PK
        varchar token_hash UK
        varchar user_email
        varchar device_info
        timestamp expires_at
        boolean revoked
        timestamp created_at
    }

    audit_logs {
        bigint id PK
        varchar actor_email
        varchar action
        varchar target_type
        varchar target_id
        varchar details
        timestamp created_at
    }

    roster_members ||--o{ roster_member_roles : "assigned"
    roles ||--o{ roster_member_roles : "granted to"
    roles ||--o{ role_permissions : "contains"
    orders ||--o{ order_items : "includes"
    products ||--o{ order_items : "referenced by"
    roster_members ||--o{ refresh_tokens : "sessions (work_email -> user_email)"
```

### Key Persistence & Concurrency Notes

- **Order Snapshots & Stock Locking**: Each `OrderItem` captures `product_name_snapshot` and `unit_price_brl_snapshot` at checkout time so historical orders and generated OpenPDF receipts remain accurate if a product is later edited. During order creation (`OrderService.create`) and cancellation (`OrderService.updateStatus`), products are locked with `ProductRepository.findByIdForUpdate` (`PESSIMISTIC_WRITE`) in ascending `productId` order to prevent concurrent overselling and deadlocks.
- **Immutable Audit Trail**: `AuditLog` (`audit_logs`) marks every column `updatable = false` and records mutations across Users, Roles, Products, and Orders (falling back to `SYSTEM` when no authenticated principal is present).
- **Token Storage**: `RefreshToken` (`refresh_tokens`) stores only a SHA-256 hex digest (`token_hash`) of the opaque refresh token alongside an indexed `user_email` and sanitized `User-Agent` (`device_info`).
- **Legacy Package**: `com.example.usercrud.user` (`users` table) is a legacy unused entity/service with no REST controller; active user management lives in `com.example.usercrud.roster` (`roster_members`).

---

## 2. JWT & Refresh Token Rotation Flow

Authentication uses stateless HS256 JWT access tokens (`app.jwt.expiration-seconds=900`, 15 minutes) paired with single-use rotating opaque refresh tokens (`app.jwt.refresh-expiration-seconds=604800`, 7 days) backed by `refresh_tokens`.

```mermaid
sequenceDiagram
    autonumber
    participant UI as Angular Client (AuthService / authInterceptor)
    participant API as Spring Security Filter Chain
    participant Auth as AuthController / JwtService
    participant RT as RefreshTokenService
    participant DB as Database (roster_members / refresh_tokens)

    UI->>API: POST /api/auth/login { email, password }
    API->>Auth: PermitAll
    Auth->>DB: Load RosterMember & verify BCrypt hash
    Auth->>Auth: Generate HS256 JWT (uid, email, name, roles, permissions)
    Auth->>RT: issueToken(email, User-Agent)
    RT->>DB: Save SHA-256(rawToken), expiresAt, revoked=false
    Auth-->>UI: 200 LoginResponse { token, refreshToken, expiresIn, roles, permissions, user }
    UI->>UI: Persist session in localStorage ("workspace_roster_auth")

    Note over UI,API: Standard Authenticated Request
    UI->>API: GET /api/products (Authorization: Bearer <jwt>)
    API->>API: NimbusJwtDecoder + JwtAuthenticationConverter
    API-->>UI: 200 OK (or 401 Unauthorized when JWT expired)

    Note over UI,DB: Single-Flight Refresh on 401
    UI->>UI: authInterceptor detects 401 -> AuthService.refreshAccessToken() (shareReplay(1))
    UI->>API: POST /api/auth/refresh { refreshToken }
    API->>RT: rotate(rawRefreshToken, User-Agent)
    RT->>DB: Find by SHA-256(rawRefreshToken)
    alt Valid (not revoked and expiresAt > now)
        RT->>DB: Mark old RefreshToken revoked=true
        RT->>DB: Reload RosterMember (fresh roles & permissions)
        RT->>DB: Issue new RefreshToken row & generate new HS256 JWT
        RT-->>UI: 200 LoginResponse { newToken, newRefreshToken, ... }
        UI->>API: Retry original request once (IS_RETRY context token)
        API-->>UI: 200 OK
    else Revoked, missing, or expired
        RT-->>UI: 401 InvalidRefreshTokenException
        UI->>UI: AuthService.logout(navigate=true, revokeServer=false) -> /login
    end

    Note over UI,DB: Explicit Logout or Session Revocation
    UI->>API: POST /api/auth/logout { refreshToken } (or DELETE /api/me/sessions/{id})
    API->>RT: revokeByRawToken(...) / revokeSession(email, id)
    RT->>DB: Set revoked=true
```

### Implementation Highlights

- **JWT Claims (`JwtService`)**: Access tokens carry `sub` (work email), `iat`, `exp`, `email`, `name`, `uid`, `roles`, and `permissions`. `SecurityConfig.jwtAuthenticationConverter()` maps `permissions` directly as `GrantedAuthority` values and `roles` with a `ROLE_` prefix.
- **Single-Flight Client Refresh (`authInterceptor` + `AuthService`)**: Concurrent requests receiving `401 Unauthorized` share a single in-flight `POST /api/auth/refresh` observable via `shareReplay(1)`. Once refreshed, each request retries once with an `IS_RETRY` `HttpContextToken`; if the retry still fails or refresh fails, the client clears `localStorage` and navigates to `/login`.
- **Session Management (`/api/me/sessions`)**: Authenticated users can list their active (`revoked = false` and `expiresAt > now`) sessions via `GET /api/me/sessions` and revoke any session owned by their JWT email via `DELETE /api/me/sessions/{id}`.

---

## 3. RBAC Permission Matrix & Protection Guards

### Permissions & Seeded Roles

`DefaultAdminInitializer` idempotently seeds three roles (`ADMIN`, `STANDARD_USER`, `PRODUCT_MANAGER`), two accounts (`admin@local.dev` and `user@local.dev`), and four sample products on startup.

| Permission | Description | `ADMIN` | `PRODUCT_MANAGER` | `STANDARD_USER` |
| --- | --- | :---: | :---: | :---: |
| `VIEW_USERS` | View user directory and role assignments | Yes | Yes | Yes |
| `MANAGE_USERS` | Create, edit, and delete users and assign roles | Yes (locked) | No | No |
| `MANAGE_ROLES` | Create, edit, and delete custom roles and permissions | Yes (locked) | No | No |
| `MANAGE_PRODUCTS` | Manage workspace products and inventory | Yes | Yes | No |
| `MANAGE_ORDERS` | Review, approve, ship, and cancel workspace orders | Yes | Yes | No |
| `VIEW_AUDIT_LOGS` | View workspace audit trail and change history | Yes | No | No |

### Endpoint Authorization Matrix

| Area | Endpoint(s) | Required Authority / Rule |
| --- | --- | --- |
| Public / Infra | `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /api/health`, `GET /uploads/**`, `/h2-console/**`, `/swagger-ui/**`, `/v3/api-docs/**` | Public (`permitAll`) |
| Self-Service (`/api/me`) | `GET /api/me`, `PATCH /api/me/profile`, `POST /api/me/change-password`, `GET /api/me/sessions`, `DELETE /api/me/sessions/{id}` | Any authenticated user (identity derived strictly from JWT `email` claim) |
| Notifications | `GET /api/notifications/stream`, `GET /api/notifications/recent` | Any authenticated user (events filtered by caller email & permissions) |
| Dashboard | `GET /api/dashboard/metrics` | Any authenticated user (order metrics scoped to caller unless `MANAGE_ORDERS`; `recentAuditLogs` populated only if `VIEW_AUDIT_LOGS`) |
| Products | `GET /api/products`, `GET /api/products/{id}`, `GET /api/products/summary`, `GET /api/products/export/csv` | Any authenticated user |
| Products (Write) | `POST /api/products`, `PUT /api/products/{id}`, `DELETE /api/products/{id}`, `POST /api/products/{id}/image`, `POST /api/products/import/csv` | `MANAGE_PRODUCTS` |
| Orders | `POST /api/orders`, `GET /api/orders`, `GET /api/orders/{id}/receipt.pdf` | Any authenticated user (`GET /api/orders` returns all orders with `MANAGE_ORDERS`, otherwise buyer's own orders; receipt PDF requires buyer ownership or `MANAGE_ORDERS`) |
| Orders (Status) | `PATCH /api/orders/{id}/status` | `MANAGE_ORDERS` |
| Users | `GET /api/users`, `GET /api/users/{id}` | `VIEW_USERS` or `MANAGE_USERS` |
| Users (Write) | `POST /api/users`, `PUT /api/users/{id}`, `DELETE /api/users/{id}` | `MANAGE_USERS` |
| Roles | `GET /api/roles`, `GET /api/roles/permissions` | `VIEW_USERS` or `MANAGE_ROLES` |
| Roles (Write) | `POST /api/roles`, `PUT /api/roles/{id}`, `DELETE /api/roles/{id}` | `MANAGE_ROLES` |
| Audit Logs | `GET /api/audit-logs` | `VIEW_AUDIT_LOGS` |

### System Protection Invariants

Enforced across both backend services (`DefaultAdminInitializer`, `RoleService`, `RosterMemberService`) and Angular components (`RolesPage`, `RosterForm`):

- **`ADMIN` Role Protection**: `ADMIN` (`systemProtected = true`) cannot be renamed or deleted (`409 Conflict` via `ProtectedRoleException`), and `MANAGE_USERS` / `MANAGE_ROLES` cannot be removed from it.
- **`admin@local.dev` Account Protection**: The seeded administrator `admin@local.dev` cannot be deleted and cannot have the `ADMIN` role unassigned (`409 Conflict` via `ProtectedMemberException`).
- **In-Use Role Protection**: Custom roles currently assigned to one or more `RosterMember` records cannot be deleted until unassigned (`409 Conflict` via `RoleInUseException`).

---

## 4. SSE Event Lifecycle

Real-time notifications are pushed from `SseNotificationService` over Server-Sent Events (`GET /api/notifications/stream`) and consumed by Angular's `NotificationService` (`frontend/src/app/notifications/notification.service.ts`).

```mermaid
sequenceDiagram
    autonumber
    participant App as Angular NotificationService
    participant API as Spring Security + NotificationController
    participant SSE as SseNotificationService
    participant Tx as OrderService / ProductService

    Note over App,SSE: Connection & Hydration
    App->>App: effect() observes AuthService.token()
    App->>API: GET /api/notifications/recent (Bearer header)
    API->>SSE: getRecent(email, permissions)
    SSE-->>App: Up to 30 deduplicated events (recentByEmail + recentByPermission)
    App->>API: EventSource("/api/notifications/stream?token=<jwt>")
    API->>API: bearerTokenResolver() reads ?token= on /api/notifications/stream
    API->>SSE: subscribe(email, permissions) -> SseEmitter(0L)
    SSE-->>App: event: connected ("ok")

    Note over App,Tx: Post-Commit Event Dispatch
    Tx->>Tx: Order created / updated, or product stock <= 5
    Tx->>SSE: notifyNewOrder / notifyOrderUpdated / notifyLowStock
    SSE->>SSE: Register TransactionSynchronization.afterCommit(...)
    Note right of SSE: Buffers event in recentByPermission or recentByEmail (max 30)
    SSE-->>App: event: notification (JSON NotificationEvent)
    App->>App: Prepend into signal list & show ToastService.info()

    Note over App,SSE: Read Persistence & Reconnect
    App->>App: Store read IDs in localStorage (max 100 per user email)
    SSE--xApp: Stream error / disconnect
    App->>App: Close EventSource & schedule reconnect (1s * 2^attempt, max 30s)
```

### Delivery & Routing Details

- **Authentication over `EventSource`**: Because the browser `EventSource` API cannot attach custom `Authorization` headers, `SecurityConfig.bearerTokenResolver()` falls back to the `?token=<jwt>` query parameter strictly for `GET /api/notifications/stream`, and `DispatcherType.ASYNC` is permitted in the security filter chain.
- **Event Types & Targets (`NotificationType`)**:
  - `NEW_ORDER`: Triggered when an order is placed (`OrderService.create`); routed to subscribers holding `MANAGE_ORDERS` and buffered under `recentByPermission["MANAGE_ORDERS"]`.
  - `ORDER_UPDATED`: Triggered when an order status changes (`OrderService.updateStatus`); routed to the buyer's email subscriptions and buffered under `recentByEmail[buyerEmail]`.
  - `LOW_STOCK`: Triggered when a product's stock falls to `<= 5` during order placement or product creation/update (`OrderService.create`, `ProductService`); routed to subscribers holding `MANAGE_PRODUCTS` and buffered under `recentByPermission["MANAGE_PRODUCTS"]`.
- **Transactional Safety**: `SseNotificationService.afterCommit(...)` defers buffering and `SseEmitter.send(...)` via `TransactionSynchronization.afterCommit()` whenever a Spring transaction is active, preventing notifications from firing if a transaction rolls back.
- **Nginx Reverse Proxy (`frontend/nginx.conf`)**: In Docker production mode, `/api/notifications/stream` disables `proxy_buffering` and `proxy_cache` and sets `proxy_read_timeout 3600s` so SSE frames flush immediately without buffering.
