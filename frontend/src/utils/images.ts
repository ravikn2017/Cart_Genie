const FALLBACKS: Record<string, string> = {
  MOUSE:
    'https://images.unsplash.com/photo-1527864550417-7fd91fc51a46?auto=format&fit=crop&w=1200&q=80',
  KEYBOARD:
    'https://images.unsplash.com/photo-1511467687858-23d96c32e4ae?auto=format&fit=crop&w=1200&q=80',
  DESK:
    'https://images.unsplash.com/photo-1518455027359-f3f8164ba6bd?auto=format&fit=crop&w=1200&q=80',
};

export function productImage(item: { sku: string; name: string; imageUrl: string | null }): string {
  if (item.imageUrl && !item.imageUrl.includes('placehold.co')) {
    return item.imageUrl;
  }
  return FALLBACKS[item.sku] ?? `https://placehold.co/900x700/1f4a38/f6efe4?text=${encodeURIComponent(item.name)}`;
}
