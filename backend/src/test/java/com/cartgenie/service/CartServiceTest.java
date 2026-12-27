package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.dto.AddCartItemRequest;
import com.cartgenie.entity.Cart;
import com.cartgenie.entity.CartItem;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.InsufficientStockException;
import com.cartgenie.repository.CartItemRepository;
import com.cartgenie.repository.CartRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.security.CurrentUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private OrderService orderService;

    @Mock
    private CurrentUser currentUser;

    private CartService cartService;

    @BeforeEach
    void setUp() {
        cartService = new CartService(
                cartRepository,
                cartItemRepository,
                inventoryItemRepository,
                orderService,
                currentUser
        );
    }

    @Test
    void addDoesNotChangeStock() {
        User customer = user();
        InventoryItem item = item(1);
        when(currentUser.requireUser()).thenReturn(customer);
        when(inventoryItemRepository.findById(item.getId())).thenReturn(Optional.of(item));
        when(cartRepository.findByUserId(customer.getId())).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> {
            Cart cart = invocation.getArgument(0);
            cart.setId(UUID.randomUUID());
            return cart;
        });
        when(cartItemRepository.findByCartIdAndInventoryItemId(any(), eq(item.getId()))).thenReturn(Optional.empty());
        when(cartItemRepository.findByCartId(any())).thenReturn(List.of());

        cartService.add(new AddCartItemRequest(item.getId(), 2));

        assertEquals(1, item.getStockQuantity());
        verify(inventoryItemRepository, never()).save(any());
    }

    @Test
    void checkoutLeavesTheCartWhenStockIsGone() {
        User customer = user();
        Cart cart = new Cart();
        cart.setId(UUID.randomUUID());
        cart.setUser(customer);
        InventoryItem item = item(0);
        CartItem line = new CartItem();
        line.setCart(cart);
        line.setInventoryItem(item);
        line.setQuantity(1);
        when(currentUser.requireUser()).thenReturn(customer);
        when(cartRepository.findByUserId(customer.getId())).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of(line));
        when(orderService.place(any())).thenThrow(new InsufficientStockException("MOUSE"));

        assertThrows(InsufficientStockException.class, () -> cartService.checkout());
        verify(cartItemRepository, never()).deleteByCartId(any());
    }

    private InventoryItem item(int stock) {
        InventoryItem item = new InventoryItem();
        item.setId(UUID.randomUUID());
        item.setSku("MOUSE");
        item.setName("Mouse");
        item.setPriceCents(2_500);
        item.setStockQuantity(stock);
        return item;
    }

    private User user() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("ada@example.com");
        user.setName("Ada");
        user.setRole(Role.CUSTOMER);
        return user;
    }
}
