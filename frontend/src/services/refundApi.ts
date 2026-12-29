import { apiClient } from '@/services/httpClient';
import type { PublicRefundPolicy, RefundPolicy, RefundRequest } from '@/types/shop';

export async function listRefundRequests(): Promise<RefundRequest[]> {
  const response = await apiClient.get<RefundRequest[]>('/api/v1/refund-requests');
  return response.data;
}

export async function fileRefund(
  orderId: string,
  payload: { reason: string; orderItemId?: string; amountCents?: number },
): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/orders/${orderId}/refund-requests`, payload);
  return response.data;
}

export async function approveRefund(id: string): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/refund-requests/${id}/approve`);
  return response.data;
}

export async function rejectRefund(id: string): Promise<RefundRequest> {
  const response = await apiClient.post<RefundRequest>(`/api/v1/refund-requests/${id}/reject`);
  return response.data;
}

export async function fetchRefundPolicy(): Promise<RefundPolicy> {
  const response = await apiClient.get<RefundPolicy>('/api/v1/refund-policy');
  return response.data;
}

export async function fetchRefundTerms(): Promise<PublicRefundPolicy> {
  const response = await apiClient.get<PublicRefundPolicy>('/api/v1/refund-terms');
  return response.data;
}

export async function updateRefundPolicy(policy: Omit<RefundPolicy, 'agentRefundsEnabled'>): Promise<RefundPolicy> {
  const response = await apiClient.patch<RefundPolicy>('/api/v1/refund-policy', policy);
  return response.data;
}

export async function setAgentRefunds(enabled: boolean, reason: string): Promise<RefundPolicy> {
  const response = await apiClient.put<RefundPolicy>('/api/v1/refund-policy/agent-refunds', { enabled, reason });
  return response.data;
}
