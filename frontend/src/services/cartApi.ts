import { apiClient } from '@/services/httpClient';
import type { Cart } from '@/types/shop';

export async function fetchCart(): Promise<Cart> {
  const response = await apiClient.get<Cart>('/api/v1/cart');
  return response.data;
}

export async function addCartItem(inventoryId: string, quantity: number): Promise<Cart> {
  const response = await apiClient.post<Cart>('/api/v1/cart/items', { inventoryId, quantity });
  return response.data;
}

export async function updateCartItem(id: string, quantity: number): Promise<Cart> {
  const response = await apiClient.patch<Cart>(`/api/v1/cart/items/${id}`, { quantity });
  return response.data;
}

export async function removeCartItem(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/cart/items/${id}`);
}
