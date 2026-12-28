package com.cartgenie.repository;

import com.cartgenie.entity.InventoryItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves products. */
public interface InventoryItemRepository extends JpaRepository<InventoryItem, UUID> {

    /**
     * Finds a product by its exact SKU.
     *
     * @param sku SKU to look up
     * @return the product, or empty
     */
    Optional<InventoryItem> findBySku(String sku);

    /**
     * Lists every product, sorted by SKU.
     *
     * @return all products
     */
    List<InventoryItem> findAllByOrderBySkuAsc();

    /**
     * Loads a product and locks its row until the transaction ends. Lock several products in id
     * order to avoid deadlocks.
     *
     * @param id product id
     * @return the locked product, or empty
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.id = :id")
    Optional<InventoryItem> findByIdForUpdate(@Param("id") UUID id);
}
