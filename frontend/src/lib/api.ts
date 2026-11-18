export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export interface Person {
  id: string;
  firstNames: string;
  paternalSurname: string;
  maternalSurname: string;
  phone: string;
}

export interface BusinessSummary {
  id: string;
  tradeName: string;
  status: string;
}

export interface Me {
  person: Person;
  confirmedEmail: string | null;
  mustChangePassword: boolean;
  businesses: BusinessSummary[];
}

export type AccessScope = "ALL" | "BRANCH" | "OWN";
export type LimitKey = "DISCOUNT_PERCENT" | "VOID_CENTS" | "CREDIT_CENTS" | "STOCK_ADJUST_UNITS";

export interface PermissionGrant {
  permission: string;
  scope: AccessScope;
}

export interface Role {
  id: string;
  name: string;
  templateCode: string | null;
  owner: boolean;
  permissions: PermissionGrant[];
  limits: Partial<Record<LimitKey, number>>;
}

export interface RoleInput {
  name: string;
  permissions: PermissionGrant[];
  limits: Partial<Record<LimitKey, number>>;
}

export interface Branch {
  id: string;
  name: string;
  main: boolean;
}

export interface StaffMember {
  personId: string;
  firstNames: string;
  paternalSurname: string;
  maternalSurname: string;
  phone: string;
  status: "active" | "revoked";
  assignments: { roleId: string; roleName: string; branchId: string | null }[];
}

export interface MyAccess {
  businessId: string;
  owner: boolean;
  permissions: Record<string, AccessScope>;
  limits: Partial<Record<LimitKey, number>>;
  branchIds: string[];
  allBranches: boolean;
}

export interface NewBusiness {
  tradeName: string;
  districtCode: string;
  activities: string[];
  ownerFirstNames: string;
  ownerPaternalSurname: string;
  ownerMaternalSurname: string;
  phone: string;
  password: string;
  email?: string;
}

export interface NewStaff {
  firstNames: string;
  paternalSurname: string;
  maternalSurname: string;
  phone: string;
  roleId: string;
  branchIds: string[];
}

const UNSAFE_METHODS = new Set(["POST", "PUT", "DELETE"]);
const OFFLINE_MESSAGE = "No pudimos conectar con el servidor. Revisa tu internet e inténtalo otra vez.";

function csrfCookie(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

/** The server renews this token after signing in, so it is requested when missing. */
async function csrfToken(): Promise<string | null> {
  const existing = csrfCookie();
  if (existing) return existing;
  await fetch("/api/v1/me", { credentials: "same-origin" }).catch(() => undefined);
  return csrfCookie();
}

/** Identifies one user action, so a retry after a lost connection never repeats it. */
export function newIdempotencyKey(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

async function request<T>(method: string, path: string, body?: unknown, extraHeaders: Record<string, string> = {}): Promise<T> {
  const headers: Record<string, string> = { ...extraHeaders };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (UNSAFE_METHODS.has(method)) {
    const token = await csrfToken();
    if (token) headers["X-XSRF-TOKEN"] = token;
  }

  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      headers,
      credentials: "same-origin",
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, "OFFLINE", OFFLINE_MESSAGE);
  }

  if (response.ok) {
    const text = await response.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }
  const problem = (await response.json().catch(() => null)) as { code?: string; detail?: string } | null;
  const message = problem?.code ? (problem.detail ?? OFFLINE_MESSAGE) : messageForStatus(response.status);
  throw new ApiError(response.status, problem?.code ?? "REQUEST_FAILED", message);
}

function messageForStatus(status: number): string {
  if (status === 400) return "Revisa los datos e inténtalo otra vez.";
  if (status === 401) return "Tu sesión terminó. Vuelve a ingresar.";
  if (status === 403) return "No tienes permiso para hacer esto.";
  if (status >= 500) return "Tuvimos un problema. Inténtalo de nuevo en unos minutos.";
  return "No pudimos completar la acción.";
}

const business = (businessId: string) => `/businesses/${businessId}`;

export const api = {
  me: () => request<Me>("GET", "/me"),
  login: (phone: string, password: string) => request<void>("POST", "/auth/login", { phone, password }),
  logout: () => request<void>("POST", "/auth/logout"),
  changePassword: (currentPassword: string, newPassword: string) =>
    request<void>("POST", "/auth/password", { currentPassword, newPassword }),
  requestPasswordReset: (phone: string) => request<void>("POST", "/auth/password-reset/request", { phone }),
  confirmPasswordReset: (token: string, newPassword: string) =>
    request<void>("POST", "/auth/password-reset/confirm", { token, newPassword }),
  changeEmail: (email: string, currentPassword: string) => request<void>("POST", "/auth/email", { email, currentPassword }),
  confirmEmail: (token: string) => request<void>("POST", "/auth/email/verify", { token }),
  registerBusiness: (input: NewBusiness) => request<{ businessId: string }>("POST", "/onboarding/businesses", input),
  access: (businessId: string) => request<MyAccess>("GET", `${business(businessId)}/access`),
  branches: (businessId: string) => request<Branch[]>("GET", `${business(businessId)}/branches`),
  roles: (businessId: string) => request<Role[]>("GET", `${business(businessId)}/roles`),
  createRole: (businessId: string, input: RoleInput, idempotencyKey: string) =>
    request<{ id: string }>("POST", `${business(businessId)}/roles`, input, { "Idempotency-Key": idempotencyKey }),
  updateRole: (businessId: string, roleId: string, input: RoleInput) =>
    request<void>("PUT", `${business(businessId)}/roles/${roleId}`, input),
  deleteRole: (businessId: string, roleId: string) => request<void>("DELETE", `${business(businessId)}/roles/${roleId}`),
  staff: (businessId: string) => request<StaffMember[]>("GET", `${business(businessId)}/staff`),
  addStaff: (businessId: string, input: NewStaff) =>
    request<{ staff: StaffMember; temporaryPassword: string | null }>("POST", `${business(businessId)}/staff`, input),
  changeAssignment: (businessId: string, personId: string, roleId: string, branchIds: string[]) =>
    request<void>("PUT", `${business(businessId)}/staff/${personId}/assignment`, { roleId, branchIds }),
  resetStaffPassword: (businessId: string, personId: string) =>
    request<{ temporaryPassword: string }>("POST", `${business(businessId)}/staff/${personId}/temporary-password`),
  revokeStaff: (businessId: string, personId: string) => request<void>("DELETE", `${business(businessId)}/staff/${personId}`),
};

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : "No pudimos completar la acción.";
}
