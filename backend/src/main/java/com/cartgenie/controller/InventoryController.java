package com.cartgenie.controller;

import com.cartgenie.dto.CreateInventoryRequest;
import com.cartgenie.dto.InventoryResponse;
import com.cartgenie.dto.UpdateInventoryRequest;
import com.cartgenie.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for the public catalog and for staff changes to products. */
@RestController
@RequestMapping("/api/v1/inventory")
@Tag(name = "Inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    /**
     * Returns the catalog. Public.
     *
     * @param offset products to skip, used only together with a limit
     * @param limit most products to return, or null for all
     * @return the products, sorted by SKU
     */
    @GetMapping
    @SecurityRequirements
    @Operation(summary = "List the public catalog. Optional offset and limit return one slice")
    public List<InventoryResponse> list(
            @RequestParam(required = false) Integer offset,
            @RequestParam(required = false) Integer limit
    ) {
        return inventoryService.list(offset, limit);
    }

    /**
     * Creates a product. Store manager or admin.
     *
     * @param request product details
     * @return the new product, with status 201
     * @throws com.cartgenie.exception.DuplicateSkuException if the SKU is in use
     * @throws com.cartgenie.exception.BadRequestException if the image address is invalid
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Create a product. Store manager or admin")
    public ResponseEntity<InventoryResponse> create(@Valid @RequestBody CreateInventoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.create(request));
    }

    /**
     * Changes the given fields of a product. Store manager or admin.
     *
     * @param id product id
     * @param request fields to change
     * @return the updated product
     * @throws com.cartgenie.exception.NotFoundException if the product does not exist
     * @throws com.cartgenie.exception.BadRequestException if no field is given or a value is
     *     invalid
     */
    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Update a product. Store manager or admin. An identical patch writes no audit row")
    public InventoryResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateInventoryRequest request) {
        return inventoryService.update(id, request);
    }
}
