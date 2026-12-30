import type { Role } from '@/types/auth';
import { formatCents } from '@/utils/money';

export interface AssistantProduct {
  name: string;
  sku: string;
  priceCents: number;
  stockQuantity: number;
}

export function assistantReply(
  raw: string,
  ctx: { name?: string; role?: Role; products: AssistantProduct[] },
): string {
  const text = raw.trim().toLowerCase();
  const who = ctx.name ? ctx.name.split(' ')[0] : 'there';

  if (!text) {
    return 'Ask me about a product, the cart, paying, or a refund.';
  }

  if (/^(hi|hello|hey)\b/.test(text)) {
    return `Hello ${who}. I can explain the catalog, cart, pay, and refunds. I will not place an order or move money — the shop agent is not connected.`;
  }

  if (text.includes('refund')) {
    return 'A refund needs a reason of at least 20 characters. Customers cannot file one. A store manager or admin files it, and for staff the money moves in that same call. A full refund returns the goods and the stock. A partial refund sends money back for one line and the customer keeps the item. This preview cannot file that request.';
  }

  if (text.includes('balance') || text.includes('wallet') || text.includes('money')) {
    return 'A new customer starts with $500.00 from the opening float. Pay moves that balance to platform cash. A refund moves it back. Open Wallet to read the ledger. I cannot transfer anything.';
  }

  if (text.includes('pay') || text.includes('checkout') || text.includes('cart')) {
    return 'The cart does not change stock. Checkout creates an order that is waiting for payment, then clears the cart. Pay is the next step, and only the customer who placed the order can pay or cancel it. Cancel works only before payment.';
  }

  if (text.includes('review') || text.includes('rating') || text.includes('star')) {
    return 'Reviews are public. A signed-in shopper can leave one review per product and mark reviews as useful. An admin can delete a review.';
  }

  if (text.includes('dark') || text.includes('light') || text.includes('theme')) {
    return 'The sun and moon control in the header switches the shop between day and night. Your choice stays on this browser.';
  }

  if (text.includes('admin') || text.includes('manager') || text.includes('role')) {
    if (ctx.role === 'ADMIN') {
      return 'You are signed in as an admin. Inventory and refunds are open to you. Admin also lists people, every balance, the audit log, and the auto-refund limit as a percent of the item value. That limit starts at zero and staff refunds do not use it.';
    }
    if (ctx.role === 'STORE_MANAGER') {
      return 'You are signed in as a store manager. You can edit inventory and file refunds. Whole-shop balances, the audit log, and role changes stay with an admin.';
    }
    return 'Customers shop their own cart, orders, and balance. Store managers edit inventory and file refunds. Admins also see every balance, the audit log, and roles.';
  }

  const mentioned = ctx.products.filter(
    (product) => text.includes(product.name.toLowerCase()) || text.includes(product.sku.toLowerCase()),
  );
  if (mentioned.length > 0) {
    return mentioned
      .map((product) => {
        const stock = product.stockQuantity === 0 ? 'out of stock' : `${product.stockQuantity} in stock`;
        return `${product.name} is ${formatCents(product.priceCents)}, ${stock}.`;
      })
      .join(' ');
  }

  if (
    text.includes('stock')
    || text.includes('catalog')
    || text.includes('product')
    || text.includes('sell')
    || text.includes('desk')
    || text.includes('shop')
  ) {
    if (ctx.products.length === 0) {
      return 'I could not read the catalog just now. Open Shop and try again in a moment.';
    }
    const lines = ctx.products
      .map((product) => `${product.name} at ${formatCents(product.priceCents)}`)
      .join(', ');
    return `On the shelf: ${lines}. Ask me about one by name, or open it in the shop.`;
  }

  return `I can talk about the catalog, cart, pay, balance, reviews, and refunds, ${who}. I will not spend money or call the agent.`;
}
