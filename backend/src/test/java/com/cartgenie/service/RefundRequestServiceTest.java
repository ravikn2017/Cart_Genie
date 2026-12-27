package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.OrderItemRepository;
import com.cartgenie.repository.OrderRepository;
import com.cartgenie.repository.RefundRequestRepository;
import com.cartgenie.security.CartGenieUserDetails;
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
class RefundRequestServiceTest {

    private static final String REASON = "Customer changed their mind about this mouse";

    @Mock
    private RefundRequestRepository refundRequestRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private AuditService auditService;

    @Mock
    private CurrentUser currentUser;

    private RefundRequestService refundRequestService;
    private User actor;
    private UUID orderId;

    @BeforeEach
    void setUp() {
        refundRequestService = new RefundRequestService(
                refundRequestRepository,
                orderRepository,
                orderItemRepository,
                inventoryItemRepository,
                accountRepository,
                ledgerService,
                auditService,
                currentUser
        );
        actor = user(Role.CUSTOMER);
        orderId = UUID.randomUUID();
        when(currentUser.requireUser()).thenReturn(actor);
        lenient().when(currentUser.requireDetails()).thenAnswer(invocation -> new CartGenieUserDetails(
                actor.getId(),
                actor.getEmail(),
                "hash",
                actor.getName(),
                actor.getRole()
        ));
        lenient().when(refundRequestRepository.save(any(RefundRequest.class))).thenAnswer(invocation -> {
            RefundRequest saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });
    }

