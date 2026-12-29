/** API calls for product reviews and likes. */

import { apiClient } from '@/services/httpClient';
import type { ProductReview } from '@/types/shop';

/** Returns a product's reviews, newest first. */
export async function listReviews(inventoryId: string): Promise<ProductReview[]> {
  const response = await apiClient.get<ProductReview[]>(`/api/v1/inventory/${inventoryId}/product-reviews`);
  return response.data;
}

/** Adds a review. Each user can review a product once. */
export async function createReview(payload: {
  inventoryId: string;
  rating: number;
  comment?: string;
}): Promise<ProductReview> {
  const response = await apiClient.post<ProductReview>('/api/v1/product-reviews', payload);
  return response.data;
}

/** Likes a review and returns it with the new like count. */
export async function likeReview(id: string): Promise<ProductReview> {
  const response = await apiClient.post<ProductReview>(`/api/v1/product-reviews/${id}/likes`);
  return response.data;
}

/** Removes the user's like. */
export async function unlikeReview(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/product-reviews/${id}/likes`);
}

/** Deletes a review. Admin only. */
export async function deleteReview(id: string): Promise<void> {
  await apiClient.delete(`/api/v1/product-reviews/${id}`);
}
