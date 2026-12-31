package com.nexaluvia.core.repository;

import com.nexaluvia.core.client.search.ProductSearchClient;
import com.nexaluvia.core.client.search.ProductSearchCriteria;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Keyword-less database fallback. SQL uses only bound values and enum-selected ordering. */
public class ProductSearchFallbackRepository {
    private static final String BASE = """
            WITH RECURSIVE descendants(category_id) AS (
                SELECT category_id FROM ec.categories
                WHERE category_id = :categoryId AND deleted_at IS NULL
                UNION
                SELECT c.category_id FROM ec.categories c JOIN descendants d ON c.parent_id = d.category_id
                WHERE c.deleted_at IS NULL
            ), sku_values AS (
                SELECT s.product_id, s.color, s.size, price.amount,
                    COALESCE(i.stock_qty - i.allocated_qty >= 1, false) AS available
                FROM ec.skus s
                LEFT JOIN LATERAL (
                    SELECT amount FROM ec.prices
                    WHERE sku_id = s.sku_id AND deleted_at IS NULL AND price_code IN ('10','20')
                    AND start_at <= :now AND (end_at IS NULL OR end_at > :now)
                    ORDER BY price_code DESC, start_at DESC, price_id DESC LIMIT 1
                ) price ON true
                LEFT JOIN ec.inventories i ON i.sku_id = s.sku_id AND i.deleted_at IS NULL
                WHERE s.is_active AND s.deleted_at IS NULL
            ), base AS (
                SELECT p.product_id, p.published_at, min(v.amount) amount, bool_or(v.available) available,
                    array_agg(DISTINCT v.color) FILTER (WHERE v.color IS NOT NULL) colors,
                    array_agg(DISTINCT v.size) FILTER (WHERE v.size IS NOT NULL) sizes
                FROM ec.products p JOIN sku_values v ON p.product_id = v.product_id
                WHERE p.publish_code = '20' AND p.deleted_at IS NULL
                    AND (:allCategories OR EXISTS (
                        SELECT 1 FROM ec.product_categories pc JOIN descendants d ON d.category_id = pc.category_id
                        WHERE pc.product_id = p.product_id AND pc.deleted_at IS NULL))
                GROUP BY p.product_id, p.published_at HAVING min(v.amount) IS NOT NULL
            )
            """;
    private final NamedParameterJdbcTemplate jdbc;

    public ProductSearchFallbackRepository(DataSource source) {
        jdbc = new NamedParameterJdbcTemplate(source);
    }

    public ProductSearchClient.Result search(ProductSearchCriteria criteria, Instant now) {
        if (!criteria.keywords().isEmpty()) throw new IllegalArgumentException("Keyword fallback prohibited");
        var args = new MapSqlParameterSource()
                .addValue("categoryId", criteria.categoryId() == null ? 0L : criteria.categoryId())
                .addValue("allCategories", criteria.categoryId() == null)
                .addValue("now", Timestamp.from(now))
                .addValue("limit", criteria.size()).addValue("offset", criteria.offset());
        String where = refinements(criteria, args);
        String order = switch (criteria.sort()) {
            case PRICE_ASC -> "amount ASC";
            case PRICE_DESC -> "amount DESC";
            default -> "published_at DESC NULLS LAST";
        };
        List<Long> ids = jdbc.queryForList(BASE + "SELECT product_id FROM base" + where
                + " ORDER BY " + order + ", product_id DESC LIMIT :limit OFFSET :offset", args, Long.class);
        Long total = jdbc.queryForObject(BASE + "SELECT COUNT(*) FROM base" + where, args, Long.class);
        return new ProductSearchClient.Result(ids, total, facets("colors", args), facets("sizes", args));
    }

    private String facetsSql(String field) {
        // Only fixed column names from the two private call sites.
        return BASE + "SELECT value FROM base CROSS JOIN LATERAL unnest(" + field + ") value"
                + " GROUP BY value ORDER BY COUNT(*) DESC, value ASC LIMIT 50";
    }

    private List<String> facets(String field, MapSqlParameterSource args) {
        return jdbc.queryForList(facetsSql(field), args, String.class);
    }

    private static String refinements(ProductSearchCriteria c, MapSqlParameterSource args) {
        StringBuilder where = new StringBuilder(" WHERE true");
        if (c.priceMin() != null) {
            where.append(" AND amount >= :priceMin");
            args.addValue("priceMin", c.priceMin());
        }
        if (c.priceMax() != null) {
            where.append(" AND amount <= :priceMax");
            args.addValue("priceMax", c.priceMax());
        }
        if (!c.colors().isEmpty()) {
            where.append(" AND EXISTS (SELECT 1 FROM unnest(colors) value WHERE value IN (:colors))");
            args.addValue("colors", c.colors());
        }
        if (!c.sizes().isEmpty()) {
            where.append(" AND EXISTS (SELECT 1 FROM unnest(sizes) value WHERE value IN (:sizes))");
            args.addValue("sizes", c.sizes());
        }
        if (c.inStock()) where.append(" AND available");
        return where.toString();
    }
}
