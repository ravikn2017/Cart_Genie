package com.cartgenie.controller;

import com.cartgenie.dto.OrderResponse;
import com.cartgenie.dto.PlaceOrderRequest;
import com.cartgenie.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for placing, reading, paying and cancelling orders. Refunds are in
 * {@link RefundRequestController}.
 */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * Places an unpaid order straight from the request, without the cart.
     *
     * @param request lines to order
     * @return the new order, with status 201
     * @throws com.cartgenie.exception.BadRequestException if a product is repeated, or the total is
     *     zero or too large
     * @throws com.cartgenie.exception.NotFoundException if a product does not exist
     * @throws com.cartgenie.exception.InsufficientStockException if a product does not have enough
     *     stock
     */
    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Place a pending order from the request body. Stock drops. No money moves")
    public ResponseEntity<OrderResponse> place(@Valid @RequestBody PlaceOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.place(request));
    }

    /**
     * Returns the caller's orders, or every order for staff.
     *
     * @return the orders, newest first
     */
    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "List the caller's orders. Staff see every order")
    public List<OrderResponse> list() {
        return orderService.list();
    }

    /**
     * Returns one order.
     *
     * @param id order id
     * @return the order
     * @throws com.cartgenie.exception.NotFoundException if the order does not exist or belongs to
     *     another customer
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read one order. Another customer gets 404")
    public OrderResponse get(@PathVariable UUID id) {
        return orderService.get(id);
    }

    /**
     * Pays an order from the caller's wallet.
     *
     * @param id order id
     * @return the paid order
     * @throws com.cartgenie.exception.NotFoundException if the order does not exist or belongs to
     *     another customer
     * @throws com.cartgenie.exception.ForbiddenException if staff try to pay someone else's order
     * @throws com.cartgenie.exception.InvalidOrderStateException if the order is not awaiting
     *     payment
     * @throws com.cartgenie.exception.InsufficientBalanceException if the wallet does not hold
     *     enough
     */
    @PostMapping("/{id}/pay")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Pay a pending order from the customer's account. Staff cannot pay someone else's order")
    public OrderResponse pay(@PathVariable UUID id) {
        return orderService.pay(id);
    }

    /**
     * Cancels an unpaid order and returns its stock.
     *
     * @param id order id
     * @return the cancelled order
     * @throws com.cartgenie.exception.NotFoundException if the order does not exist or belongs to
     *     another customer
     * @throws com.cartgenie.exception.ForbiddenException if staff try to cancel someone else's
     *     order
     * @throws com.cartgenie.exception.InvalidOrderStateException if the order is not awaiting
     *     payment
     */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Cancel an unpaid order and restore stock. No money moves")
    public OrderResponse cancel(@PathVariable UUID id) {
        return orderService.cancel(id);
    }
}
