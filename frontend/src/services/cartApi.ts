/** API calls for the signed-in user's cart. Cart changes do not affect stock. */

import { apiClient } from '@/services/httpClient';
import type { Cart } from '@/types/shop';

/** Returns the cart. */
export async function fetchCart(): Promise<Cart> {
  const response = await apiClient.get<Cart>('/api/v1/cart');
  return response.data;
}

/** Adds a product and returns the updated cart. */
export async function addCartItem(inventoryId: string, quantity: number): Promise<Cart> {
  const response = await apiClient.post<Cart>('/api/v1/cart/items', { inventoryId, quantity });
  return response.data;
}

/** Sets the quantity of a cart line and returns the updated cart. */
export async function updateCartItem(id: string, quantity: number): Promise<Cart> {
  const response = await apiClient.patch<Cart>(`/api/v1/cart/items/${id}`, { quantity });
  return response.data;
}

/** Removes a cart line. The API returns nothing, so the caller reloads the cart. */
export async function removeCartItem(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/cart/items/${id}`);
}
