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
  averageRating: number | null;
}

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

export type OrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'PARTIALLY_REFUNDED'
  | 'CANCELLED'
  | 'REFUNDED';

export interface OrderItem {
  id: string;
  inventoryId: string;
  sku: string;
  name: string;
  quantity: number;
  unitPriceCents: number;
}

export interface Order {
  id: string;
  userId: string;
  status: OrderStatus;
  totalCents: number;
  refundedCents: number;
  createdAt: string;
  items: OrderItem[];
}

export type AccountKind = 'PLATFORM' | 'CUSTOMER';

export interface Account {
  id: string;
  kind: AccountKind;
  code: string | null;
  name: string;
  userId: string | null;
  balanceCents: number;
}

export type LedgerReason = 'SEED' | 'PAYMENT' | 'REFUND' | 'TOP_UP';

export interface LedgerEntry {
  id: string;
  fromAccountId: string;
  toAccountId: string;
  amountCents: number;
  reason: LedgerReason;
  orderId: string | null;
  createdAt: string;
}

export interface ProductReview {
  id: string;
  userId: string;
  inventoryId: string;
  rating: number;
  comment: string | null;
  likeCount: number;
  createdAt: string;
}

export type RefundRequestStatus = 'APPROVED' | 'PENDING_APPROVAL' | 'AUTO_APPROVED' | 'REJECTED';

export interface RefundRequest {
  id: string;
  orderId: string;
  orderItemId: string | null;
  productSku: string | null;
  productName: string | null;
  amountCents: number;
  reason: string;
  status: RefundRequestStatus;
  requestedByUserId: string;
  requestedByName: string;
  requestedByRole: string;
  onBehalfOfUserId: string | null;
  decidedByUserId: string | null;
  decidedByName: string | null;
  createdAt: string;
  decidedAt: string | null;
  orderStatus: OrderStatus;
  refundedCents: number;
  customerUserId?: string;
  customerName?: string;
  customerEmail?: string;
}

export interface RefundPolicy {
  autoRefundLimitPercent: number;
  refundWindowDays: number;
  allowPartialRefund: boolean;
  maxPartialPercent: number;
  customerTerms: string;
  refundFollowUpLimit: number;
  orderFollowUpLimit: number;
  unresolvedHandoffTurns: number;
  agentRefundsEnabled: boolean;
}

export interface PublicRefundPolicy {
  refundWindowDays: number;
  allowPartialRefund: boolean;
  maxPartialPercent: number;
  customerTerms: string;
  refundFollowUpLimit: number;
  orderFollowUpLimit: number;
  unresolvedHandoffTurns: number;
}

export interface AuditLog {
  id: string;
  actorId: string | null;
  actorRole: string | null;
  action: string;
  entityType: string;
  entityId: string | null;
  detail: string | null;
  createdAt: string;
}

export interface AgentTurnSummary {
  turnId: string;
  customerId: string;
  sessionId: string;
  turnTime: string;
  createdAt: string;
  customerMessage?: string;
}

export interface AgentTurn extends AgentTurnSummary {
  record: string;
}
