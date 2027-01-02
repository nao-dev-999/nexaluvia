package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.CustomerOrder;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CustomerOrderRepository extends Repository<CustomerOrder, Long> {
    Optional<CustomerOrder> findById(Long id);

    Optional<CustomerOrder> findByIdempotencyKey(String key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.orderId = :id")
    Optional<CustomerOrder> lockById(@Param("id") long id);

    @Query(value = "SELECT nextval('ec.order_no_seq')", nativeQuery = true)
    long nextOrderSequence();

    CustomerOrder saveAndFlush(CustomerOrder order);

    void flush();
}
