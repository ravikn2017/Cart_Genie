package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.dto.CreateInventoryRequest;
import com.cartgenie.dto.InventoryResponse;
import com.cartgenie.dto.UpdateInventoryRequest;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.DuplicateSkuException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.ProductReviewRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private ProductReviewRepository productReviewRepository;

    @Mock
    private AuditService auditService;

    @Mock
    private CurrentUser currentUser;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                inventoryItemRepository,
                productReviewRepository,
                auditService,
                currentUser
        );
        lenient().when(productReviewRepository.summarize(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Optional.empty());
    }

    @Test
    void updateChangesStockAndPriceForAStoreManager() {
        User manager = user(Role.STORE_MANAGER);
        InventoryItem item = item();
        actAs(manager);
        when(inventoryItemRepository.findByIdForUpdate(item.getId())).thenReturn(Optional.of(item));

        InventoryResponse response = inventoryService.update(
                item.getId(),
                new UpdateInventoryRequest(null, null, null, null, null, 2_600L, 40)
        );

        assertEquals(40, response.stockQuantity());
        assertEquals(2_600, response.priceCents());
        verify(auditService).record(
                eq(manager),
                eq(Role.STORE_MANAGER),
                eq(AuditService.INVENTORY_UPDATED),
                eq("INVENTORY"),
                eq(item.getId()),
                eq("priceCents 2500 to 2600, stockQuantity 50 to 40")
        );
    }

    @Test
    void updateRejectsACustomer() {
        actAs(user(Role.CUSTOMER));

        assertThrows(
                ForbiddenException.class,
                () -> inventoryService.update(
                        UUID.randomUUID(),
                        new UpdateInventoryRequest(null, null, null, null, null, null, 1)
                )
        );
        verify(inventoryItemRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void updateRejectsAnEmptyPatch() {
        actAs(user(Role.ADMIN));

        assertThrows(
                BadRequestException.class,
                () -> inventoryService.update(
                        UUID.randomUUID(),
                        new UpdateInventoryRequest(null, null, null, null, null, null, null)
                )
        );
        verify(inventoryItemRepository, never()).save(any());
    }

    @Test
    void updateRejectsAMissingItem() {
        UUID id = UUID.randomUUID();
        actAs(user(Role.ADMIN));
        when(inventoryItemRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThrows(
                NotFoundException.class,
                () -> inventoryService.update(id, new UpdateInventoryRequest(null, null, null, null, null, null, 1))
        );
    }

    @Test
    void createRejectsADuplicateSku() {
        actAs(user(Role.STORE_MANAGER));
        when(inventoryItemRepository.findBySku("MOUSE")).thenReturn(Optional.of(item()));

        assertThrows(
                DuplicateSkuException.class,
                () -> inventoryService.create(new CreateInventoryRequest(
                        "MOUSE",
                        "Mouse",
                        null,
                        null,
                        null,
                        null,
                        2_500L,
                        1
                ))
        );
        verify(inventoryItemRepository, never()).save(any());
    }

    private void actAs(User user) {
        when(currentUser.requireUser()).thenReturn(user);
        when(currentUser.requireDetails()).thenReturn(new CartGenieUserDetails(
                user.getId(),
                user.getEmail(),
                "hash",
                user.getName(),
                user.getRole()
        ));
    }

    private InventoryItem item() {
        InventoryItem item = new InventoryItem();
        item.setId(UUID.randomUUID());
        item.setSku("MOUSE");
        item.setName("Mouse");
        item.setPriceCents(2_500);
        item.setStockQuantity(50);
        return item;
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
