package com.cartgenie.service;

import com.cartgenie.config.ShopDefaults;
import com.cartgenie.dto.OrderLineRequest;
import com.cartgenie.dto.OrderResponse;
import com.cartgenie.dto.PlaceOrderRequest;
import com.cartgenie.entity.Account;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.Order;
import com.cartgenie.entity.OrderItem;
import com.cartgenie.entity.OrderStatus;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.InsufficientStockException;
import com.cartgenie.exception.InvalidOrderStateException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.OrderItemRepository;
import com.cartgenie.repository.OrderRepository;
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.Roles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public OrderService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            InventoryItemRepository inventoryItemRepository,
            AccountRepository accountRepository,
            LedgerService ledgerService,
            AuditService auditService,
            CurrentUser currentUser
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> list() {
        User actor = currentUser.requireUser();
        List<Order> orders = Roles.isStaff(actingRole())
                ? orderRepository.findAllByOrderByCreatedAtDesc()
                : orderRepository.findByUserIdOrderByCreatedAtDesc(actor.getId());
        return orders.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID orderId) {
        User actor = currentUser.requireUser();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        if (!Roles.isStaff(actingRole()) && !order.getUser().getId().equals(actor.getId())) {
            throw new NotFoundException("Order not found");
        }
        return toResponse(order);
    }

    @Transactional
    public OrderResponse place(PlaceOrderRequest request) {
        User actor = currentUser.requireUser();
        Set<UUID> seen = new HashSet<>();
        for (OrderLineRequest line : request.items()) {
            if (!seen.add(line.inventoryId())) {
                throw new BadRequestException("Duplicate inventory item in order");
            }
        }

        List<UUID> lockedIds = request.items().stream()
                .map(OrderLineRequest::inventoryId)
                .sorted()
                .toList();
        Map<UUID, InventoryItem> locked = new HashMap<>();
        for (UUID id : lockedIds) {
            InventoryItem item = inventoryItemRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NotFoundException("Inventory item not found"));
            locked.put(id, item);
        }

        long total = 0;
        List<OrderLineRequest> lines = request.items();
        try {
            for (OrderLineRequest line : lines) {
                InventoryItem item = locked.get(line.inventoryId());
                if (item.getStockQuantity() < line.quantity()) {
                    throw new InsufficientStockException(item.getSku());
                }
                total = Math.addExact(total, Math.multiplyExact(item.getPriceCents(), line.quantity()));
            }
        } catch (ArithmeticException ex) {
            throw new BadRequestException("Order total is too large");
        }
        if (total <= 0) {
            throw new BadRequestException("Order total must be greater than zero");
        }

        for (OrderLineRequest line : lines) {
            InventoryItem item = locked.get(line.inventoryId());
            item.setStockQuantity(item.getStockQuantity() - line.quantity());
            inventoryItemRepository.save(item);
        }

        Order order = new Order();
        order.setUser(actor);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalCents(total);
        order = orderRepository.save(order);

        List<OrderItem> savedLines = new ArrayList<>();
        for (OrderLineRequest line : lines) {
            InventoryItem item = locked.get(line.inventoryId());
            OrderItem orderItem = new OrderItem();
            orderItem.setOrder(order);
            orderItem.setInventoryItem(item);
            orderItem.setQuantity(line.quantity());
            orderItem.setUnitPriceCents(item.getPriceCents());
            savedLines.add(orderItemRepository.save(orderItem));
        }

        auditService.record(actor, actingRole(), AuditService.ORDER_PLACED, "ORDER", order.getId(), "totalCents=" + total);
        return OrderResponse.from(order, savedLines);
    }

    @Transactional
    public OrderResponse pay(UUID orderId) {
        User actor = currentUser.requireUser();
        Order order = lockOrder(orderId);
        requireOwner(order, actor);
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new InvalidOrderStateException("Order is not awaiting payment");
        }

        Account customer = accountRepository.findByUserId(order.getUser().getId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account cash = platformCash();
        ledgerService.transfer(customer.getId(), cash.getId(), order.getTotalCents(), LedgerReason.PAYMENT, order);

        order.setStatus(OrderStatus.PAID);
        orderRepository.save(order);
        auditService.record(actor, actingRole(), AuditService.PAYMENT, "ORDER", order.getId(), "totalCents=" + order.getTotalCents());
        return toResponse(order);
    }

    @Transactional
    public OrderResponse cancel(UUID orderId) {
        User actor = currentUser.requireUser();
        Order order = lockOrder(orderId);
        requireOwner(order, actor);
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new InvalidOrderStateException("Only unpaid orders can be cancelled");
        }

        restoreStock(order);
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
        auditService.record(actor, actingRole(), AuditService.CANCEL, "ORDER", order.getId(), "stock restored");
        return toResponse(order);
    }

    private Account platformCash() {
        return accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)
                .orElseThrow(() -> new IllegalStateException("Platform account PLATFORM_CASH is not seeded"));
    }

    private Order lockOrder(UUID orderId) {
        return orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
    }

    private void requireOwner(Order order, User actor) {
        if (order.getUser().getId().equals(actor.getId())) {
            return;
        }
        if (Roles.isStaff(actingRole())) {
            throw new ForbiddenException("Only the customer who placed the order can pay or cancel it");
        }
        throw new NotFoundException("Order not found");
    }

    private Role actingRole() {
        return currentUser.requireDetails().getRole();
    }

    private void restoreStock(Order order) {
        List<OrderItem> lines = orderItemRepository.findByOrderId(order.getId());
        List<UUID> ids = lines.stream()
                .map(line -> line.getInventoryItem().getId())
                .sorted()
                .distinct()
                .toList();
        Map<UUID, InventoryItem> locked = new HashMap<>();
        for (UUID id : ids) {
            InventoryItem item = inventoryItemRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new NotFoundException("Inventory item not found"));
            locked.put(id, item);
        }
        for (OrderItem line : lines) {
            InventoryItem item = locked.get(line.getInventoryItem().getId());
            item.setStockQuantity(Math.addExact(item.getStockQuantity(), line.getQuantity()));
            inventoryItemRepository.save(item);
        }
    }

    private OrderResponse toResponse(Order order) {
        return OrderResponse.from(order, orderItemRepository.findByOrderId(order.getId()));
    }
}
