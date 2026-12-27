import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { useAuth } from '@/hooks/useAuth';
import { addCartItem, fetchCart, removeCartItem, updateCartItem } from '@/services/cartApi';
import { getErrorMessage } from '@/services/httpClient';
import type { Cart } from '@/types/shop';

interface CartContextValue {
  cart: Cart | null;
  count: number;
  isLoading: boolean;
  error: string;
  refresh: () => Promise<void>;
  addItem: (inventoryId: string, quantity: number) => Promise<void>;
  updateItem: (itemId: string, quantity: number) => Promise<void>;
  removeItem: (itemId: string) => Promise<void>;
}

const CartContext = createContext<CartContextValue | undefined>(undefined);

export function CartProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuth();
  const [cart, setCart] = useState<Cart | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState('');

  const refresh = useCallback(async () => {
    if (!isAuthenticated) {
      setCart(null);
      setError('');
      return;
    }
    setIsLoading(true);
    try {
      setCart(await fetchCart());
      setError('');
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setIsLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const addItem = useCallback(async (inventoryId: string, quantity: number) => {
    const next = await addCartItem(inventoryId, quantity);
    setCart(next);
  }, []);

  const updateItem = useCallback(async (itemId: string, quantity: number) => {
    const next = await updateCartItem(itemId, quantity);
    setCart(next);
  }, []);

  const removeItem = useCallback(async (itemId: string) => {
    await removeCartItem(itemId);
    setCart(await fetchCart());
  }, []);

  const count = cart?.items.reduce((sum, item) => sum + item.quantity, 0) ?? 0;

  const value = useMemo(
    () => ({ cart, count, isLoading, error, refresh, addItem, updateItem, removeItem }),
    [cart, count, isLoading, error, refresh, addItem, updateItem, removeItem],
  );

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}

export function useCart(): CartContextValue {
  const context = useContext(CartContext);
  if (!context) {
    throw new Error('useCart must be used within a CartProvider');
  }
  return context;
}
