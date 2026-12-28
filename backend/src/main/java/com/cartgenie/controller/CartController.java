package com.cartgenie.controller;

import com.cartgenie.dto.AddCartItemRequest;
import com.cartgenie.dto.CartResponse;
import com.cartgenie.dto.OrderResponse;
import com.cartgenie.dto.UpdateCartItemRequest;
import com.cartgenie.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for the caller's cart and checkout. */
@RestController
@RequestMapping("/api/v1/cart")
@Tag(name = "Cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    /**
     * Returns the caller's cart.
     *
     * @return the cart, which may be empty
     */
    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read the caller's cart. Stock is unchanged")
    public CartResponse get() {
        return cartService.get();
    }

    /**
     * Adds a product to the cart.
     *
     * @param request product and quantity
     * @return the updated cart
     * @throws com.cartgenie.exception.NotFoundException if the product does not exist
     * @throws com.cartgenie.exception.BadRequestException if the combined quantity is too large
     */
    @PostMapping("/items")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Add a product to the caller's cart")
    public CartResponse add(@Valid @RequestBody AddCartItemRequest request) {
        return cartService.add(request);
    }

    /**
     * Replaces the quantity of a cart line.
     *
     * @param id cart line id
     * @param request new quantity
     * @return the updated cart
     * @throws com.cartgenie.exception.NotFoundException if the line is not in the caller's cart
     */
    @PatchMapping("/items/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Change the quantity of a cart line")
    public CartResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.update(id, request);
    }

    /**
     * Removes a line from the cart.
     *
     * @param id cart line id
     * @return an empty response with status 204
     * @throws com.cartgenie.exception.NotFoundException if the line is not in the caller's cart
     */
    @DeleteMapping("/items/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Remove a line from the caller's cart")
    public ResponseEntity<Void> remove(@PathVariable UUID id) {
        cartService.remove(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Turns the cart into an unpaid order and empties the cart.
     *
     * @return the new order, with status 201
     * @throws com.cartgenie.exception.BadRequestException if the cart is empty, or the total is
     *     zero or too large
     * @throws com.cartgenie.exception.InsufficientStockException if a product does not have enough
     *     stock
     */
    @PostMapping("/checkout")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Turn the cart into a pending order and clear the cart. No money moves")
    public ResponseEntity<OrderResponse> checkout() {
        return ResponseEntity.status(HttpStatus.CREATED).body(cartService.checkout());
    }
}
