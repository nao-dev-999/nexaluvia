package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Sku;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface SkuRepository extends Repository<Sku, Long> {
    List<Sku> findByProductIdInAndActiveTrueOrderBySkuIdAsc(Collection<Long> ids);
}
