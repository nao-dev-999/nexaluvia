package com.nexaluvia.api.service.order;

import com.nexaluvia.core.client.delivery.DeliveryGateway;
import com.nexaluvia.core.exception.ExternalApiException;
import com.nexaluvia.core.service.order.OrderDetailQueryService;
import com.nexaluvia.core.service.order.OrderDetailQueryService.Detail;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class OrderDetailApplicationService {
    public record Result(Detail detail, String deliveryStatus) {}

    private final OrderDetailQueryService query;
    private final DeliveryGateway delivery;
    private final Clock clock;

    @Autowired
    public OrderDetailApplicationService(OrderDetailQueryService query, DeliveryGateway delivery) {
        this(query, delivery, Clock.systemUTC());
    }

    OrderDetailApplicationService(OrderDetailQueryService query, DeliveryGateway delivery, Clock clock) {
        this.query = query;
        this.delivery = delivery;
        this.clock = clock;
    }

    public Result detail(long memberId, String orderNo) {
        var detail = query.detail(memberId, orderNo, clock.instant());
        var shipment = detail.shipment();
        // The query transaction has ended before any provider work begins.
        if (shipment == null || shipment.trackingNo() == null || shipment.trackingNo().isBlank()) {
            return new Result(detail, null);
        }
        try {
            return new Result(detail, delivery.status(shipment.carrierCode(), shipment.trackingNo()));
        } catch (ExternalApiException unavailable) {
            // The provider client logs its attempt. Do not log carrier data or expose its failure to the member.
            return new Result(detail, null);
        }
    }
}
