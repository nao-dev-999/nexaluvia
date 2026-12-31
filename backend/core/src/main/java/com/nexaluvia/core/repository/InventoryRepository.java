package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Inventory;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface InventoryRepository extends Repository<Inventory, Long> {
    List<Inventory> findBySkuIdIn(Collection<Long> ids);
}
