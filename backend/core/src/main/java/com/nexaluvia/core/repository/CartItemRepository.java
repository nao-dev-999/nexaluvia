package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.CartItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface CartItemRepository extends Repository<CartItem, Long> {
    List<CartItem> findByCartIdOrderByCartItemIdAsc(UUID cartId);
    Optional<CartItem> findByCartIdAndSkuId(UUID cartId, long skuId);
    Optional<CartItem> findByCartIdAndCartItemId(UUID cartId, long cartItemId);
    CartItem save(CartItem item);
}
