package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.cartgenie.exception.InsufficientBalanceException;
import com.cartgenie.exception.InsufficientStockException;
import com.cartgenie.exception.InvalidOrderStateException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.OrderItemRepository;
import com.cartgenie.repository.OrderRepository;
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
class OrderServiceTest {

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

    private OrderService orderService;
    private User actor;
    private UUID orderId;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(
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
    }

    @Test
    void placeDecrementsStockAndLeavesTheOrderUnpaid() {
        InventoryItem item = item(10, 2_500);
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(orderId);
            return order;
        });
        when(orderItemRepository.save(any(OrderItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderResponse response = orderService.place(new PlaceOrderRequest(List.of(new OrderLineRequest(item.getId(), 2))));

        assertEquals(8, item.getStockQuantity());
        assertEquals(OrderStatus.PENDING_PAYMENT, response.status());
        assertEquals(5_000, response.totalCents());
        assertEquals(1, response.items().size());
        assertEquals(2_500, response.items().get(0).unitPriceCents());
        verify(auditService).record(eq(actor), eq(Role.CUSTOMER), eq(AuditService.ORDER_PLACED), eq("ORDER"), eq(orderId), eq("totalCents=5000"));
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void placeRejectsInsufficientStockWithoutSavingAnOrder() {
        InventoryItem item = item(1, 2_500);
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        assertThrows(
                InsufficientStockException.class,
                () -> orderService.place(new PlaceOrderRequest(List.of(new OrderLineRequest(item.getId(), 2))))
        );

        assertEquals(1, item.getStockQuantity());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeRejectsAZeroTotalBeforeChangingStock() {
        InventoryItem item = item(5, 0);
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        assertThrows(
                BadRequestException.class,
                () -> orderService.place(new PlaceOrderRequest(List.of(new OrderLineRequest(item.getId(), 1))))
        );

        assertEquals(5, item.getStockQuantity());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void payMovesMoneyOnceAndRejectsASecondPay() {
        Order order = pendingOrder(2_500);
        Account customer = account();
        Account cash = account();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(customer));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(cash));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of());

        OrderResponse response = orderService.pay(orderId);

        assertEquals(OrderStatus.PAID, response.status());
        verify(ledgerService).transfer(customer.getId(), cash.getId(), 2_500, LedgerReason.PAYMENT, order);
        assertThrows(InvalidOrderStateException.class, () -> orderService.pay(orderId));
        verify(ledgerService, times(1)).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void payLeavesTheOrderPendingWhenTheBalanceIsTooLow() {
        Order order = pendingOrder(2_500);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(account()));
        when(accountRepository.findByCode(ShopDefaults.PLATFORM_CASH)).thenReturn(Optional.of(account()));
        when(ledgerService.transfer(any(), any(), anyLong(), any(), any())).thenThrow(new InsufficientBalanceException());

        assertThrows(InsufficientBalanceException.class, () -> orderService.pay(orderId));
        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
    }

    @Test
    void payHidesAnotherCustomersOrder() {
        Order order = pendingOrder(2_500);
        order.setUser(user(Role.CUSTOMER));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThrows(NotFoundException.class, () -> orderService.pay(orderId));
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void payRejectsAManagerPayingSomeoneElsesOrder() {
        actor.setRole(Role.STORE_MANAGER);
        Order order = pendingOrder(2_500);
        order.setUser(user(Role.CUSTOMER));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThrows(ForbiddenException.class, () -> orderService.pay(orderId));
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void cancelRestoresStockAndDoesNotMoveMoney() {
        Order order = pendingOrder(2_500);
        InventoryItem item = item(8, 2_500);
        OrderItem line = line(order, item, 2);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderId(orderId)).thenReturn(List.of(line));
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        OrderResponse response = orderService.cancel(orderId);

        assertEquals(OrderStatus.CANCELLED, response.status());
        assertEquals(10, item.getStockQuantity());
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
    }

    @Test
    void cancelRejectsAPaidOrder() {
        Order order = pendingOrder(2_500);
        order.setStatus(OrderStatus.PAID);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThrows(InvalidOrderStateException.class, () -> orderService.cancel(orderId));
        verify(inventoryItemRepository, never()).findByIdForUpdate(any());
    }

    private Order pendingOrder(long totalCents) {
        Order order = new Order();
        order.setId(orderId);
        order.setUser(actor);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalCents(totalCents);
        return order;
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
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setName("Ada");
        user.setRole(role);
        return user;
    }
}
