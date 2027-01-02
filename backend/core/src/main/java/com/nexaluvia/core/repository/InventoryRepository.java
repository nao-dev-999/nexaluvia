package com.nexaluvia.core.repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import java.time.Instant;
import com.nexaluvia.core.entity.Inventory;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface InventoryRepository extends Repository<Inventory, Long> {
    List<Inventory> findBySkuIdIn(Collection<Long> ids);

    /** Atomic stock reservation. Call in ascending SKU order inside the order transaction. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.inventories
            SET allocated_qty = allocated_qty + :quantity, updated_at = :now, updated_by = :actor
            WHERE sku_id = :skuId AND deleted_at IS NULL
              AND stock_qty - allocated_qty >= :quantity AND :quantity > 0
            """, nativeQuery = true)
    int reserve(@Param("skuId") long skuId, @Param("quantity") int quantity,
            @Param("now") Instant now, @Param("actor") String actor);

    /** Release exactly the previously reserved quantity, without advancing version. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ec.inventories
            SET allocated_qty = allocated_qty - :quantity, updated_at = :now, updated_by = :actor
            WHERE sku_id = :skuId AND deleted_at IS NULL
              AND allocated_qty >= :quantity AND :quantity > 0
            """, nativeQuery = true)
    int release(@Param("skuId") long skuId, @Param("quantity") int quantity,
            @Param("now") Instant now, @Param("actor") String actor);
}
