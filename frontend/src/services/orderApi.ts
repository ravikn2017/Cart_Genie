import { apiClient } from '@/services/httpClient';
import type { Order } from '@/types/shop';

export async function checkoutCart(): Promise<Order> {
  const response = await apiClient.post<Order>('/api/v1/cart/checkout');
  return response.data;
}

export async function listOrders(): Promise<Order[]> {
  const response = await apiClient.get<Order[]>('/api/v1/orders');
  return response.data;
}

export async function fetchOrder(id: string): Promise<Order> {
  const response = await apiClient.get<Order>(`/api/v1/orders/${id}`);
  return response.data;
}

export async function payOrder(id: string): Promise<Order> {
  const response = await apiClient.post<Order>(`/api/v1/orders/${id}/pay`);
  return response.data;
}

export async function cancelOrder(id: string): Promise<Order> {
  const response = await apiClient.post<Order>(`/api/v1/orders/${id}/cancel`);
  return response.data;
}
