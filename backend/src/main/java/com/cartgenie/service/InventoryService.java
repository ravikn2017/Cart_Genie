package com.cartgenie.service;

import com.cartgenie.dto.CreateInventoryRequest;
import com.cartgenie.dto.InventoryResponse;
import com.cartgenie.dto.ReviewStats;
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
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.Roles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists the catalog and lets staff create and change products. */
@Service
public class InventoryService {

    private final InventoryItemRepository inventoryItemRepository;
    private final ProductReviewRepository productReviewRepository;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public InventoryService(
            InventoryItemRepository inventoryItemRepository,
            ProductReviewRepository productReviewRepository,
            AuditService auditService,
            CurrentUser currentUser
    ) {
        this.inventoryItemRepository = inventoryItemRepository;
        this.productReviewRepository = productReviewRepository;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    /**
     * Returns the catalog sorted by SKU, with review totals. Without a limit the whole catalog is
     * returned and the offset is ignored.
     *
     * @param offset products to skip. Null or a negative value means zero
     * @param limit most products to return, or null for all
     * @return the products, or an empty list when the offset is past the end or the limit is below
     *     1
     */
    @Transactional(readOnly = true)
    public List<InventoryResponse> list(Integer offset, Integer limit) {
        Map<UUID, ReviewStats> statsByItem = new HashMap<>();
        for (ReviewStats stats : productReviewRepository.summarizeAll()) {
            statsByItem.put(stats.inventoryId(), stats);
        }
        List<InventoryResponse> items = inventoryItemRepository.findAllByOrderBySkuAsc().stream()
                .map(item -> toResponse(item, statsByItem.get(item.getId())))
                .toList();
        if (limit == null) {
            return items;
        }
        int start = offset == null || offset < 0 ? 0 : offset;
        if (start >= items.size() || limit < 1) {
            return List.of();
        }
        return items.subList(start, Math.min(start + limit, items.size()));
    }

    /**
     * Creates a product and writes an audit row.
     *
     * @param request product details
     * @return the new product
     * @throws ForbiddenException if the caller is not staff
     * @throws DuplicateSkuException if the SKU is in use
     * @throws BadRequestException if the image address does not start with http:// or https://
     */
    @Transactional
    public InventoryResponse create(CreateInventoryRequest request) {
        User actor = requireStaff();
        String sku = request.sku().trim();
        if (inventoryItemRepository.findBySku(sku).isPresent()) {
            throw new DuplicateSkuException(sku);
        }
        InventoryItem item = new InventoryItem();
        item.setSku(sku);
        item.setName(request.name().trim());
        item.setDescription(blankToNull(request.description()));
        item.setBrand(blankToNull(request.brand()));
        item.setCategory(blankToNull(request.category()));
        item.setImageUrl(imageUrl(request.imageUrl()));
        item.setPriceCents(request.priceCents());
        item.setStockQuantity(request.stockQuantity());
        item = inventoryItemRepository.save(item);
        auditService.record(
                actor,
                actingRole(),
                AuditService.INVENTORY_CREATED,
                "INVENTORY",
                item.getId(),
                "sku=" + item.getSku()
                        + ", name=" + item.getName()
                        + ", priceCents=" + item.getPriceCents()
                        + ", stockQuantity=" + item.getStockQuantity()
        );
        return toResponse(item, null);
    }

    /**
     * Changes the fields that are present in the request. The audit row lists each old and new
     * value. If nothing really changes, nothing is saved and no audit row is written.
     *
     * @param id product id
     * @param request fields to change
     * @return the product
     * @throws ForbiddenException if the caller is not staff
     * @throws BadRequestException if no field is given, the name is blank, or the image address is
     *     invalid
     * @throws NotFoundException if the product does not exist
     */
    @Transactional
    public InventoryResponse update(UUID id, UpdateInventoryRequest request) {
        User actor = requireStaff();
        if (request.name() == null
                && request.description() == null
                && request.brand() == null
                && request.category() == null
                && request.imageUrl() == null
                && request.priceCents() == null
                && request.stockQuantity() == null) {
            throw new BadRequestException("Provide a field to change");
        }

        // Lock the row, so a stock change cannot overwrite an order being placed at the same time.
        InventoryItem item = inventoryItemRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Inventory item not found"));
        List<String> changes = new ArrayList<>();
        if (request.name() != null) {
            String name = request.name().trim();
            if (name.isEmpty()) {
                throw new BadRequestException("Name is required");
            }
            if (!name.equals(item.getName())) {
                changes.add("name " + item.getName() + " to " + name);
                item.setName(name);
            }
        }
        applyText(changes, "description", request.description(), item.getDescription(), item::setDescription);
        applyText(changes, "brand", request.brand(), item.getBrand(), item::setBrand);
        applyText(changes, "category", request.category(), item.getCategory(), item::setCategory);
        if (request.imageUrl() != null) {
            String imageUrl = imageUrl(request.imageUrl());
            if (!Objects.equals(imageUrl, item.getImageUrl())) {
                changes.add("imageUrl " + item.getImageUrl() + " to " + imageUrl);
                item.setImageUrl(imageUrl);
            }
        }
        if (request.priceCents() != null && request.priceCents() != item.getPriceCents()) {
            changes.add("priceCents " + item.getPriceCents() + " to " + request.priceCents());
            item.setPriceCents(request.priceCents());
        }
        if (request.stockQuantity() != null && request.stockQuantity() != item.getStockQuantity()) {
            changes.add("stockQuantity " + item.getStockQuantity() + " to " + request.stockQuantity());
            item.setStockQuantity(request.stockQuantity());
        }
        if (changes.isEmpty()) {
            return toResponse(item, productReviewRepository.summarize(item.getId()).orElse(null));
        }
        inventoryItemRepository.save(item);
        auditService.record(
                actor,
                actingRole(),
                AuditService.INVENTORY_UPDATED,
                "INVENTORY",
                item.getId(),
                String.join(", ", changes)
        );
        return toResponse(item, productReviewRepository.summarize(item.getId()).orElse(null));
    }

    private InventoryResponse toResponse(InventoryItem item, ReviewStats stats) {
        long reviewCount = stats == null || stats.reviewCount() == null ? 0 : stats.reviewCount();
        Double averageRating = reviewCount == 0 ? null : roundAverage(stats.averageRating());
        return InventoryResponse.from(item, reviewCount, averageRating);
    }

    private static Double roundAverage(Double average) {
        if (average == null) {
            return null;
        }
        return Math.round(average * 10.0) / 10.0;
    }

    /**
     * Sets an optional text field and notes the change. Null means the field was not sent. A blank
     * value clears it.
     */
    private void applyText(
            List<String> changes,
            String label,
            String requested,
            String current,
            java.util.function.Consumer<String> setter
    ) {
        if (requested == null) {
            return;
        }
        String value = blankToNull(requested);
        if (!Objects.equals(value, current)) {
            changes.add(label + " " + current + " to " + value);
            setter.accept(value);
        }
    }

    private String imageUrl(String value) {
        String url = blankToNull(value);
        if (url != null && !url.startsWith("http://") && !url.startsWith("https://")) {
            throw new BadRequestException("Image URL must start with http:// or https://");
        }
        return url;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private User requireStaff() {
        User actor = currentUser.requireUser();
        if (!Roles.isStaff(actingRole())) {
            throw new ForbiddenException("Store manager role required");
        }
        return actor;
    }

    private Role actingRole() {
        return currentUser.requireDetails().getRole();
    }
}
