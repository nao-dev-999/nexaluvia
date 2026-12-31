package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Product;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface ProductRepository extends Repository<Product, Long> {
    List<Product> findByProductIdInAndPublishCode(Collection<Long> productIds, String publishCode);
}
