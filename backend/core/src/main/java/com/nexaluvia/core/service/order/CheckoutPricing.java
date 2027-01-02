package com.nexaluvia.core.service.order;

import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CheckoutCart;
import com.nexaluvia.core.service.cart.CheckoutCart.Line;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/** Read-only monetary calculation and deterministic quote hash shared with the future order confirmation. */
public final class CheckoutPricing {
    public record PriceChange(String skuCode, String productName, int oldAmount, int newAmount) {}
    public record Quote(long itemTotal, long couponDiscount, int shippingFee, long pointUsed, long payTotal,
            long taxTotal, String quoteHash, List<PriceChange> priceChanges) {}

    private final ShippingPolicy shipping;
    private final int taxRate;

    public CheckoutPricing(ShippingPolicy shipping, int taxRate) {
        if (taxRate < 0 || taxRate > 100) throw new IllegalArgumentException("Invalid tax rate");
        this.shipping = shipping;
        this.taxRate = taxRate;
    }

    public int taxRate() { return taxRate; }

    public Quote quote(CheckoutCart cart, String postalCode, int requestedPoints, int balance) {
        if (requestedPoints < 0) throw new IllegalArgumentException("Points must be nonnegative");
        if (requestedPoints > balance) throw new BusinessException("E3004");
        long discounted = Math.subtractExact(cart.itemTotal(), cart.couponDiscount());
        int shippingFee = shipping.fee(postalCode, discounted);
        long used = Math.min(discounted, requestedPoints);
        long payTotal = Math.addExact(discounted - used, shippingFee);
        long taxTotal = Math.multiplyExact(payTotal, taxRate) / (100L + taxRate);
        String hash = hash(cart.items(), cart.itemTotal(), cart.couponDiscount(), discounted, shippingFee,
                used, payTotal, taxTotal);
        var changes = cart.items().stream().filter(line -> line.priceWhenAdded() != line.amount())
                .map(line -> new PriceChange(line.skuCode(), line.productName(), line.priceWhenAdded(), line.amount()))
                .toList();
        return new Quote(cart.itemTotal(), cart.couponDiscount(), shippingFee, used, payTotal, taxTotal, hash, changes);
    }

    private static String hash(List<Line> items, long... amounts) {
        // Delimited, ASCII numeric input; immutable ordering makes the same quote reproducible at AP0015.
        var material = new StringBuilder();
        items.stream().sorted(Comparator.comparingLong(Line::skuId)).forEach(line -> material
                .append(line.skuId()).append(':').append(line.quantity()).append(':').append(line.amount()).append(';'));
        material.append('|');
        for (long amount : amounts) material.append(amount).append(';');
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(material.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
