import type { components } from "./api-contract";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

type Schemas = components["schemas"];

export type Person = Schemas["PersonProfile"];
export type BusinessSummary = Schemas["BusinessSummary"];
export type Me = Schemas["Me"];
export type AccessScope = Schemas["GrantRequest"]["scope"];
export type Permission = Schemas["GrantRequest"]["permission"];
export type LimitKey = Schemas["LimitKey"];
export type PermissionGrant = Schemas["PermissionGrant"];
export type Role = Schemas["RoleView"];
export type RoleInput = Schemas["RoleRequest"];
export type Branch = Schemas["BranchView"];
export type ProductSort = "NAME" | "PRICE_HIGH" | "PRICE_LOW" | "STOCK_LOW" | "STOCK_HIGH";
export type StaffMember = Schemas["StaffView"];
export type MyAccess = Schemas["MyAccess"];
export type NewBusiness = Schemas["RegisterBusiness"];
export type BusinessCategory = Schemas["CategoryView"];
export type TwoStepEnrollment = Schemas["Enrollment"];
export type BusinessCapability = Schemas["CapabilitiesRequest"]["enabled"][number];
export type InventorySummary = Schemas["InventorySummary"];
export type AlertView = Schemas["AlertView"];
export type AlertSettings = Schemas["AlertSettings"];
export type ImportPreview = Schemas["ImportPreview"];
export type SetupView = Schemas["SetupView"];
export type ProductSummary = Schemas["ProductSummary"];
export type ProductPage = Schemas["ProductPage"];
export type ProductDetail = Schemas["ProductDetail"];
export type Transfer = Schemas["TransferView"];
export type TransferRow = Schemas["TransferRow"];
export type TransferStatus = Transfer["status"];
export type TransferInput = Schemas["TransferBody"];
export type FoodSettings = Schemas["FoodSettings"];
export type DiningTable = Schemas["TableView"];
export type TableLayoutEntry = Schemas["TableLayoutEntry"];
export type Order = Schemas["OrderView"];
export type OrderLine = Schemas["OrderLineView"];
export type RoundLineInput = Schemas["RoundLineBody"];
export type KitchenRound = Schemas["KitchenRound"];
export type OrderBill = Schemas["Bill"];
export type OrderCharge = Schemas["OrderCharge"];
export type OrderChargeInput = Schemas["OrderChargeBody"];
export type Recipe = Schemas["RecipeView"];
export type RecipeLineInput = Schemas["RecipeLineRequest"];
export type Combo = Schemas["ComboView"];
export type ComboGroupInput = Schemas["ComboGroupRequest"];
export type ReportWaiter = Schemas["ReportWaiter"];
export type ReceiveInput = Schemas["ReceiveBody"];
export type ProductRequest = Schemas["ProductRequest"];
export type ProductUpdate = Schemas["ProductUpdateRequest"];
export type ProductAttention = "ALL" | "LOW_STOCK" | "EXPIRING";
export type MovementView = Schemas["MovementView"];
export type MovementPage = Schemas["MovementPage"];
export type StockMovement = Schemas["StockMovementRequest"];
export type StockAction = StockMovement["action"];
export type NewStaff = Schemas["StaffRequest"];
export type SaleItem = Schemas["Item"];
export type PriceTier = Schemas["PriceTier"];
export type CustomerType = Schemas["CustomerType"];
export type WholesaleSnapshot = Schemas["WholesaleSnapshot"];
export type CustomerTypeView = Schemas["TypeView"];
export type CustomerTypeInput = Schemas["TypeRequest"];
export type PresentationTiers = Schemas["PresentationTiers"];
export type QuoteDetail = Schemas["QuoteDetail"];
export type QuoteSummary = Schemas["QuoteSummary"];
export type QuoteStatus = QuoteDetail["status"];
export type QuoteInput = Schemas["NewQuoteRequest"];
export type SaleCatalogPage = Schemas["CatalogPage"];
export type Sale = Schemas["SaleDetail"];
export type SaleReturn = Schemas["ReturnView"];
export type SaleReturnInput = Schemas["SaleReturnRequest"];
export type Layaway = Schemas["LayawayView"];
export type LayawayRow = Schemas["LayawayRow"];
export type CommissionSettings = Schemas["CommissionSettings"];
export type WorkOrder = Schemas["WorkOrderView"];
export type CustomField = Schemas["FieldView"];
export type CustomFieldRequest = Schemas["FieldRequest"];
export type RecordFields = Schemas["RecordFields"];
export type FieldEntity = "products" | "customers";
export type ApiKey = Schemas["KeyView"];
export type ApiKeyCreated = Schemas["CreatedKey"];
export type ApiScope = ApiKey["scopes"][number];
export type WebhookEndpoint = Schemas["Endpoint"];
export type WebhookCreated = Schemas["Created"];
export type WebhookDelivery = Schemas["Delivery"];
export type WebhookTest = Schemas["TestResult"];
export type AutomationRule = Schemas["RuleView"];
export type AutomationRuleRequest = Schemas["RuleRequest"];
export type AutomationNotice = Schemas["NoticeView"];
export type AutomationRun = Schemas["RunView"];
export type ReportSummary = Schemas["ReportSummary"];
export type ReportTimeline = Schemas["ReportTimeline"];
export type ReportProduct = Schemas["ReportProductAmount"];
export type ReportPerson = Schemas["ReportPersonAmount"];
export type ReportIdleProduct = Schemas["ReportIdleProduct"];
export type ReportLosses = Schemas["ReportLosses"];
export type StockCount = Schemas["StockCount"];
export type ReorderList = Schemas["ReorderList"];
export type MarginList = Schemas["MarginList"];
export type WorkOrderRow = Schemas["WorkOrderRow"];
export type WorkOrderInput = Schemas["NewWorkOrderRequest"];
export type WorkOrderLine = Schemas["SaleLineRequest"];
export type CommissionRule = Schemas["CommissionRuleView"];
export type CommissionRuleInput = Schemas["CommissionRuleRequest"];
export type CommissionSummary = Schemas["CommissionSummary"];
export type CommissionPerson = Schemas["CommissionPersonTotal"];
export type CommissionDetail = Schemas["CommissionPersonDetail"];
export type CommissionPaymentInput = Schemas["CommissionPaymentRequest"];
export type LayawayInput = Schemas["NewLayawayRequest"];
export type LayawayCancelInput = Schemas["LayawayCancelRequest"];
export type SaleInput = Schemas["NewSaleRequest"];
export type InvoicingSetup = Schemas["InvoicingSetup"];
export type InvoicingCredential = Schemas["InvoicingCredential"];
export type TaxProfileInput = Schemas["ProfileRequest"];
export type SunatTestResult = Schemas["SunatTestResult"];
export type ReceiptAvailability = Schemas["Availability"];
export type IssuedReceipt = Schemas["IssuedReceipt"];
export type ProductTax = Schemas["ProductTaxView"];
export type ProductTaxInput = Schemas["ProductTaxRequest"];
export type ReceiptRow = Schemas["ReceiptRow"];
/** The person's own password again, and a code when they use two steps: asked before any tax secret changes. */
export type Proof = { password: string; code?: string };
export type SaleSettings = Schemas["SaleSettings"];
export type PaymentMethod = Schemas["SalePaymentRequest"]["method"];
export type CashStatus = Schemas["CashStatus"];
export type UnregisteredItem = Schemas["UnregisteredItem"];
export type ProductAlternative = Schemas["ChosenAlternative"];
export type CashDay = Schemas["CashDay"];
export type CashSession = Schemas["SessionView"];
export type CashCount = Schemas["CashCountView"];
export type WalletPending = Schemas["WalletPending"];
export type DaySales = Schemas["DaySales"];
export type SaleShortage = Schemas["ShortageView"];
export type CustomerSummary = Schemas["CustomerSummary"];
export type CustomerDetail = Schemas["CustomerDetail"];
export type CustomerInput = Schemas["CustomerRequest"];
export type CustomerRequirements = Schemas["CustomerRequirements"];
export type Taxpayer = Schemas["Taxpayer"];
export type TaxMonth = Schemas["TaxMonth"];
export type AgendaDay = Schemas["AgendaDay"];
export type AppointmentView = Schemas["AppointmentView"];
export type AppointmentSettings = Schemas["AppointmentSettings"];
export type AppointmentRequest = Schemas["AppointmentRequest"];
export type AppointmentStatus = AppointmentView["status"];
export type SunatCheck = Schemas["SunatCheck"];
export type SunatLine = Schemas["SunatLine"];
export type SubscriptionNotice = Schemas["SubscriptionNotice"];
export type PlatformOverview = Schemas["PlatformOverview"];
export type PanelBusiness = Schemas["PanelBusiness"];
export type PanelBusinessDetail = Schemas["PanelBusinessDetail"];
export type PlatformSettings = Schemas["PlatformSettings"];
export type SubscriptionPaymentRequest = Schemas["SubscriptionPaymentRequest"];
export type SubscriptionStatus = PanelBusiness["status"];
export type CreditStatement = Schemas["CreditStatement"];
export type CreditMovement = Schemas["CreditMovementView"];
export type CreditWalletPending = Schemas["CreditWalletPending"];
export type SupplierSummary = Schemas["SupplierSummary"];
export type SupplierDetail = Schemas["SupplierDetail"];
export type SupplierInput = Schemas["SupplierRequest"];
export type PurchaseInput = Schemas["PurchaseRequest"];
export type PurchaseLineInput = Schemas["PurchaseLineRequest"];
export type PurchaseDetail = Schemas["PurchaseDetail"];
export type PurchaseSummary = Schemas["PurchaseSummary"];
export type Payable = Schemas["Payable"];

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
  login: (phone: string, password: string) =>
    request<Schemas["TwoStepChallenge"] | undefined>("POST", "/auth/login", { phone, password }),
  completeTwoStepLogin: (challengeToken: string, code: string) =>
    request<void>("POST", "/auth/login/two-step", { challengeToken, code }),
  beginTwoStep: (currentPassword: string) => request<TwoStepEnrollment>("POST", "/auth/two-step/setup", { currentPassword }),
  confirmTwoStep: (code: string) => request<Schemas["RecoveryCodeList"]>("POST", "/auth/two-step/confirm", { code }),
  disableTwoStep: (currentPassword: string, code: string) =>
    request<void>("POST", "/auth/two-step/disable", { currentPassword, code }),
  logout: () => request<void>("POST", "/auth/logout"),
  changePassword: (currentPassword: string, newPassword: string) =>
    request<void>("POST", "/auth/password", { currentPassword, newPassword }),
  requestPasswordReset: (phone: string) => request<void>("POST", "/auth/password-reset/request", { phone }),
  confirmPasswordReset: (token: string, newPassword: string) =>
    request<void>("POST", "/auth/password-reset/confirm", { token, newPassword }),
  changeEmail: (email: string, currentPassword: string) => request<void>("POST", "/auth/email", { email, currentPassword }),
  confirmEmail: (token: string) => request<void>("POST", "/auth/email/verify", { token }),
  businessCategories: () => request<BusinessCategory[]>("GET", "/business-categories"),
  registerBusiness: (input: NewBusiness) => request<{ businessId: string }>("POST", "/onboarding/businesses", input),
  access: (businessId: string) => request<MyAccess>("GET", `${business(businessId)}/access`),
  branches: (businessId: string) => request<Branch[]>("GET", `${business(businessId)}/branches`),
  addBranch: (businessId: string, name: string) => request<Branch>("POST", `${business(businessId)}/branches`, { name }),
  renameBranch: (businessId: string, branchId: string, name: string) => request<void>("PUT", `${business(businessId)}/branches/${branchId}`, { name }),
  roles: (businessId: string) => request<Role[]>("GET", `${business(businessId)}/roles`),
  createRole: (businessId: string, input: RoleInput, idempotencyKey: string) =>
    request<{ id: string }>("POST", `${business(businessId)}/roles`, input, { "Idempotency-Key": idempotencyKey }),
  updateRole: (businessId: string, roleId: string, input: RoleInput) =>
    request<void>("PUT", `${business(businessId)}/roles/${roleId}`, input),
  customFields: (businessId: string, entity: FieldEntity) => request<CustomField[]>("GET", `${business(businessId)}/custom-fields/${entity}`),
  addCustomField: (businessId: string, entity: FieldEntity, field: CustomFieldRequest) => request<CustomField[]>("POST", `${business(businessId)}/custom-fields/${entity}`, field),
  changeCustomField: (businessId: string, entity: FieldEntity, fieldId: string, field: CustomFieldRequest) =>
    request<CustomField[]>("PUT", `${business(businessId)}/custom-fields/${entity}/${fieldId}`, field),
  archiveCustomField: (businessId: string, entity: FieldEntity, fieldId: string, archived: boolean) =>
    request<CustomField[]>("PUT", `${business(businessId)}/custom-fields/${entity}/${fieldId}/archived`, { archived }),
  recordFields: (businessId: string, entity: FieldEntity, recordId: string) => request<RecordFields>("GET", `${business(businessId)}/custom-values/${entity}/${recordId}`),
  saveRecordFields: (businessId: string, entity: FieldEntity, recordId: string, values: Record<string, string>) =>
    request<RecordFields>("PUT", `${business(businessId)}/custom-values/${entity}/${recordId}`, { values }),
  apiKeys: (businessId: string) => request<ApiKey[]>("GET", `${business(businessId)}/api-keys`),
  createApiKey: (businessId: string, name: string, scopes: ApiScope[]) => request<ApiKeyCreated>("POST", `${business(businessId)}/api-keys`, { name, scopes }),
  revokeApiKey: (businessId: string, keyId: string) => request<void>("DELETE", `${business(businessId)}/api-keys/${keyId}`),
  webhooks: (businessId: string) => request<WebhookEndpoint[]>("GET", `${business(businessId)}/webhooks`),
  createWebhook: (businessId: string, url: string, eventTypes: string[]) => request<WebhookCreated>("POST", `${business(businessId)}/webhooks`, { url, eventTypes }),
  enableWebhook: (businessId: string, webhookId: string, enabled: boolean) => request<void>("PUT", `${business(businessId)}/webhooks/${webhookId}/enabled`, { enabled }),
  deleteWebhook: (businessId: string, webhookId: string) => request<void>("DELETE", `${business(businessId)}/webhooks/${webhookId}`),
  testWebhook: (businessId: string, webhookId: string) => request<WebhookTest>("POST", `${business(businessId)}/webhooks/${webhookId}/test`),
  webhookDeliveries: (businessId: string) => request<WebhookDelivery[]>("GET", `${business(businessId)}/webhook-deliveries`),
  automationRules: (businessId: string) => request<AutomationRule[]>("GET", `${business(businessId)}/automation-rules`),
  createAutomationRule: (businessId: string, rule: AutomationRuleRequest) => request<AutomationRule>("POST", `${business(businessId)}/automation-rules`, rule),
  updateAutomationRule: (businessId: string, ruleId: string, version: number, rule: AutomationRuleRequest) =>
    request<AutomationRule>("PUT", `${business(businessId)}/automation-rules/${ruleId}`, { version, rule }),
  deleteAutomationRule: (businessId: string, ruleId: string) => request<void>("DELETE", `${business(businessId)}/automation-rules/${ruleId}`),
  automationRuns: (businessId: string) => request<AutomationRun[]>("GET", `${business(businessId)}/automation-runs`),
  automationNotices: (businessId: string) => request<AutomationNotice[]>("GET", `${business(businessId)}/automation-notices`),
  deleteRole: (businessId: string, roleId: string) => request<void>("DELETE", `${business(businessId)}/roles/${roleId}`),
  staff: (businessId: string) => request<StaffMember[]>("GET", `${business(businessId)}/staff`),
  addStaff: (businessId: string, input: NewStaff) =>
    request<{ staff: StaffMember; temporaryPassword: string | null }>("POST", `${business(businessId)}/staff`, input),
  changeAssignment: (businessId: string, personId: string, roleId: string, branchIds: string[]) =>
    request<void>("PUT", `${business(businessId)}/staff/${personId}/assignment`, { roleId, branchIds }),
  resetStaffPassword: (businessId: string, personId: string) =>
    request<{ temporaryPassword: string }>("POST", `${business(businessId)}/staff/${personId}/temporary-password`),
  revokeStaff: (businessId: string, personId: string) => request<void>("DELETE", `${business(businessId)}/staff/${personId}`),
  alerts: (businessId: string, branchId: string) =>
    request<Schemas["AlertList"]>("GET", `${business(businessId)}/alerts?branchId=${encodeURIComponent(branchId)}`),
  alertSettings: (businessId: string) => request<AlertSettings>("GET", `${business(businessId)}/alert-settings`),
  changeAlertSettings: (businessId: string, settings: Schemas["AlertSettingsRequest"]) =>
    request<void>("PUT", `${business(businessId)}/alert-settings`, settings),
  muteAlert: (businessId: string, kind: AlertView["kind"], muted: boolean) =>
    request<void>("PUT", `${business(businessId)}/alert-mutes`, { kind, muted }),
  pushKey: () => request<{ publicKey: string }>("GET", "/push/key"),
  subscribePush: (subscription: { endpoint: string; keys: { p256dh: string; auth: string } }) =>
    request<void>("POST", "/push/subscriptions", subscription),
  unsubscribePush: (endpoint: string) => request<void>("POST", "/push/subscription-removals", { endpoint }),
  setup: (businessId: string) => request<Schemas["SetupView"]>("GET", `${business(businessId)}/setup`),
  changeSetup: (businessId: string, change: Schemas["SetupRequest"]) => request<Schemas["SetupView"]>("PUT", `${business(businessId)}/setup`, change),
  appearance: (businessId: string) => request<Schemas["AppearanceView"]>("GET", `${business(businessId)}/appearance`),
  changeAppearance: (businessId: string, accent: Schemas["AppearanceView"]["accent"]) =>
    request<void>("PUT", `${business(businessId)}/appearance`, { accent }),
  capabilities: (businessId: string) => request<{ enabled: BusinessCapability[] }>("GET", `${business(businessId)}/capabilities`),
  changeCapabilities: (businessId: string, enabled: BusinessCapability[]) =>
    request<void>("PUT", `${business(businessId)}/capabilities`, { enabled }),
  previewProductImport: (businessId: string, branchId: string | null, content: string) =>
    request<Schemas["ImportPreview"]>("POST", `${business(businessId)}/product-imports/preview`, { branchId: branchId ?? undefined, content }),
  importProducts: (businessId: string, branchId: string, content: string, idempotencyKey: string) =>
    request<Schemas["ImportResult"]>("POST", `${business(businessId)}/product-imports`, { branchId, content }, { "Idempotency-Key": idempotencyKey }),
  inventorySummary: (businessId: string) => request<InventorySummary>("GET", `${business(businessId)}/inventory/summary`),
  changeInventorySettings: (businessId: string, expiryAlertDays: number) =>
    request<void>("PUT", `${business(businessId)}/inventory/settings`, { expiryAlertDays }),
  productLines: (businessId: string) => request<string[]>("GET", `${business(businessId)}/product-lines`),
  products: (businessId: string, filter: { search?: string; attention?: ProductAttention; sort?: ProductSort; cursor?: string }) => {
    const query = new URLSearchParams();
    if (filter.sort && filter.sort !== "NAME") query.set("sort", filter.sort);
    if (filter.search) query.set("search", filter.search);
    if (filter.attention) query.set("attention", filter.attention);
    if (filter.cursor) query.set("cursor", filter.cursor);
    return request<ProductPage>("GET", `${business(businessId)}/products?${query}`);
  },
  /** With {@code branchId}, only that branch's stock, lots and serials. */
  product: (businessId: string, productId: string, branchId?: string | null) =>
    request<ProductDetail>("GET", `${business(businessId)}/products/${productId}${branchId ? `?branchId=${branchId}` : ""}`),
  /** Goods sent from one branch and received in another. */
  transfers: (businessId: string, filter: { status?: TransferStatus; branchId?: string } = {}) => {
    const query = new URLSearchParams();
    if (filter.status) query.set("status", filter.status);
    if (filter.branchId) query.set("branchId", filter.branchId);
    return request<TransferRow[]>("GET", `${business(businessId)}/transfers?${query}`);
  },
  transfer: (businessId: string, transferId: string) => request<Transfer>("GET", `${business(businessId)}/transfers/${transferId}`),
  sendTransfer: (businessId: string, input: TransferInput, idempotencyKey: string) =>
    request<Transfer>("POST", `${business(businessId)}/transfers`, input, { "Idempotency-Key": idempotencyKey }),
  receiveTransfer: (businessId: string, transferId: string, input: ReceiveInput) =>
    request<Transfer>("POST", `${business(businessId)}/transfers/${transferId}/receive`, input),
  cancelTransfer: (businessId: string, transferId: string) => request<Transfer>("POST", `${business(businessId)}/transfers/${transferId}/cancel`),
  foodSettings: (businessId: string) => request<FoodSettings>("GET", `${business(businessId)}/food-settings`),
  saveFoodSettings: (businessId: string, input: FoodSettings) => request<FoodSettings>("PUT", `${business(businessId)}/food-settings`, input),
  tables: (businessId: string, branchId: string) => request<DiningTable[]>("GET", `${business(businessId)}/branches/${branchId}/tables`),
  saveTables: (businessId: string, branchId: string, tables: TableLayoutEntry[]) =>
    request<DiningTable[]>("PUT", `${business(businessId)}/branches/${branchId}/tables`, { tables }),
  openOrders: (businessId: string, branchId: string) => request<Order[]>("GET", `${business(businessId)}/branches/${branchId}/orders`),
  order: (businessId: string, orderId: string) => request<Order>("GET", `${business(businessId)}/orders/${orderId}`),
  openOrder: (businessId: string, input: { branchId: string; tableId?: string; takeaway: boolean; customerName?: string }, idempotencyKey: string) =>
    request<Order>("POST", `${business(businessId)}/orders`, input, { "Idempotency-Key": idempotencyKey }),
  sendRound: (businessId: string, orderId: string, lines: RoundLineInput[], idempotencyKey: string) =>
    request<Order>("POST", `${business(businessId)}/orders/${orderId}/rounds`, { lines }, { "Idempotency-Key": idempotencyKey }),
  voidOrderLine: (businessId: string, orderId: string, lineId: string, reason: string, cooked: boolean) =>
    request<Order>("POST", `${business(businessId)}/orders/${orderId}/lines/${lineId}/void`, { reason, cooked }),
  moveOrder: (businessId: string, orderId: string, tableId: string) => request<Order>("POST", `${business(businessId)}/orders/${orderId}/move`, { tableId }),
  cancelOrder: (businessId: string, orderId: string) => request<Order>("POST", `${business(businessId)}/orders/${orderId}/cancel`),
  orderBill: (businessId: string, orderId: string) => request<OrderBill>("GET", `${business(businessId)}/orders/${orderId}/bill`),
  chargeOrder: (businessId: string, orderId: string, input: OrderChargeInput, idempotencyKey: string) =>
    request<OrderCharge>("POST", `${business(businessId)}/orders/${orderId}/charge`, input, { "Idempotency-Key": idempotencyKey }),
  kitchen: (businessId: string, branchId: string) => request<KitchenRound[]>("GET", `${business(businessId)}/branches/${branchId}/kitchen`),
  roundReady: (businessId: string, orderId: string, round: number) =>
    request<Order>("POST", `${business(businessId)}/orders/${orderId}/rounds/${round}/ready`),
  soldOut: (businessId: string, branchId: string) => request<string[]>("GET", `${business(businessId)}/branches/${branchId}/sold-out`),
  markSoldOut: (businessId: string, branchId: string, productId: string, soldOut: boolean) =>
    request<string[]>(soldOut ? "PUT" : "DELETE", `${business(businessId)}/branches/${branchId}/sold-out/${productId}`),
  recipe: (businessId: string, productId: string) => request<Recipe>("GET", `${business(businessId)}/products/${productId}/recipe`),
  saveRecipe: (businessId: string, productId: string, lines: RecipeLineInput[]) =>
    request<Recipe>("PUT", `${business(businessId)}/products/${productId}/recipe`, { lines }),
  combo: (businessId: string, productId: string) => request<Combo>("GET", `${business(businessId)}/products/${productId}/combo`),
  saveCombo: (businessId: string, productId: string, groups: ComboGroupInput[]) =>
    request<Combo>("PUT", `${business(businessId)}/products/${productId}/combo`, { groups }),
  waiterReport: (businessId: string, branchId: string, from: string, to: string) =>
    request<ReportWaiter[]>("GET", `${business(businessId)}/branches/${branchId}/reports/waiters?from=${from}&to=${to}`),
  createProduct: (businessId: string, input: ProductRequest, idempotencyKey: string) =>
    request<{ id: string }>("POST", `${business(businessId)}/products`, input, { "Idempotency-Key": idempotencyKey }),
  updateProduct: (businessId: string, productId: string, input: ProductUpdate) =>
    request<void>("PUT", `${business(businessId)}/products/${productId}`, input),
  assignBarcodes: (businessId: string, productId: string) => request<{ assigned: number }>("POST", `${business(businessId)}/products/${productId}/barcodes`),
  archiveProduct: (businessId: string, productId: string) => request<void>("POST", `${business(businessId)}/products/${productId}/archive`),
  restoreProduct: (businessId: string, productId: string) => request<void>("POST", `${business(businessId)}/products/${productId}/restore`),
  productAlternatives: (businessId: string, productId: string) =>
    request<ProductAlternative[]>("GET", `${business(businessId)}/products/${productId}/alternatives`),
  changeProductAlternatives: (businessId: string, productId: string, productIds: string[]) =>
    request<void>("PUT", `${business(businessId)}/products/${productId}/alternatives`, { productIds }),
  productMovements: (businessId: string, productId: string, cursor?: string) =>
    request<MovementPage>("GET", `${business(businessId)}/products/${productId}/movements${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ""}`),
  recordStock: (businessId: string, input: StockMovement, idempotencyKey: string) =>
    request<Schemas["StockResult"]>("POST", `${business(businessId)}/stock-movements`, input, { "Idempotency-Key": idempotencyKey }),
  /** Every product the branch sells, for the counter to keep on the device. */
  saleCatalogSnapshot: (businessId: string, branchId: string) =>
    request<SaleItem[]>("GET", `${business(businessId)}/branches/${branchId}/sale-catalog/snapshot`),
  /** Prices by quantity and kinds of customer, for the counter to keep on the device. Needs the WHOLESALE extra. */
  wholesaleSnapshot: (businessId: string) => request<WholesaleSnapshot>("GET", `${business(businessId)}/wholesale/snapshot`),
  saleCatalog: (businessId: string, branchId: string, filter: { search?: string; line?: string; brand?: string; everything?: boolean }) => {
    const query = new URLSearchParams();
    if (filter.search) query.set("search", filter.search);
    if (filter.line) query.set("line", filter.line);
    if (filter.brand) query.set("brand", filter.brand);
    if (filter.everything) query.set("everything", "true");
    return request<SaleCatalogPage>("GET", `${business(businessId)}/branches/${branchId}/sale-catalog?${query}`);
  },
  invoicingSetup: (businessId: string) => request<InvoicingSetup>("GET", `${business(businessId)}/einvoice/setup`),
  saveTaxProfile: (businessId: string, profile: TaxProfileInput) => request<InvoicingSetup>("PUT", `${business(businessId)}/einvoice/profile`, profile),
  uploadCertificate: (businessId: string, fileBase64: string, password: string, proof: Proof) =>
    request<InvoicingCredential>("PUT", `${business(businessId)}/einvoice/certificate`, { fileBase64, password, proof }),
  saveSol: (businessId: string, user: string, password: string, proof: Proof) =>
    request<InvoicingCredential>("PUT", `${business(businessId)}/einvoice/sol`, { user, password, proof }),
  testSunat: (businessId: string) => request<SunatTestResult>("POST", `${business(businessId)}/einvoice/test`),
  goLive: (businessId: string) => request<InvoicingSetup>("POST", `${business(businessId)}/einvoice/go-live`),
  receiptAvailability: (businessId: string, branchId: string) =>
    request<ReceiptAvailability>("GET", `${business(businessId)}/branches/${branchId}/einvoice/availability`),
  productTax: (businessId: string, productId: string) => request<ProductTax>("GET", `${business(businessId)}/products/${productId}/tax`),
  receiptsOfDay: (businessId: string, branchId: string, day?: string) =>
    request<ReceiptRow[]>("GET", `${business(businessId)}/branches/${branchId}/einvoice/receipts${day ? `?day=${day}` : ""}`),
  changeProductTax: (businessId: string, productId: string, tax: ProductTaxInput) =>
    request<ProductTax>("PUT", `${business(businessId)}/products/${productId}/tax`, tax),
  sell: (businessId: string, input: SaleInput, idempotencyKey: string) =>
    request<Sale>("POST", `${business(businessId)}/sales`, input, { "Idempotency-Key": idempotencyKey }),
  unregisteredItems: (businessId: string, branchId: string) =>
    request<UnregisteredItem[]>("GET", `${business(businessId)}/branches/${branchId}/unregistered-items`),
  resolveUnregistered: (businessId: string, lineId: string, productId: string | null) =>
    request<void>("POST", `${business(businessId)}/unregistered-items/${lineId}/resolution`, { productId: productId ?? undefined }),
  saleSettings: (businessId: string) => request<SaleSettings>("GET", `${business(businessId)}/sale-settings`),
  changeSaleSettings: (businessId: string, settings: SaleSettings) => request<void>("PUT", `${business(businessId)}/sale-settings`, settings),
  cashStatus: (businessId: string, branchId: string) => request<CashStatus>("GET", `${business(businessId)}/branches/${branchId}/cash-status`),
  cashDay: (businessId: string, branchId: string) => request<CashDay>("GET", `${business(businessId)}/branches/${branchId}/cash-day`),
  recordDayMovement: (businessId: string, branchId: string, input: Schemas["DayMovementRequest"], idempotencyKey: string) =>
    request<unknown>("POST", `${business(businessId)}/branches/${branchId}/cash-day-movements`, input, { "Idempotency-Key": idempotencyKey }),
  countCash: (businessId: string, branchId: string, input: Schemas["CashCountRequest"], idempotencyKey: string) =>
    request<CashCount>("POST", `${business(businessId)}/branches/${branchId}/cash-counts`, input, { "Idempotency-Key": idempotencyKey }),
  changeCashMode: (businessId: string, branchId: string, mode: CashStatus["mode"]) =>
    request<void>("PUT", `${business(businessId)}/branches/${branchId}/cash-mode`, { mode }),
  createCashRegister: (businessId: string, branchId: string, name: string, idempotencyKey: string) =>
    request<Schemas["RegisterView"]>("POST", `${business(businessId)}/branches/${branchId}/cash-registers`, { name }, { "Idempotency-Key": idempotencyKey }),
  recordCashMovement: (businessId: string, sessionId: string, input: Schemas["ManualMovementRequest"], idempotencyKey: string) =>
    request<CashSession>("POST", `${business(businessId)}/cash-sessions/${sessionId}/movements`, input, { "Idempotency-Key": idempotencyKey }),
  closeCashSession: (businessId: string, sessionId: string, input: Schemas["CloseSessionRequest"], idempotencyKey: string) =>
    request<CashSession>("POST", `${business(businessId)}/cash-sessions/${sessionId}/close`, input, { "Idempotency-Key": idempotencyKey }),
  daySales: (businessId: string, branchId: string, day?: string) =>
    request<DaySales>("GET", `${business(businessId)}/branches/${branchId}/sales${day ? `?day=${day}` : ""}`),
  sale: (businessId: string, saleId: string) => request<Sale>("GET", `${business(businessId)}/sales/${saleId}`),
  voidSale: (businessId: string, saleId: string, reason: string, idempotencyKey: string) =>
    request<SaleReturn>("POST", `${business(businessId)}/sales/${saleId}/void`, { reason }, { "Idempotency-Key": idempotencyKey }),
  returnSale: (businessId: string, saleId: string, input: SaleReturnInput, idempotencyKey: string) =>
    request<SaleReturn>("POST", `${business(businessId)}/sales/${saleId}/returns`, input, { "Idempotency-Key": idempotencyKey }),
  report: <T>(businessId: string, branchId: string, name: "summary" | "timeline" | "top-products" | "people", from: string, to: string) =>
    request<T>("GET", `${business(businessId)}/branches/${branchId}/reports/${name}?from=${from}&to=${to}`),
  openStockCount: (businessId: string, branchId: string) =>
    request<StockCount | undefined>("GET", `${business(businessId)}/branches/${branchId}/stock-counts/open`),
  startStockCount: (businessId: string, branchId: string, name?: string) =>
    request<StockCount>("POST", `${business(businessId)}/stock-counts`, { branchId, name }),
  countStockLine: (businessId: string, countId: string, productId: string, variantId: string, quantity: number) =>
    request<StockCount>("PUT", `${business(businessId)}/stock-counts/${countId}/lines`, { productId, variantId, quantity }),
  stockCount: (businessId: string, countId: string) => request<StockCount>("GET", `${business(businessId)}/stock-counts/${countId}`),
  stockCountPending: (businessId: string, countId: string, query: string) =>
    request<StockCount["pending"]>("GET", `${business(businessId)}/stock-counts/${countId}/pending?q=${encodeURIComponent(query)}`),
  confirmStockCount: (businessId: string, countId: string, reviewed: { reviewedLines: number; reviewedUntil?: string }, idempotencyKey: string) =>
    request<Schemas["CountConfirmed"]>("POST", `${business(businessId)}/stock-counts/${countId}/confirmation`, reviewed, { "Idempotency-Key": idempotencyKey }),
  thinMargins: (businessId: string, branchId: string, target: number) =>
    request<MarginList>("GET", `${business(businessId)}/branches/${branchId}/thin-margins?target=${target}`),
  changePresentationPrice: (businessId: string, productId: string, presentationId: string, seenPriceCents: number, newPriceCents: number) =>
    request<void>("PUT", `${business(businessId)}/products/${productId}/presentations/${presentationId}/price`, { seenPriceCents, newPriceCents }),
  reorder: (businessId: string, branchId: string, days: number) => request<ReorderList>("GET", `${business(businessId)}/branches/${branchId}/reorder?days=${days}`),
  cancelStockCount: (businessId: string, countId: string) => request<void>("POST", `${business(businessId)}/stock-counts/${countId}/cancellation`),
  losses: (businessId: string, branchId: string, from: string, to: string) =>
    request<ReportLosses>("GET", `${business(businessId)}/branches/${branchId}/reports/losses?from=${from}&to=${to}`),
  idleProducts: (businessId: string, branchId: string, days: number) =>
    request<ReportIdleProduct[]>("GET", `${business(businessId)}/branches/${branchId}/reports/idle-products?days=${days}`),
  /** A plain link: the browser downloads the file with the same session. */
  exportUrl: (businessId: string) => `/api/v1${business(businessId)}/export`,
  reportFileUrl: (businessId: string, branchId: string, name: "sales" | "top-products", from: string, to: string) =>
    `/api/v1${business(businessId)}/branches/${branchId}/reports/${name}/file?from=${from}&to=${to}`,
  workOrders: (businessId: string, branchId: string) => request<WorkOrderRow[]>("GET", `${business(businessId)}/branches/${branchId}/work-orders`),
  workOrder: (businessId: string, orderId: string) => request<WorkOrder>("GET", `${business(businessId)}/work-orders/${orderId}`),
  receiveWorkOrder: (businessId: string, input: WorkOrderInput, idempotencyKey: string) =>
    request<WorkOrder>("POST", `${business(businessId)}/work-orders`, input, { "Idempotency-Key": idempotencyKey }),
  quoteWorkOrder: (businessId: string, orderId: string, lines: WorkOrderLine[], idempotencyKey: string) =>
    request<WorkOrder>("POST", `${business(businessId)}/work-orders/${orderId}/items`, { lines }, { "Idempotency-Key": idempotencyKey }),
  decideWorkOrder: (businessId: string, orderId: string, input: Schemas["WorkOrderDecisionRequest"], idempotencyKey: string) =>
    request<WorkOrder>("POST", `${business(businessId)}/work-orders/${orderId}/approvals`, input, { "Idempotency-Key": idempotencyKey }),
  moveWorkOrder: (businessId: string, orderId: string, input: Schemas["WorkOrderStatusRequest"], idempotencyKey: string) =>
    request<WorkOrder>("POST", `${business(businessId)}/work-orders/${orderId}/status`, input, { "Idempotency-Key": idempotencyKey }),
  chargeWorkOrder: (businessId: string, orderId: string, payment: Schemas["SalePaymentRequest"], idempotencyKey: string) =>
    request<WorkOrder>("POST", `${business(businessId)}/work-orders/${orderId}/charge`, { payment }, { "Idempotency-Key": idempotencyKey }),
  workOrderSettings: (businessId: string) => request<Schemas["WorkOrderSettings"]>("GET", `${business(businessId)}/work-order-settings`),
  changeWorkOrderSettings: (businessId: string, settings: Schemas["WorkOrderSettings"]) =>
    request<void>("PUT", `${business(businessId)}/work-order-settings`, settings),
  commissionSettings: (businessId: string) => request<CommissionSettings>("GET", `${business(businessId)}/commission-settings`),
  changeCommissionSettings: (businessId: string, settings: CommissionSettings) => request<void>("PUT", `${business(businessId)}/commission-settings`, settings),
  commissionRules: (businessId: string, productId: string) => request<CommissionRule[]>("GET", `${business(businessId)}/products/${productId}/commission-rules`),
  changeCommissionRule: (businessId: string, productId: string, input: CommissionRuleInput) =>
    request<void>("PUT", `${business(businessId)}/products/${productId}/commission-rules`, input),
  commissions: (businessId: string, from: string, to: string) =>
    request<CommissionSummary>("GET", `${business(businessId)}/commissions?from=${from}&to=${to}`),
  commissionDetail: (businessId: string, personId: string, from: string, to: string) =>
    request<CommissionDetail>("GET", `${business(businessId)}/commissions/people/${personId}?from=${from}&to=${to}`),
  payCommission: (businessId: string, input: CommissionPaymentInput, idempotencyKey: string) =>
    request<Schemas["CommissionPaymentResult"]>("POST", `${business(businessId)}/commission-payments`, input, { "Idempotency-Key": idempotencyKey }),
  layaways: (businessId: string, branchId: string) => request<LayawayRow[]>("GET", `${business(businessId)}/branches/${branchId}/layaways`),
  layaway: (businessId: string, layawayId: string) => request<Layaway>("GET", `${business(businessId)}/layaways/${layawayId}`),
  createLayaway: (businessId: string, input: LayawayInput, idempotencyKey: string) =>
    request<Layaway>("POST", `${business(businessId)}/layaways`, input, { "Idempotency-Key": idempotencyKey }),
  payLayaway: (businessId: string, layawayId: string, payment: { method: PaymentMethod; amountCents: number }, idempotencyKey: string) =>
    request<Layaway>("POST", `${business(businessId)}/layaways/${layawayId}/payments`, payment, { "Idempotency-Key": idempotencyKey }),
  deliverLayaway: (businessId: string, layawayId: string, idempotencyKey: string) =>
    request<Layaway>("POST", `${business(businessId)}/layaways/${layawayId}/delivery`, undefined, { "Idempotency-Key": idempotencyKey }),
  cancelLayaway: (businessId: string, layawayId: string, input: LayawayCancelInput, idempotencyKey: string) =>
    request<Layaway>("POST", `${business(businessId)}/layaways/${layawayId}/cancellation`, input, { "Idempotency-Key": idempotencyKey }),
  saleShortages: (businessId: string, branchId: string) => request<SaleShortage[]>("GET", `${business(businessId)}/branches/${branchId}/sale-shortages`),
  reviewShortage: (businessId: string, shortageId: string) => request<void>("POST", `${business(businessId)}/sale-shortages/${shortageId}/resolution`),
  customers: (businessId: string, search: string, options: { owing?: boolean; sort?: "NAME" | "DEBT_HIGH"; customerTypeId?: string } = {}) =>
    request<CustomerSummary[]>(
      "GET",
      `${business(businessId)}/customers?search=${encodeURIComponent(search)}${options.owing ? "&owing=true" : ""}${options.sort && options.sort !== "NAME" ? `&sort=${options.sort}` : ""}${options.customerTypeId ? `&customerTypeId=${options.customerTypeId}` : ""}`,
    ),
  /** Kinds of customer with their price; needs the WHOLESALE extra. */
  customerTypes: (businessId: string) => request<CustomerTypeView[]>("GET", `${business(businessId)}/customer-types`),
  createCustomerType: (businessId: string, input: CustomerTypeInput) => request<{ id: string }>("POST", `${business(businessId)}/customer-types`, input),
  updateCustomerType: (businessId: string, typeId: string, input: CustomerTypeInput) => request<void>("PUT", `${business(businessId)}/customer-types/${typeId}`, input),
  deleteCustomerType: (businessId: string, typeId: string) => request<void>("DELETE", `${business(businessId)}/customer-types/${typeId}`),
  /** Price offers that are not receipts; they need the WHOLESALE extra. */
  quotes: (businessId: string, filter: { status?: QuoteStatus; q?: string } = {}) => {
    const query = new URLSearchParams();
    if (filter.status) query.set("status", filter.status);
    if (filter.q) query.set("q", filter.q);
    return request<QuoteSummary[]>("GET", `${business(businessId)}/quotes?${query}`);
  },
  quote: (businessId: string, quoteId: string) => request<QuoteDetail>("GET", `${business(businessId)}/quotes/${quoteId}`),
  createQuote: (businessId: string, input: QuoteInput) => request<QuoteDetail>("POST", `${business(businessId)}/quotes`, input),
  voidQuote: (businessId: string, quoteId: string) => request<QuoteDetail>("POST", `${business(businessId)}/quotes/${quoteId}/void`),
  duplicateQuote: (businessId: string, quoteId: string) => request<QuoteDetail>("POST", `${business(businessId)}/quotes/${quoteId}/duplicate`),
  /** Prices by quantity of every presentation of a product. */
  productTiers: (businessId: string, productId: string) => request<PresentationTiers[]>("GET", `${business(businessId)}/products/${productId}/tiers`),
  saveTiers: (businessId: string, productId: string, presentationId: string, tiers: PriceTier[]) =>
    request<void>("PUT", `${business(businessId)}/products/${productId}/presentations/${presentationId}/tiers`, { tiers }),
  subscription: (businessId: string) => request<SubscriptionNotice | undefined>("GET", `${business(businessId)}/subscription`),
  panelCheck: () => request<{ operator: boolean }>("GET", "/backoffice/me"),
  panelOverview: () => request<PlatformOverview>("GET", "/backoffice/overview"),
  panelBusinesses: (query: string, status: SubscriptionStatus | null) =>
    request<PanelBusiness[]>("GET", `/backoffice/businesses?${new URLSearchParams({ query, ...(status ? { status } : {}) })}`),
  panelBusiness: (businessId: string) => request<PanelBusinessDetail>("GET", `/backoffice/businesses/${businessId}`),
  panelPay: (businessId: string, payment: SubscriptionPaymentRequest) =>
    request<PanelBusinessDetail>("POST", `/backoffice/businesses/${businessId}/payments`, payment),
  panelTerms: (businessId: string, priceCents: number | null, note: string) =>
    request<PanelBusinessDetail>("PUT", `/backoffice/businesses/${businessId}/terms`, { priceCents, note }),
  panelExtra: (businessId: string, extra: string, on: boolean) =>
    request<PanelBusinessDetail>(on ? "PUT" : "DELETE", `/backoffice/businesses/${businessId}/extras/${extra}`),
  panelBranches: (businessId: string, branches: number) => request<PanelBusinessDetail>("PUT", `/backoffice/businesses/${businessId}/branches`, { branches }),
  panelHold: (businessId: string, reason: string) => request<PanelBusinessDetail>("PUT", `/backoffice/businesses/${businessId}/hold`, { reason }),
  panelRelease: (businessId: string) => request<PanelBusinessDetail>("DELETE", `/backoffice/businesses/${businessId}/hold`),
  panelSettings: () => request<PlatformSettings>("GET", "/backoffice/settings"),
  savePanelSettings: (settings: PlatformSettings) => request<PlatformSettings>("PUT", "/backoffice/settings", settings),
  sunatCheck: (businessId: string, fileName: string, contentBase64: string) =>
    request<SunatCheck>("POST", `${business(businessId)}/tax-month/sunat-check`, { fileName, contentBase64 }),
  agenda: (businessId: string, branchId: string, day: string) =>
    request<AgendaDay>("GET", `${business(businessId)}/branches/${branchId}/appointments?day=${day}`),
  freeSlots: (businessId: string, branchId: string, day: string, staffId: string | null, serviceIds: string[]) =>
    request<string[]>(
      "GET",
      `${business(businessId)}/branches/${branchId}/appointments/free?${new URLSearchParams([["day", day], ...(staffId ? [["staffId", staffId]] : []), ...serviceIds.map((id) => ["serviceIds", id])])}`,
    ),
  bookAppointment: (businessId: string, branchId: string, booking: AppointmentRequest, idempotencyKey: string) =>
    request<AppointmentView>("POST", `${business(businessId)}/branches/${branchId}/appointments`, booking, { "Idempotency-Key": idempotencyKey }),
  rescheduleAppointment: (businessId: string, appointmentId: string, staffId: string | null, startsAt: string, version: number) =>
    request<AppointmentView>("PUT", `${business(businessId)}/appointments/${appointmentId}`, { staffId, startsAt, version }),
  appointmentStatus: (businessId: string, appointmentId: string, status: AppointmentStatus, note?: string) =>
    request<AppointmentView>("POST", `${business(businessId)}/appointments/${appointmentId}/status`, { status, note }),
  chargeAppointment: (businessId: string, appointmentId: string, payment: { method: PaymentMethod; walletConfirmed?: boolean }, idempotencyKey: string) =>
    request<AppointmentView>("POST", `${business(businessId)}/appointments/${appointmentId}/charge`, { payment }, { "Idempotency-Key": idempotencyKey }),
  appointmentSettings: (businessId: string) => request<AppointmentSettings>("GET", `${business(businessId)}/appointment-settings`),
  saveAppointmentSettings: (businessId: string, settings: AppointmentSettings) =>
    request<AppointmentSettings>("PUT", `${business(businessId)}/appointment-settings`, settings),
  taxMonth: (businessId: string, month?: string) => request<TaxMonth>("GET", `${business(businessId)}/tax-month${month ? `?month=${month}` : ""}`),
  rucLookup: (businessId: string, ruc: string) => request<Taxpayer>("GET", `${business(businessId)}/ruc/${ruc}`),
  customerRequirements: (businessId: string) => request<CustomerRequirements>("GET", `${business(businessId)}/customer-requirements`),
  changeCustomerRequirements: (businessId: string, requirements: CustomerRequirements) =>
    request<CustomerRequirements>("PUT", `${business(businessId)}/customer-requirements`, requirements),
  customer: (businessId: string, customerId: string) => request<CustomerDetail>("GET", `${business(businessId)}/customers/${customerId}`),
  createCustomer: (businessId: string, input: CustomerInput, idempotencyKey: string) =>
    request<{ id: string }>("POST", `${business(businessId)}/customers`, input, { "Idempotency-Key": idempotencyKey }),
  updateCustomer: (businessId: string, customerId: string, version: number, customer: CustomerInput) =>
    request<void>("PUT", `${business(businessId)}/customers/${customerId}`, { version, customer }),
  customerCredit: (businessId: string, customerId: string) => request<CreditStatement>("GET", `${business(businessId)}/customers/${customerId}/credit`),
  payCustomer: (businessId: string, customerId: string, input: Schemas["PaymentRequest"], idempotencyKey: string) =>
    request<{ movementId: string; balanceCents: number }>("POST", `${business(businessId)}/customers/${customerId}/payments`, input, {
      "Idempotency-Key": idempotencyKey,
    }),
  creditWalletsPending: (businessId: string, branchId: string) =>
    request<CreditWalletPending[]>("GET", `${business(businessId)}/branches/${branchId}/credit-wallet-reviews`),
  reviewCreditWallet: (businessId: string, movementId: string, received: boolean, note?: string) =>
    request<void>("POST", `${business(businessId)}/credit-payments/${movementId}/wallet-review`, { received, note }),
  suppliers: (businessId: string, search: string) =>
    request<SupplierSummary[]>("GET", `${business(businessId)}/suppliers?search=${encodeURIComponent(search)}`),
  supplier: (businessId: string, supplierId: string) => request<SupplierDetail>("GET", `${business(businessId)}/suppliers/${supplierId}`),
  createSupplier: (businessId: string, input: SupplierInput, idempotencyKey: string) =>
    request<{ id: string }>("POST", `${business(businessId)}/suppliers`, input, { "Idempotency-Key": idempotencyKey }),
  updateSupplier: (businessId: string, supplierId: string, version: number, supplier: SupplierInput) =>
    request<void>("PUT", `${business(businessId)}/suppliers/${supplierId}`, { version, supplier }),
  registerPurchase: (businessId: string, input: PurchaseInput, idempotencyKey: string) =>
    request<PurchaseDetail>("POST", `${business(businessId)}/purchases`, input, { "Idempotency-Key": idempotencyKey }),
  purchase: (businessId: string, purchaseId: string) => request<PurchaseDetail>("GET", `${business(businessId)}/purchases/${purchaseId}`),
  branchPurchases: (businessId: string, branchId: string) => request<PurchaseSummary[]>("GET", `${business(businessId)}/branches/${branchId}/purchases`),
  payPurchase: (businessId: string, purchaseId: string, input: Schemas["SupplierPaymentRequest"], idempotencyKey: string) =>
    request<Schemas["SupplierPaymentResult"]>("POST", `${business(businessId)}/purchases/${purchaseId}/payments`, input, { "Idempotency-Key": idempotencyKey }),
  payables: (businessId: string) => request<Payable[]>("GET", `${business(businessId)}/purchase-payables`),
  purchaseSettings: (businessId: string) => request<Schemas["PurchaseSettings"]>("GET", `${business(businessId)}/purchase-settings`),
  changePurchaseSettings: (businessId: string, usesTaxCredit: boolean) => request<void>("PUT", `${business(businessId)}/purchase-settings`, { usesTaxCredit }),
  walletsPending: (businessId: string, branchId: string) =>
    request<WalletPending[]>("GET", `${business(businessId)}/branches/${branchId}/wallet-reviews`),
  reviewWallet: (businessId: string, saleId: string, received: boolean, note?: string) =>
    request<Sale>("POST", `${business(businessId)}/sales/${saleId}/wallet-review`, { received, note }),
  openCashSession: (businessId: string, branchId: string, input: Schemas["OpenSessionRequest"], idempotencyKey: string) =>
    request<Schemas["SessionView"]>("POST", `${business(businessId)}/branches/${branchId}/cash-sessions`, input, { "Idempotency-Key": idempotencyKey }),
};

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : "No pudimos completar la acción.";
}
