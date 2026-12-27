package com.cartgenie.service;

import com.cartgenie.dto.AddCartItemRequest;
import com.cartgenie.dto.CartItemResponse;
import com.cartgenie.dto.CartResponse;
import com.cartgenie.dto.OrderLineRequest;
import com.cartgenie.dto.OrderResponse;
import com.cartgenie.dto.PlaceOrderRequest;
import com.cartgenie.dto.UpdateCartItemRequest;
import com.cartgenie.entity.Cart;
import com.cartgenie.entity.CartItem;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.CartItemRepository;
import com.cartgenie.repository.CartRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final OrderService orderService;
    private final CurrentUser currentUser;

    public CartService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            InventoryItemRepository inventoryItemRepository,
            OrderService orderService,
            CurrentUser currentUser
    ) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.orderService = orderService;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public CartResponse get() {
        User actor = currentUser.requireUser();
        return cartRepository.findByUserId(actor.getId())
                .map(this::toResponse)
                .orElseGet(() -> new CartResponse(null, List.of()));
    }

    @Transactional
    public CartResponse add(AddCartItemRequest request) {
        User actor = currentUser.requireUser();
        InventoryItem item = inventoryItemRepository.findById(request.inventoryId())
                .orElseThrow(() -> new NotFoundException("Inventory item not found"));
        Cart cart = cartRepository.findByUserId(actor.getId()).orElseGet(() -> newCart(actor));
        CartItem line = cartItemRepository.findByCartIdAndInventoryItemId(cart.getId(), item.getId()).orElse(null);
        if (line == null) {
            line = new CartItem();
            line.setCart(cart);
            line.setInventoryItem(item);
            line.setQuantity(request.quantity());
        } else {
            try {
                line.setQuantity(Math.addExact(line.getQuantity(), request.quantity()));
            } catch (ArithmeticException ex) {
                throw new BadRequestException("Quantity is too large");
            }
        }
        cartItemRepository.save(line);
        return toResponse(cart);
    }

    @Transactional
    public CartResponse update(UUID itemId, UpdateCartItemRequest request) {
        CartItem line = requireOwnItem(itemId);
        line.setQuantity(request.quantity());
        cartItemRepository.save(line);
        return toResponse(line.getCart());
    }

    @Transactional
    public void remove(UUID itemId) {
        cartItemRepository.delete(requireOwnItem(itemId));
    }

    @Transactional
    public OrderResponse checkout() {
        User actor = currentUser.requireUser();
        Cart cart = cartRepository.findByUserId(actor.getId()).orElse(null);
        List<CartItem> items = cart == null ? List.of() : cartItemRepository.findByCartId(cart.getId());
        if (cart == null || items.isEmpty()) {
            throw new BadRequestException("Cart is empty");
        }
        List<OrderLineRequest> lines = items.stream()
                .map(item -> new OrderLineRequest(item.getInventoryItem().getId(), item.getQuantity()))
                .toList();
        OrderResponse order = orderService.place(new PlaceOrderRequest(lines));
        cartItemRepository.deleteByCartId(cart.getId());
        return order;
    }

    private Cart newCart(User actor) {
        Cart cart = new Cart();
        cart.setUser(actor);
        return cartRepository.save(cart);
    }

    private CartItem requireOwnItem(UUID itemId) {
        User actor = currentUser.requireUser();
        CartItem line = cartItemRepository.findById(itemId)
                .orElseThrow(() -> new NotFoundException("Cart item not found"));
        if (!line.getCart().getUser().getId().equals(actor.getId())) {
            throw new NotFoundException("Cart item not found");
        }
        return line;
    }

    private CartResponse toResponse(Cart cart) {
        List<CartItemResponse> items = cartItemRepository.findByCartId(cart.getId()).stream()
                .map(item -> new CartItemResponse(
                        item.getId(),
                        item.getInventoryItem().getId(),
                        item.getInventoryItem().getSku(),
                        item.getInventoryItem().getName(),
                        item.getInventoryItem().getPriceCents(),
                        item.getQuantity()
                ))
                .toList();
        return new CartResponse(cart.getId(), items);
    }
}
