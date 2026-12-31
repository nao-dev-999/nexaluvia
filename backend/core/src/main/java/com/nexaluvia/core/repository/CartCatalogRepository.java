package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Sku;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Includes deleted products/SKUs for existing cart descriptions, never as purchasable items. */
public interface CartCatalogRepository extends Repository<Sku, Long> {
    interface CatalogRow {
        Long getSkuId();
        Long getProductId();
        String getSkuCode();
        String getName();
        String getColor();
        String getSize();
        Integer getMaxQty();
        Boolean getReturnable();
        Boolean getSelling();
    }

    String SELECT = """
            SELECT s.sku_id AS "skuId", p.product_id AS "productId", s.sku_code AS "skuCode",
                   p.name AS name, s.color AS color, s.size AS size, p.max_qty AS "maxQty",
                   p.is_returnable AS returnable,
                   (s.is_active AND s.deleted_at IS NULL AND p.publish_code = '20'
                       AND p.deleted_at IS NULL) AS selling
            FROM ec.skus s JOIN ec.products p ON p.product_id = s.product_id
            """;

    @Query(value = SELECT + " WHERE s.sku_id IN (:ids)", nativeQuery = true)
    List<CatalogRow> findCartCatalog(@Param("ids") Collection<Long> ids);

    @Query(value = SELECT + " WHERE s.sku_code = :code AND s.deleted_at IS NULL", nativeQuery = true)
    Optional<CatalogRow> findByCode(@Param("code") String code);
}
