/** API calls for products. Anyone can read them. Only staff can change them. */

import { apiClient } from '@/services/httpClient';
import type { InventoryItem } from '@/types/shop';

/** Details of a new product. */
export interface CreateInventoryPayload {
  sku: string;
  name: string;
  description?: string;
  brand?: string;
  category?: string;
  imageUrl?: string;
  priceCents: number;
  stockQuantity: number;
}

/** Changes to a product. Fields left out stay as they are. The SKU cannot change. */
export interface UpdateInventoryPayload {
  name?: string;
  description?: string;
  brand?: string;
  category?: string;
  imageUrl?: string;
  priceCents?: number;
  stockQuantity?: number;
}

/** Returns the whole catalog. */
export async function listInventory(): Promise<InventoryItem[]> {
  const response = await apiClient.get<InventoryItem[]>('/api/v1/inventory');
  return response.data;
}

/** Returns one slice of the catalog. */
export async function listInventoryPage(offset: number, limit: number): Promise<InventoryItem[]> {
  const response = await apiClient.get<InventoryItem[]>('/api/v1/inventory', {
    params: { offset, limit },
  });
  return response.data;
}

/** Creates a product. Staff only. */
export async function createInventory(payload: CreateInventoryPayload): Promise<InventoryItem> {
  const response = await apiClient.post<InventoryItem>('/api/v1/inventory', payload);
  return response.data;
}

/** Updates a product. Staff only. */
export async function updateInventory(id: string, payload: UpdateInventoryPayload): Promise<InventoryItem> {
  const response = await apiClient.patch<InventoryItem>(`/api/v1/inventory/${id}`, payload);
  return response.data;
}
