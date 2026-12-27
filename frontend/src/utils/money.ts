export function formatCents(cents: number): string {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
  }).format(cents / 100);
}

export function dollarsToCents(dollars: string): number | null {
  const value = Number(dollars);
  if (!Number.isFinite(value) || value < 0) {
    return null;
  }
  return Math.round(value * 100);
}

export function formatWhen(value: string): string {
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

export function roleLabel(role: string): string {
  if (role === 'STORE_MANAGER') {
    return 'Store manager';
  }
  if (role === 'ADMIN') {
    return 'Admin';
  }
  if (role === 'CUSTOMER') {
    return 'Customer';
  }
  return role;
}

export function statusLabel(status: string): string {
  return status
    .toLowerCase()
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

export function cartTotalCents(items: { priceCents: number; quantity: number }[]): number {
  return items.reduce((sum, item) => sum + item.priceCents * item.quantity, 0);
}

export function lineTotalCents(item: { unitPriceCents: number; quantity: number }): number {
  return item.unitPriceCents * item.quantity;
}

export function notifyMoneyMoved(): void {
  window.dispatchEvent(new Event('cg-money-moved'));
}
