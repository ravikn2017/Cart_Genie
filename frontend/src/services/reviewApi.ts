import { apiClient } from '@/services/httpClient';
import type { ProductReview } from '@/types/shop';

export async function listReviews(inventoryId: string): Promise<ProductReview[]> {
  const response = await apiClient.get<ProductReview[]>(`/api/v1/inventory/${inventoryId}/product-reviews`);
  return response.data;
}

export async function createReview(payload: {
  inventoryId: string;
  rating: number;
  comment?: string;
}): Promise<ProductReview> {
  const response = await apiClient.post<ProductReview>('/api/v1/product-reviews', payload);
  return response.data;
}

export async function likeReview(id: string): Promise<ProductReview> {
  const response = await apiClient.post<ProductReview>(`/api/v1/product-reviews/${id}/likes`);
  return response.data;
}

export async function unlikeReview(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/product-reviews/${id}/likes`);
}

export async function deleteReview(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/product-reviews/${id}`);
}
