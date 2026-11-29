export type PermissionName =
  | 'VIEW_USERS'
  | 'MANAGE_USERS'
  | 'MANAGE_ROLES'
  | 'MANAGE_PRODUCTS'
  | 'MANAGE_ORDERS'
  | 'VIEW_AUDIT_LOGS';

export interface PermissionInfo {
  name: PermissionName;
  description: string;
}

export interface RoleSummary {
  id: number;
  name: string;
  systemProtected: boolean;
}

export interface RoleView {
  id: number;
  name: string;
  description: string;
  systemProtected: boolean;
  permissions: PermissionName[];
}

export interface RoleInput {
  name: string;
  description: string;
  permissions: PermissionName[];
}

/** Mirrors RosterMemberView (response payload). */
export interface RosterMember {
  id: number;
  displayName: string;
  workEmail: string;
  roles: RoleSummary[];
  permissions: string[];
}

/** Mirrors RosterMemberInput (POST / PUT request payload). */
export interface RosterMemberInput {
  displayName: string;
  workEmail: string;
  roleIds: number[];
  password?: string;
}

/** Mirrors LoginRequest. */
export interface LoginRequest {
  email: string;
  password: string;
}

/** Mirrors LoginResponse. */
export interface LoginResponse {
  token: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  roles: string[];
  permissions: string[];
  user: RosterMember;
}

/** Mirrors the backend ApiError JSON returned by @RestControllerAdvice. */
export interface ApiErrorBody {
  timestamp?: string;
  status: number;
  error?: string;
  message: string;
  path?: string;
  fieldErrors?: Record<string, string>;
}
