package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.Price;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PriceRepository extends Repository<Price, Long> {
    @Query("select p from Price p where p.skuId in :ids and p.startAt <= :at "
            + "and (p.endAt is null or p.endAt > :at) order by p.startAt, p.priceId")
    List<Price> findCurrent(@Param("ids") Collection<Long> ids, @Param("at") java.time.Instant at);

    List<Price> findBySkuIdInAndStartAtLessThanEqualOrderByStartAtAscPriceIdAsc(Collection<Long> ids, java.time.Instant at);
}
