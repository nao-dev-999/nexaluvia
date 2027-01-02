package com.nexaluvia.api.service.order;

import com.nexaluvia.api.exception.ApiErrorResponse.FieldViolation;
import com.nexaluvia.api.exception.ApiValidationException;
import com.nexaluvia.core.entity.CustomerOrder;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Input;
import com.nexaluvia.core.service.order.OrderPolicy;
import com.nexaluvia.core.service.order.ShippingPolicy;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("database")
public class OrderRequestValidator {
    public record Request(String quoteHash, String recipientName, String postalCode, String shipAddress,
            String shipPhone, @Email(message = "V0003") String contactEmail, String shippingMethodCode, String deliveryDate,
            String deliverySlotCode, String methodCode, String paymentToken, Integer pointUsed,
            Boolean termsAgreed, String termsVersion) {
        @Override public String toString() { return "OrderConfirmationRequest[redacted]"; }
    }

    private final ShippingPolicy shipping;
    private final OrderPolicy policy;
    private final Validator validator;

    public OrderRequestValidator(ShippingPolicy shipping, OrderPolicy policy, Validator validator) {
        this.shipping = shipping;
        this.policy = policy;
        this.validator = validator;
    }

    public Input validate(CartOwner owner, String key, Request request, Instant now) {
        var errors = new ArrayList<FieldViolation>();
        boolean guest = owner.memberId() == null;
        key = clean(key);
        String hash = clean(request.quoteHash());
        String name = clean(request.recipientName());
        String postal = digits(request.postalCode());
        String address = clean(request.shipAddress());
        String phone = digits(request.shipPhone());
        String email = guest ? clean(request.contactEmail()) : null;
        String method = clean(request.shippingMethodCode());
        String dateText = clean(request.deliveryDate());
        String slot = clean(request.deliverySlotCode());
        if (slot == null) slot = "00";
        String payment = clean(request.methodCode());
        String token = clean(request.paymentToken());
        int points = request.pointUsed() == null ? 0 : request.pointUsed();
        String terms = guest ? clean(request.termsVersion()) : null;

        add(errors, "Idempotency-Key", required(key, 64));
        add(errors, "quoteHash", hash == null ? "V0001" : null);
        add(errors, "recipientName", required(name, 80));
        add(errors, "postalCode", postal == null ? "V0001" : postal.matches("[0-9]{7}") ? null : "V0004");
        String addressError = required(address, 310);
        add(errors, "shipAddress", addressError != null ? addressError
                : OrderPolicy.prefecture(address) == null ? "V0010" : null);
        add(errors, "shipPhone", phone == null ? "V0001" : phone.matches("[0-9]{10,11}") ? null : "V0005");
        if (guest) {
            String emailError = required(email, 254);
            add(errors, "contactEmail", emailError != null ? emailError
                    : validator.validateValue(Request.class, "contactEmail", email).isEmpty() ? null : "V0003");
        }
        add(errors, "shippingMethodCode", "10".equals(method) ? null : "V0009");
        boolean remote = postal != null && postal.matches("[0-9]{7}") && shipping.remote(postal);
        LocalDate date = null;
        if (dateText != null) {
            try {
                if (!dateText.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeParseException("Invalid date", "", 0);
                date = LocalDate.parse(dateText);
                LocalDate today = now.atZone(OrderPolicy.JAPAN).toLocalDate();
                if (remote || date.isBefore(today.plusDays(3)) || date.isAfter(today.plusDays(10))) {
                    add(errors, "deliveryDate", "V0011");
                }
            } catch (DateTimeParseException failure) {
                add(errors, "deliveryDate", "V0011");
            }
        }
        add(errors, "deliverySlotCode", (!List.of("00", "10", "20", "30", "40", "50").contains(slot)
                || remote && !"00".equals(slot)) ? "V0009" : null);
        add(errors, "methodCode", "10".equals(payment) || "20".equals(payment) ? null : "V0009");
        add(errors, "paymentToken", "10".equals(payment) && (token == null || token.length() > 255) ? "V0009" : null);
        add(errors, "pointUsed", points < 0 || points > 9_999_999 || guest && points != 0 ? "V0006" : null);
        if (guest) {
            add(errors, "termsAgreed", Boolean.TRUE.equals(request.termsAgreed()) ? null : "V0009");
            add(errors, "termsVersion", terms == null ? "V0001" : !policy.termsCurrent(terms) ? "V0009" : null);
        }
        if (!errors.isEmpty()) throw new ApiValidationException(errors);
        return new Input(key, hash, new CustomerOrder.Shipping(name, postal, address, phone, method, date, slot),
                email, payment, points, terms);
    }

    private static String clean(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String digits(String value) {
        String trimmed = clean(value);
        if (trimmed == null) return null;
        StringBuilder result = new StringBuilder();
        for (char c : trimmed.toCharArray()) {
            if (c == '-' || c == '－' || c == '‐' || c == '−') continue;
            result.append(c >= '０' && c <= '９' ? (char) (c - '０' + '0') : c);
        }
        return result.isEmpty() ? null : result.toString();
    }

    private static String required(String value, int max) {
        return value == null ? "V0001" : value.length() > max ? "V0002" : null;
    }

    private static void add(List<FieldViolation> fields, String name, String code) {
        if (code != null) fields.add(new FieldViolation(name, code));
    }
}
