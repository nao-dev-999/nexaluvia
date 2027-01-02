package com.nexaluvia.core.client.delivery;

/** IF0002 provider boundary. Real carrier integration is not yet configured. */
public interface DeliveryGateway {
    /** Returns null when tracking status is unavailable; provider failures may raise ExternalApiException.
     * Provider implementations must record their attempt through ExternalCallLog, without tracking data.
     */
    String status(String carrierCode, String trackingNo);
}
