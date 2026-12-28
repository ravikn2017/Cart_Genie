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

/** Manages the caller's cart and turns it into an order. A cart does not reserve stock. */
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

    /**
     * Returns the caller's cart. Reading does not create one.
     *
     * @return the cart, or an empty response with a null id when there is none
     */
    @Transactional(readOnly = true)
    public CartResponse get() {
        User actor = currentUser.requireUser();
        return cartRepository.findByUserId(actor.getId())
                .map(this::toResponse)
                .orElseGet(() -> new CartResponse(null, List.of()));
    }

    /**
     * Adds a product to the cart, and creates the cart on first use. If the product is already
     * there, the quantities are added together. Stock is not checked until checkout.
     *
     * @param request product and quantity
     * @return the updated cart
     * @throws NotFoundException if the product does not exist
     * @throws BadRequestException if the combined quantity is too large
     */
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

    /**
     * Replaces the quantity of a cart line.
     *
     * @param itemId cart line id
     * @param request new quantity
     * @return the updated cart
     * @throws NotFoundException if the line does not exist or is in another user's cart
     */
    @Transactional
    public CartResponse update(UUID itemId, UpdateCartItemRequest request) {
        CartItem line = requireOwnItem(itemId);
        line.setQuantity(request.quantity());
        cartItemRepository.save(line);
        return toResponse(line.getCart());
    }

    /**
     * Removes a line from the cart.
     *
     * @param itemId cart line id
     * @throws NotFoundException if the line does not exist or is in another user's cart
     */
    @Transactional
    public void remove(UUID itemId) {
        cartItemRepository.delete(requireOwnItem(itemId));
    }

    /**
     * Places an unpaid order from the cart, then empties the cart. Both happen in one transaction,
     * so the cart is kept if the order fails.
     *
     * @return the new order, awaiting payment
     * @throws BadRequestException if the cart is empty, or the total is zero or too large
     * @throws com.cartgenie.exception.InsufficientStockException if a product does not have enough
     *     stock
     */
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
        // Same answer as a missing line, so other users' cart lines are not revealed.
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