    @Test
    void staffRefundReturnsMoneyAndStockOnceAndStoresTheReason() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = paidOrder(2_500, actor);
        InventoryItem item = item(9, 2_500);
        OrderItem line = line(order, item, 1);
        Account customer = account();
        Account cash = account();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(cash));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of(line));
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        RefundRequestResponse response = refundRequestService.file(orderId, new CreateRefundRequest(REASON, null, null));

        assertEquals(RefundRequestStatus.APPROVED, response.status());
        assertEquals(OrderStatus.REFUNDED, response.orderStatus());
        assertEquals(2_500, response.amountCents());
        assertEquals(2_500, response.refundedCents());
        assertEquals(REASON, response.reason());
        assertEquals("Mouse", response.productName());
        assertEquals(actor.getId(), response.decidedByUserId());
        assertEquals(Role.STORE_MANAGER, response.requestedByRole());
        assertNull(response.onBehalfOfUserId());
        assertEquals(10, item.getStockQuantity());
        verify(ledgerService).transfer(cash.getId(), customer.getId(), 2_500, LedgerReason.REFUND, order);
        verify(auditService).record(
                eq(actor),
                eq(Role.STORE_MANAGER),
                eq(AuditService.REFUND_APPROVED),
                eq("REFUND_REQUEST"),
                any(UUID.class),
                contains("amountCents=2500")
        );
        assertThrows(InvalidOrderStateException.class, () -> refundRequestService.file(orderId, new CreateRefundRequest(REASON, null, null)));
        verify(ledgerService, times(1)).transfer(any(), any(), anyLong(), any(), any());
        assertEquals(10, item.getStockQuantity());
    }

    @Test
    void adminCanRefundAnotherCustomersPaidOrder() {
        User owner = user(Role.CUSTOMER);
        actor.setRole(Role.ADMIN);
        Order order = paidOrder(2_500, owner);
        Account customer = account();
        Account cash = account();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(accountRepository.findByUserId(owner.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(cash));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of());

        RefundRequestResponse response = refundRequestService.file(orderId, new CreateRefundRequest(REASON, null, null));

        assertEquals(OrderStatus.REFUNDED, response.orderStatus());
        assertEquals(2_500, response.refundedCents());
        assertEquals(Role.ADMIN, response.requestedByRole());
        verify(ledgerService).transfer(cash.getId(), customer.getId(), 2_500, LedgerReason.REFUND, order);
    }

    @Test
    void customerCannotRefund() {
        assertThrows(ForbiddenException.class, () -> refundRequestService.file(orderId, new CreateRefundRequest(REASON, null, null)));
        verify(orderRepository, never()).findByIdForUpdate(any());
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
        verify(refundRequestRepository, never()).save(any());
    }

    @Test
    void shortReasonIsRejectedBeforeMoneyMoves() {
        actor.setRole(Role.STORE_MANAGER);

        assertThrows(BadRequestException.class, () -> refundRequestService.file(orderId, new CreateRefundRequest("refund", null, null)));
        verify(orderRepository, never()).findByIdForUpdate(any());
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void partialRefundReturnsMoneyAndKeepsTheItem() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = paidOrder(5_000, actor);
        InventoryItem item = item(10, 2_500);
        OrderItem line = line(order, item, 2);
        Account customer = account();
        Account cash = account();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByIdAndOrderId(line.getId(), orderId)).thenReturn(Optional.of(line));
        when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(cash));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of(line));

        RefundRequestResponse response = refundRequestService.file(orderId, new CreateRefundRequest(REASON, line.getId(), 2_500L));

        assertEquals(RefundRequestStatus.APPROVED, response.status());
        assertEquals(OrderStatus.PARTIALLY_REFUNDED, response.orderStatus());
        assertEquals(2_500, response.refundedCents());
        assertEquals(line.getId(), response.orderItemId());
        assertEquals("Mouse", response.productName());
        assertEquals(10, item.getStockQuantity());
        verify(ledgerService).transfer(cash.getId(), customer.getId(), 2_500, LedgerReason.REFUND, order);
        verify(inventoryItemRepository, never()).findByIdForUpdate(any());
        assertThrows(InvalidOrderStateException.class, () -> refundRequestService.file(orderId, new CreateRefundRequest(REASON, null, null)));
        verify(ledgerService, times(1)).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void partialRefundRejectsAnAmountAboveTheLine() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = paidOrder(2_500, actor);
        InventoryItem item = item(10, 2_500);
        OrderItem line = line(order, item, 1);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByIdAndOrderId(line.getId(), orderId)).thenReturn(Optional.of(line));

        assertThrows(
                BadRequestException.class,
                () -> refundRequestService.file(orderId, new CreateRefundRequest(REASON, line.getId(), 2_501L))
        );
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
        verify(refundRequestRepository, never()).save(any());
    }

    @Test
    void approveMovesMoneyForAPendingRequest() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = paidOrder(2_500, actor);
        InventoryItem item = item(9, 2_500);
        OrderItem line = line(order, item, 1);
        RefundRequest pending = pendingRequest(order, null, 2_500);
        Account customer = account();
        Account cash = account();
        when(refundRequestRepository.findByIdForUpdate(pending.getId())).thenReturn(Optional.of(pending));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(cash));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of(line));
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        RefundRequestResponse response = refundRequestService.approve(pending.getId());

        assertEquals(RefundRequestStatus.APPROVED, response.status());
        assertEquals(OrderStatus.REFUNDED, response.orderStatus());
        assertEquals(actor.getId(), response.decidedByUserId());
        assertEquals(10, item.getStockQuantity());
        verify(ledgerService).transfer(cash.getId(), customer.getId(), 2_500, LedgerReason.REFUND, order);
    }

    @Test
    void approveRejectsARequestThatIsNotPending() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = paidOrder(2_500, actor);
        RefundRequest row = pendingRequest(order, null, 2_500);
        row.setStatus(RefundRequestStatus.APPROVED);
        when(refundRequestRepository.findByIdForUpdate(row.getId())).thenReturn(Optional.of(row));

        assertThrows(InvalidOrderStateException.class, () -> refundRequestService.approve(row.getId()));
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void rejectLeavesTheOrderPaid() {
        actor.setRole(Role.ADMIN);
        Order order = paidOrder(2_500, actor);
        RefundRequest pending = pendingRequest(order, null, 2_500);
        when(refundRequestRepository.findByIdForUpdate(pending.getId())).thenReturn(Optional.of(pending));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of());

        RefundRequestResponse response = refundRequestService.reject(pending.getId());

        assertEquals(RefundRequestStatus.REJECTED, response.status());
        assertEquals(OrderStatus.PAID, response.orderStatus());
        assertEquals(0, response.refundedCents());
        assertEquals(actor.getId(), response.decidedByUserId());
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
        verify(auditService).record(
                eq(actor),
                eq(Role.ADMIN),
                eq(AuditService.REFUND_REJECTED),
                eq("REFUND_REQUEST"),
                eq(pending.getId()),
                contains(orderId.toString())
        );
    }

    private Order paidOrder(long totalCents, User owner) {
        Order order = new Order();
        order.setId(orderId);
        order.setUser(owner);
        order.setStatus(OrderStatus.PAID);
        order.setTotalCents(totalCents);
        return order;
    }

    private RefundRequest pendingRequest(Order order, OrderItem line, long amountCents) {
        RefundRequest row = new RefundRequest();
        row.setId(UUID.randomUUID());
        row.setOrder(order);
        row.setOrderItem(line);
        row.setAmountCents(amountCents);
        row.setReason(REASON);
        row.setStatus(RefundRequestStatus.PENDING_APPROVAL);
        row.setRequestedBy(actor);
        row.setRequestedByRole(Role.STORE_MANAGER);
        return row;
    }

    private InventoryItem item(int stock, long priceCents) {
        InventoryItem item = new InventoryItem();
        item.setId(UUID.randomUUID());
        item.setSku("MOUSE");
        item.setName("Mouse");
        item.setPriceCents(priceCents);
        item.setStockQuantity(stock);
        return item;
    }

    private OrderItem line(Order order, InventoryItem item, int quantity) {
        OrderItem line = new OrderItem();
        line.setId(UUID.randomUUID());
        line.setOrder(order);
        line.setInventoryItem(item);
        line.setQuantity(quantity);
        line.setUnitPriceCents(item.getPriceCents());
        return line;
    }

    private Account account() {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setBalanceCents(50_000);
        return account;
    }

    private User user(Role role) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@example.com");
        user.setName("Ada");
        user.setRole(role);
        return user;
    }
}
