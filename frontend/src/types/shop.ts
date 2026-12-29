/**
 * Types for the shop's data. They mirror the Java API's response classes.
 * Money is in whole cents, and dates are ISO strings.
 */

/** A product in the catalog. */
export interface InventoryItem {
  id: string;
  sku: string;
  name: string;
  description: string | null;
  brand: string | null;
  category: string | null;
  imageUrl: string | null;
  priceCents: number;
  stockQuantity: number;
  reviewCount: number;
  /** Null when there are no reviews. */
  averageRating: number | null;
}

/** One line in the cart. */
export interface CartItem {
  id: string;
  inventoryId: string;
  sku: string;
  name: string;
  priceCents: number;
  quantity: number;
}

export interface Cart {
  id: string;
  items: CartItem[];
}

/** Where an order stands. Stock is taken at PENDING_PAYMENT, money moves at PAID. */
export type OrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'PARTIALLY_REFUNDED'
  | 'CANCELLED'
  | 'REFUNDED';

/** One line in an order. */
export interface OrderItem {
  id: string;
  inventoryId: string;
  sku: string;
  name: string;
  quantity: number;
  unitPriceCents: number;
}

/** A placed order. */
export interface Order {
  id: string;
  userId: string;
  status: OrderStatus;
  totalCents: number;
  /** Amount returned so far. */
  refundedCents: number;
  createdAt: string;
  items: OrderItem[];
}

/** PLATFORM accounts belong to the shop. CUSTOMER accounts are user wallets. */
export type AccountKind = 'PLATFORM' | 'CUSTOMER';

/** A platform account or a wallet. */
export interface Account {
  id: string;
  kind: AccountKind;
  /** Set on platform accounts only, such as PLATFORM_CASH. */
  code: string | null;
  name: string;
  /** The wallet's owner. Null on platform accounts. */
  userId: string | null;
  balanceCents: number;
}

/** Why money moved. SEED is the signup credit. */
export type LedgerReason = 'SEED' | 'PAYMENT' | 'REFUND' | 'TOP_UP';

/** One transfer from one account to another. */
export interface LedgerEntry {
  id: string;
  fromAccountId: string;
  toAccountId: string;
  amountCents: number;
  reason: LedgerReason;
  /** Null for signup credit and top-ups. */
  orderId: string | null;
  createdAt: string;
}

/** A product review, rated 1 to 5. */
export interface ProductReview {
  id: string;
  userId: string;
  inventoryId: string;
  rating: number;
  comment: string | null;
  likeCount: number;
  createdAt: string;
}

/** AUTO_APPROVED means the refund was within the limit and needed no staff. */
export type RefundRequestStatus = 'APPROVED' | 'PENDING_APPROVAL' | 'AUTO_APPROVED' | 'REJECTED';

/** A request to return money on an order. */
export interface RefundRequest {
  id: string;
  orderId: string;
  /** The refunded line. Null for a full refund. */
  orderItemId: string | null;
  /** For a full refund, the SKU and name fields list every product in the order. */
  productSku: string | null;
  productName: string | null;
  amountCents: number;
  reason: string;
  status: RefundRequestStatus;
  /** Who filed it. This can be staff or the assistant, not only the customer. */
  requestedByUserId: string;
  requestedByName: string;
  requestedByRole: string;
  /** The customer the assistant filed for. Null when staff filed it. */
  onBehalfOfUserId: string | null;
  /** The decided fields are null while the request is waiting. */
  decidedByUserId: string | null;
  decidedByName: string | null;
  createdAt: string;
  decidedAt: string | null;
  orderStatus: OrderStatus;
  refundedCents: number;
  /** The order's owner. Optional, so the page still works if the API leaves them out. */
  customerUserId?: string;
  customerName?: string;
  customerEmail?: string;
}

/** Every refund rule. These apply to assistant refunds, not to staff refunds. */
export interface RefundPolicy {
  /** Largest refund approved without staff, as a percent of the item value. */
  autoRefundLimitPercent: number;
  refundWindowDays: number;
  allowPartialRefund: boolean;
  /** Largest partial refund, as a percent of the line total. */
  maxPartialPercent: number;
  customerTerms: string;
  /** The next three limits are applied by the Python agent, not the Java API. */
  refundFollowUpLimit: number;
  orderFollowUpLimit: number;
  unresolvedHandoffTurns: number;
  cleanRecordMinReviews: number;
  cleanRecordMinRating: number;
  /** Whether the assistant may file new refunds. */
  agentRefundsEnabled: boolean;
}

/** The rules anyone can read. The auto-refund limit is deliberately left out. */
export interface PublicRefundPolicy {
  refundWindowDays: number;
  allowPartialRefund: boolean;
  maxPartialPercent: number;
  customerTerms: string;
  refundFollowUpLimit: number;
  orderFollowUpLimit: number;
  unresolvedHandoffTurns: number;
}

/** One recorded action. */
export interface AuditLog {
  id: string;
  actorId: string | null;
  actorRole: string | null;
  action: string;
  entityType: string;
  entityId: string | null;
  /** Short free text, usually "key=value" pairs separated by commas. */
  detail: string | null;
  createdAt: string;
}

/** One assistant turn in the admin list. A turn is one message and its reply. */
export interface AgentTurnSummary {
  turnId: string;
  customerId: string;
  sessionId: string;
  turnTime: string;
  createdAt: string;
  customerMessage?: string;
}

/** An assistant turn with everything the agent recorded. */
export interface AgentTurn extends AgentTurnSummary {
  /** JSON text written by the agent. */
  record: string;
}
