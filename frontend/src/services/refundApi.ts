/** API calls for refund requests and the refund rules. */

import { apiClient } from '@/services/httpClient';
import type { PublicRefundPolicy, RefundPolicy, RefundRequest } from '@/types/shop';

/** Returns every refund request. Staff only. */
export async function listRefundRequests(): Promise<RefundRequest[]> {
  const response = await apiClient.get<RefundRequest[]>('/api/v1/refund-requests');
  return response.data;
}

/**
 * Files a refund. When staff file it, it is approved and the money moves in this
 * same call.
 *
 * @param payload the reason, plus a line and amount for a partial refund. Leave
 *     those two out to refund the whole order
 */
export async function fileRefund(
  orderId: string,
  payload: { reason: string; orderItemId?: string; amountCents?: number },
): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/orders/${orderId}/refund-requests`, payload);
  return response.data;
}

/** Approves a waiting request and returns the money. Staff only. */
export async function approveRefund(id: string): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/refund-requests/${id}/approve`);
  return response.data;
}

/** Rejects a waiting request. No money moves. Staff only. */
export async function rejectRefund(id: string): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/refund-requests/${id}/reject`);
  return response.data;
}

/** Returns every refund rule, including the auto-refund limit. Staff only. */
export async function fetchRefundPolicy(): Promise<RefundPolicy> {
  const response = await apiClient.get<RefundPolicy>('/api/v1/refund-policy');
  return response.data;
}

/** Returns the public refund terms, which leave out the auto-refund limit. */
export async function fetchRefundTerms(): Promise<PublicRefundPolicy> {
  const response = await apiClient.get<PublicRefundPolicy>('/api/v1/refund-terms');
  return response.data;
}

/** Changes the refund rules. Admin only. The on/off switch has its own call below. */
export async function updateRefundPolicy(policy: Omit<RefundPolicy, 'agentRefundsEnabled'>): Promise<RefundPolicy> {
  const response = await apiClient.patch<RefundPolicy>('/api/v1/refund-policy', policy);
  return response.data;
}

/** Turns assistant refunds on or off. Admin only, and a reason is required. */
export async function setAgentRefunds(enabled: boolean, reason: string): Promise<RefundPolicy> {
  const response = await apiClient.put<RefundPolicy>('/api/v1/refund-policy/agent-refunds', { enabled, reason });
  return response.data;
}
