package com.nexaluvia.core.client.delivery;

import com.nexaluvia.core.component.ExternalCallLog;
import java.util.Set;

/** No network I/O. The mock must be enabled only in local development. */
public final class MockDeliveryGateway implements DeliveryGateway {
    private final boolean enabled;

    public MockDeliveryGateway(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String status(String carrierCode, String trackingNo) {
        if (!enabled || !"10".equals(carrierCode) || trackingNo == null || trackingNo.isBlank()) return null;
        return ExternalCallLog.execute(
                new ExternalCallLog.Attempt(ExternalCallLog.Operation.SHIPMENT_LOOKUP, null, null, 0),
                Set.of(), false, () -> new ExternalCallLog.Reply<>(
                        "配送中（開発用モック）", ExternalCallLog.Outcome.SUCCESS, null, null, null, false)).value();
    }
}
