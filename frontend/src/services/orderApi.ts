/** API calls for placing, paying, and cancelling orders. */

import { apiClient } from '@/services/httpClient';
import type { Order } from '@/types/shop';

/** Turns the cart into an unpaid order. This takes the stock but no money. */
export async function checkoutCart(): Promise<Order> {
  const response = await apiClient.post<Order>('/api/v1/cart/checkout');
  return response.data;
}

/** Returns the user's own orders, or every order for staff, newest first. */
export async function listOrders(): Promise<Order[]> {
  const response = await apiClient.get<Order[]>('/api/v1/orders');
  return response.data;
}

/** Returns one order. */
export async function fetchOrder(id: string): Promise<Order> {
  const response = await apiClient.get<Order>(`/api/v1/orders/${id}`);
  return response.data;
}

/** Pays an order from the wallet. Only the customer who placed it can pay. */
export async function payOrder(id: string): Promise<Order> {
  const response = await apiClient.post<Order>(`/api/v1/orders/${id}/pay`);
  return response.data;
}

/** Cancels an unpaid order and returns its stock. */
export async function cancelOrder(id: string): Promise<Order> {
  const response = await apiClient.post<Order>(`/api/v1/orders/${id}/cancel`);
  return response.data;
}
