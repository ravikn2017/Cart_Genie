package com.cartgenie.service;

import com.cartgenie.config.ShopDefaults;
import com.cartgenie.dto.CreateRefundRequest;
import com.cartgenie.dto.RefundRequestResponse;
import com.cartgenie.entity.Account;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.Order;
import com.cartgenie.entity.OrderItem;
import com.cartgenie.entity.OrderStatus;
import com.cartgenie.entity.RefundRequest;
import com.cartgenie.entity.RefundRequestStatus;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.InvalidOrderStateException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.OrderItemRepository;
import com.cartgenie.repository.OrderRepository;
import com.cartgenie.repository.RefundRequestRepository;
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.Roles;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundRequestService {

    private static final int MIN_REASON_LENGTH = 20;
    private static final int MAX_REASON_LENGTH = 2000;

    private final RefundRequestRepository refundRequestRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final RefundPolicyService refundPolicyService;
    private final CurrentUser currentUser;

    public RefundRequestService(
            RefundRequestRepository refundRequestRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            InventoryItemRepository inventoryItemRepository,
            AccountRepository accountRepository,
            LedgerService ledgerService,
            AuditService auditService,
            RefundPolicyService refundPolicyService,
            CurrentUser currentUser
    ) {
        this.refundRequestRepository = refundRequestRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.refundPolicyService = refundPolicyService;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<RefundRequestResponse> list() {
        requireStaff();
        return refundRequestRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public RefundRequestResponse file(UUID orderId, CreateRefundRequest request) {
        if (actingRole() == Role.AGENT) {
            return fileForAgent(orderId, request);
        }
        User actor = requireStaff();
        Role role = actingRole();
        String reason = requireReason(request);
        boolean partial = isPartial(request);
        Order order = lockOrder(orderId);
        if (order.getStatus() != OrderStatus.PAID) {
            throw new InvalidOrderStateException("Only paid orders can be refunded");
        }

        OrderItem line = null;
        long amount;
        if (partial) {
            line = orderItemRepository.findByIdAndOrderId(request.orderItemId(), order.getId())
                    .orElseThrow(() -> new NotFoundException("Order item not found"));
            amount = request.amountCents();
            assertLineAmount(line, amount);
        } else {
            amount = order.getTotalCents();
        }
        if (amount <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }

        Instant now = Instant.now();
        RefundRequest row = new RefundRequest();
        row.setOrder(order);
        row.setOrderItem(line);
        row.setAmountCents(amount);
        row.setReason(reason);
        row.setStatus(RefundRequestStatus.APPROVED);
        row.setRequestedBy(actor);
        row.setRequestedByRole(role);
        row.setDecidedBy(actor);
        row.setCreatedAt(now);
        row.setDecidedAt(now);
        row = refundRequestRepository.save(row);

        applyRefund(order, line, amount);
        auditService.record(
                actor,
                role,
                AuditService.REFUND_APPROVED,
                "REFUND_REQUEST",
                row.getId(),
                "orderId=" + order.getId() + ", amountCents=" + amount
        );
        return toResponse(row);
    }

    private RefundRequestResponse fileForAgent(UUID orderId, CreateRefundRequest request) {
        User customer = currentUser.requireUser();
        if (actingRole() != Role.AGENT) {
            throw new ForbiddenException("Agent role required");
        }
        String reason = requireReason(request);
        boolean partial = isPartial(request);
        Order order = lockOrder(orderId);
        if (!order.getUser().getId().equals(customer.getId())) {
            throw new NotFoundException("Order not found");
        }
        if (order.getStatus() == OrderStatus.REFUNDED || order.getStatus() == OrderStatus.PARTIALLY_REFUNDED) {
            throw new InvalidOrderStateException("This order already has a refund");
        }
        if (order.getStatus() != OrderStatus.PAID) {
            throw new InvalidOrderStateException("Only paid orders can be refunded");
        }
        if (refundRequestRepository.existsByOrder_IdAndStatus(order.getId(), RefundRequestStatus.PENDING_APPROVAL)) {
            throw new InvalidOrderStateException("This order already has a refund request waiting");
        }

        OrderItem line = null;
        long amount;
        long itemValue;
        if (partial) {
            line = orderItemRepository.findByIdAndOrderId(request.orderItemId(), order.getId())
                    .orElseThrow(() -> new NotFoundException("Order item not found"));
            amount = request.amountCents();
            assertLineAmount(line, amount);
            try {
                itemValue = Math.multiplyExact(line.getUnitPriceCents(), line.getQuantity());
            } catch (ArithmeticException ex) {
                throw new BadRequestException("Line total is too large");
            }
        } else {
            amount = order.getTotalCents();
            itemValue = order.getTotalCents();
        }
        if (amount <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }

        refundPolicyService.assertAgentRefundAllowed(order.getCreatedAt(), partial, itemValue, amount);
        boolean autoApproved = refundPolicyService.withinAutoRefundLimit(itemValue, amount);
        int limitPercent = refundPolicyService.currentAutoRefundLimitPercent();

        Instant now = Instant.now();
        RefundRequest row = new RefundRequest();
        row.setOrder(order);
        row.setOrderItem(line);
        row.setAmountCents(amount);
        row.setReason(reason);
        row.setRequestedBy(customer);
        row.setRequestedByRole(Role.AGENT);
        row.setOnBehalfOf(customer);
        row.setCreatedAt(now);
        if (autoApproved) {
            row.setStatus(RefundRequestStatus.AUTO_APPROVED);
            row.setDecidedAt(now);
            row = refundRequestRepository.save(row);
            applyRefund(order, line, amount);
            auditService.record(
                    customer,
                    Role.AGENT,
                    AuditService.REFUND_AUTO_APPROVED,
                    "REFUND_REQUEST",
                    row.getId(),
                    "orderId=" + order.getId() + ", amountCents=" + amount + ", autoRefundLimitPercent=" + limitPercent
            );
        } else {
            row.setStatus(RefundRequestStatus.PENDING_APPROVAL);
            row = refundRequestRepository.save(row);
            auditService.record(
                    customer,
                    Role.AGENT,
                    AuditService.REFUND_REQUESTED,
                    "REFUND_REQUEST",
                    row.getId(),
                    "orderId=" + order.getId() + ", amountCents=" + amount + ", autoRefundLimitPercent=" + limitPercent
            );
        }
        return toResponse(row);
    }

    @Transactional
    public RefundRequestResponse approve(UUID requestId) {
        User actor = requireStaff();
        Role role = actingRole();
        RefundRequest row = lockPending(requestId);
        Order order = lockOrder(row.getOrder().getId());
        if (order.getStatus() != OrderStatus.PAID) {
            throw new InvalidOrderStateException("Only paid orders can be refunded");
        }
        OrderItem line = resolveLine(order, row.getOrderItem());
        long amount = row.getAmountCents();
        if (line == null) {
            if (amount != order.getTotalCents()) {
                throw new BadRequestException("Full refund amount must match the order total");
            }
        } else {
            assertLineAmount(line, amount);
        }
        applyRefund(order, line, amount);
        row.setOrder(order);
        row.setOrderItem(line);
        row.setStatus(RefundRequestStatus.APPROVED);
        row.setDecidedBy(actor);
        row.setDecidedAt(Instant.now());
        refundRequestRepository.save(row);
        auditService.record(
                actor,
                role,
                AuditService.REFUND_APPROVED,
                "REFUND_REQUEST",
                row.getId(),
                "orderId=" + order.getId() + ", amountCents=" + amount
        );
        return toResponse(row);
    }

    @Transactional
    public RefundRequestResponse reject(UUID requestId) {
        User actor = requireStaff();
        Role role = actingRole();
        RefundRequest row = lockPending(requestId);
        row.setStatus(RefundRequestStatus.REJECTED);
        row.setDecidedBy(actor);
        row.setDecidedAt(Instant.now());
        refundRequestRepository.save(row);
        auditService.record(
                actor,
                role,
                AuditService.REFUND_REJECTED,
                "REFUND_REQUEST",
                row.getId(),
                "orderId=" + row.getOrder().getId()
        );
        return toResponse(row);
    }

    private User requireStaff() {
        User actor = currentUser.requireUser();
        if (!Roles.isStaff(actingRole())) {
            throw new ForbiddenException("Store manager role required");
        }
        return actor;
    }

    private RefundRequest lockPending(UUID requestId) {
        RefundRequest row = refundRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new NotFoundException("Refund request not found"));
        if (row.getStatus() != RefundRequestStatus.PENDING_APPROVAL) {
            throw new InvalidOrderStateException("Refund request is not awaiting approval");
        }
        return row;
    }

    private OrderItem resolveLine(Order order, OrderItem stored) {
        if (stored == null) {
            return null;
        }
        return orderItemRepository.findByIdAndOrderId(stored.getId(), order.getId())
                .orElseThrow(() -> new NotFoundException("Order item not found"));
    }

    private void assertLineAmount(OrderItem line, long amount) {
        if (amount <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }
        long lineTotal;
        try {
            lineTotal = Math.multiplyExact(line.getUnitPriceCents(), line.getQuantity());
        } catch (ArithmeticException ex) {
            throw new BadRequestException("Line total is too large");
        }
        if (amount > lineTotal) {
            throw new BadRequestException("Amount exceeds the line total");
        }
    }

    private void applyRefund(Order order, OrderItem line, long amount) {
        Account customer = accountRepository.findByUserId(order.getUser().getId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account cash = accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)
                .orElseThrow(() -> new IllegalStateException("Platform account PLATFORM_CASH is not seeded"));
        ledgerService.transfer(cash.getId(), customer.getId(), amount, LedgerReason.REFUND, order);
        if (line == null) {
            restoreStock(order);
            order.setRefundedCents(order.getTotalCents());
            order.setStatus(OrderStatus.REFUNDED);
        } else {
            order.setRefundedCents(amount);
            order.setStatus(OrderStatus.PARTIALLY_REFUNDED);
        }
        orderRepository.save(order);
    }

    private String requireReason(CreateRefundRequest request) {
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new BadRequestException("Reason is required");
        }
        String reason = request.reason().trim();
        if (reason.length() < MIN_REASON_LENGTH) {
            throw new BadRequestException("Reason must be at least 20 characters");
        }
        if (reason.length() > MAX_REASON_LENGTH) {
            throw new BadRequestException("Reason must be at most 2000 characters");
        }
        return reason;
    }

    private boolean isPartial(CreateRefundRequest request) {
        boolean hasItem = request.orderItemId() != null;
        boolean hasAmount = request.amountCents() != null;
        if (hasItem != hasAmount) {
            throw new BadRequestException("Provide orderItemId and amountCents together");
        }
        return hasItem;
    }

    private Order lockOrder(UUID orderId) {
        return orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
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

    private Role actingRole() {
        return currentUser.requireDetails().getRole();
    }

    private RefundRequestResponse toResponse(RefundRequest row) {
        return RefundRequestResponse.from(row, orderItemRepository.findByOrderId(row.getOrder().getId()));
    }
}
