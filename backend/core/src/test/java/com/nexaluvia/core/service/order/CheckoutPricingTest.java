package com.nexaluvia.core.service.order;

import static org.junit.jupiter.api.Assertions.*;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CheckoutCart;
import com.nexaluvia.core.service.cart.CheckoutCart.Line;
import java.util.List;
import org.junit.jupiter.api.Test;

class CheckoutPricingTest {
    private final CheckoutPricing pricing = new CheckoutPricing(new ShippingPolicy(550, 1100, 5000,
            List.of("900", "0123456")), 10);

    @Test void calculatesCouponBeforePointsAndTaxOnceForTheWholeOrder() {
        var quote = pricing.quote(cart(8000, 800), "1000001", 1000, 1000);
        assertEquals(6200, quote.payTotal());
        assertEquals(0, quote.shippingFee());
        assertEquals(563, quote.taxTotal());
        assertEquals(1000, quote.pointUsed());

        quote = pricing.quote(cart(5500, 550), "1000001", 500, 500);
        assertEquals(550, quote.shippingFee(), "post-coupon amount falls below the threshold");
        assertEquals(5000, quote.payTotal());
        assertEquals(454, quote.taxTotal());
    }

    @Test void thresholdRemotePostalCodeAndPointCap() {
        var boundary = pricing.quote(cart(5000, 0), "1000001", 5000, 5000);
        assertEquals(0, boundary.shippingFee());
        assertEquals(0, boundary.payTotal());
        var restricted = pricing.quote(cart(5000, 0), "0123456", 6000, 7000);
        assertEquals(1100, restricted.shippingFee());
        assertEquals(5000, restricted.pointUsed());
        assertEquals(1100, restricted.payTotal());
        assertEquals(100, restricted.taxTotal());
        assertEquals("E3004", assertThrows(BusinessException.class,
                () -> pricing.quote(cart(5000, 0), "1000001", 5001, 5000)).code());
        assertEquals("E3004", assertThrows(BusinessException.class,
                () -> pricing.quote(cart(100, 0), "1000001", 1, 0)).code());
    }

    @Test void quoteHashIsStableOverLineOrderAndChangesWithPriceQuantityOrAmounts() {
        var first = new Line(5, 2, 200, "SKU-B", "B", 199);
        var second = new Line(3, 1, 600, "SKU-A", "A", 600);
        var cart = new CheckoutCart(List.of(first, second), 1000, 0);
        var quote = pricing.quote(cart, "1000001", 100, 200);
        assertTrue(quote.quoteHash().matches("[0-9a-f]{64}"));
        assertEquals(List.of(new CheckoutPricing.PriceChange("SKU-B", "B", 199, 200)), quote.priceChanges());
        assertEquals(quote.quoteHash(), pricing.quote(new CheckoutCart(List.of(second, first), 1000, 0),
                "1000001", 100, 200).quoteHash());
        assertNotEquals(quote.quoteHash(), pricing.quote(cart, "1000001", 101, 200).quoteHash());
        assertNotEquals(quote.quoteHash(), pricing.quote(cart, "9000001", 100, 200).quoteHash());
        assertNotEquals(quote.quoteHash(), pricing.quote(new CheckoutCart(List.of(
                new Line(5, 1, 400, "SKU-B", "B", 199), second), 1000, 0),
                "1000001", 100, 200).quoteHash());
    }

    private static CheckoutCart cart(long total, long discount) {
        return new CheckoutCart(List.of(new Line(1, 1, (int) total, "SKU", "Product", (int) total)),
                total, discount);
    }
}
