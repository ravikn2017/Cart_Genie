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

@RestController
@RequestMapping("/api/v1/cart")
@Tag(name = "Cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read the caller's cart. Stock is unchanged")
    public CartResponse get() {
        return cartService.get();
    }

    @PostMapping("/items")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Add a product to the caller's cart")
    public CartResponse add(@Valid @RequestBody AddCartItemRequest request) {
        return cartService.add(request);
    }

    @PatchMapping("/items/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Change the quantity of a cart line")
    public CartResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.update(id, request);
    }

    @DeleteMapping("/items/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Remove a line from the caller's cart")
    public ResponseEntity<Void> remove(@PathVariable UUID id) {
        cartService.remove(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/checkout")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Turn the cart into a pending order and clear the cart. No money moves")
    public ResponseEntity<OrderResponse> checkout() {
        return ResponseEntity.status(HttpStatus.CREATED).body(cartService.checkout());
    }
}
