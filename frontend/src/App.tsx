import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import AssistantDock from '@/components/AssistantDock';
import GuestRoute from '@/components/GuestRoute';
import ProtectedRoute from '@/components/ProtectedRoute';
import RoleRoute from '@/components/RoleRoute';
import ShopLayout from '@/components/ShopLayout';
import { AssistantProvider } from '@/hooks/useAssistant';
import { AuthProvider } from '@/hooks/useAuth';
import { CartProvider } from '@/hooks/useCart';
import AdminPage from '@/pages/Admin/AdminPage';
import AssistantPage from '@/pages/Assistant/AssistantPage';
import WalletPage from '@/pages/Wallet/WalletPage';
import CartPage from '@/pages/Cart/CartPage';
import CatalogPage from '@/pages/Catalog/CatalogPage';
import CheckoutPage from '@/pages/Checkout/CheckoutPage';
import HomePage from '@/pages/Home/HomePage';
import InventoryPage from '@/pages/Inventory/InventoryPage';
import LoginPage from '@/pages/Login/LoginPage';
import OrderDetailPage from '@/pages/Orders/OrderDetailPage';
import OrdersPage from '@/pages/Orders/OrdersPage';
import ProductPage from '@/pages/Product/ProductPage';
import RefundsPage from '@/pages/Refunds/RefundsPage';
import RegisterPage from '@/pages/Register/RegisterPage';
import ReturnsPage from '@/pages/Returns/ReturnsPage';
import TermsPage from '@/pages/Terms/TermsPage';
import AppTheme from '@/theme/AppTheme';

export default function App() {
  return (
    <AppTheme>
      <AuthProvider>
        <CartProvider>
          <AssistantProvider>
            <BrowserRouter>
              <Routes>
                <Route element={<ShopLayout />}>
                  <Route path="/" element={<HomePage />} />
                  <Route path="/returns" element={<ReturnsPage />} />
                  <Route path="/terms" element={<TermsPage />} />

                  <Route element={<ProtectedRoute />}>
                    <Route path="/catalog" element={<CatalogPage />} />
                    <Route path="/catalog/:id" element={<ProductPage />} />
                    <Route path="/cart" element={<CartPage />} />
                    <Route path="/checkout" element={<CheckoutPage />} />
                    <Route path="/orders" element={<OrdersPage />} />
                    <Route path="/orders/:id" element={<OrderDetailPage />} />
                    <Route path="/wallet" element={<WalletPage />} />
                    <Route path="/balance" element={<Navigate to="/wallet" replace />} />
                    <Route element={<RoleRoute roles={['CUSTOMER']} />}>
                      <Route path="/assistant" element={<AssistantPage />} />
                    </Route>

                    <Route element={<RoleRoute roles={['STORE_MANAGER', 'ADMIN']} />}>
                      <Route path="/inventory" element={<InventoryPage />} />
                      <Route path="/refunds" element={<RefundsPage />} />
                    </Route>

                    <Route element={<RoleRoute roles={['ADMIN']} />}>
                      <Route path="/admin" element={<AdminPage />} />
                    </Route>
                  </Route>
                </Route>

                <Route element={<GuestRoute />}>
                  <Route path="/login" element={<LoginPage />} />
                  <Route path="/register" element={<RegisterPage />} />
                </Route>

                <Route path="*" element={<Navigate to="/" replace />} />
              </Routes>
              <AssistantDock />
            </BrowserRouter>
          </AssistantProvider>
        </CartProvider>
      </AuthProvider>
    </AppTheme>
  );
}
