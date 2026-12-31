package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.ProductImage;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface ProductImageRepository extends Repository<ProductImage, Long> {
    List<ProductImage> findByProductIdInOrderBySortNoAscImageIdAsc(Collection<Long> ids);
}
