package com.nexaluvia.api.controller.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nexaluvia.api.config.InputNormalizationConfiguration;
import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.filter.RequestTracingFilter;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.service.order.CheckoutApplicationService;
import com.nexaluvia.api.service.order.PaymentMethodService;
import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import com.nexaluvia.core.client.payment.PaymentCircuitBreaker;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.CheckoutPricing;
import com.nexaluvia.core.service.order.ShippingPolicy;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

class CheckoutControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private final StubService service = new StubService();
    private final AtomicLong time = new AtomicLong();
    private final PaymentCircuitBreaker circuit = new PaymentCircuitBreaker(time::get, Duration.ofSeconds(30), 5);
    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(InputNormalizationConfiguration.inputNormalizationModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new CheckoutController(service),
            new PaymentMethodController(new PaymentMethodService(new com.nexaluvia.core.client.payment.MockPaymentGateway(true, circuit))))
            .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
            .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
            .addFilters(new RequestTracingFilter()).build();

    @Test void previewUsesMemberOverGuestCookieAndOptionalPoints() throws Exception {
        var principal = new SessionPrincipal(42, SessionPrincipal.Realm.MEMBER, null, 1);
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        var res = mvc.perform(post("/v1/orders/preview").principal(auth).cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingMethodCode\":\"10\",\"postalCode\":\" 1000001 \"}")).andReturn();
        assertEquals(200, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0013", res);
        assertEquals(new CartOwner(42L, null), service.owner);
        assertEquals(0, service.points);
        assertEquals("1000001", service.postalCode);
        res = mvc.perform(post("/v1/orders/preview").cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingMethodCode\":\"10\",\"postalCode\":\"1000001\",\"pointUsed\":500}")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        assertEquals(new CartOwner(null, ID), service.owner);
        assertEquals(500, service.points);
    }

    @Test void validatesRequestFieldsAndDocumentsBusinessErrors() throws Exception {
        var res = mvc.perform(post("/v1/orders/preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingMethodCode\":\"20\",\"postalCode\":\"123\",\"pointUsed\":-1}")).andReturn();
        assertEquals(400, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0013", res);
        assertEquals(mapper.readTree("""
                [{"name":"shippingMethodCode","code":"V0009"},{"name":"postalCode","code":"V0004"},
                  {"name":"pointUsed","code":"V0006"}]
                """), mapper.readTree(res.getResponse().getContentAsString()).path("fields"));
        for (String error : List.of("E1001", "E1003", "E1004", "E1005", "E3001", "E3002", "E3004")) {
            service.error = error;
            res = mvc.perform(post("/v1/orders/preview").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"shippingMethodCode\":\"10\",\"postalCode\":\"1000001\"}")).andReturn();
            assertEquals(error.equals("E1001") ? 409 : 422, res.getResponse().getStatus());
            assertEquals(error, mapper.readTree(res.getResponse().getContentAsString()).path("code").asString());
            new OpenApiContractAssertions().assertResponse("AP0013", res);
        }
    }

    @Test void shippingUsesOptionalCartAndReturnsDatesAsIsoStrings() throws Exception {
        var res = mvc.perform(post("/v1/shipping-options/search").cookie(new Cookie("cartId", "invalid"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"postalCode\":\"1000001\"}")).andReturn();
        assertEquals(200, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0020", res);
        assertEquals(new CartOwner(null, null), service.owner);
        assertEquals("2027-01-04", mapper.readTree(res.getResponse().getContentAsString())
                .path("deliveryDates").get(0).asString());
        res = mvc.perform(post("/v1/shipping-options/search").contentType(MediaType.APPLICATION_JSON)
                .content("{\"postalCode\":\"9000001\"}")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0020", res);
        assertEquals(0, mapper.readTree(res.getResponse().getContentAsString()).path("deliveryDates").size());
        res = mvc.perform(post("/v1/shipping-options/search").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn();
        assertEquals(400, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0020", res);
    }

    @Test void paymentMethodsAreReadOnlyAndReflectCircuitState() throws Exception {
        var res = mvc.perform(get("/v1/payment-methods")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0014", res);
        var item = mapper.readTree(res.getResponse().getContentAsString()).path("items").get(0);
        assertEquals("10", item.path("methodCode").asString());
        assertTrue(item.path("available").asBoolean());
        for (int i = 0; i < 5; i++) circuit.failed(circuit.acquire().orElseThrow());
        res = mvc.perform(get("/v1/payment-methods")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0014", res);
        assertFalse(mapper.readTree(res.getResponse().getContentAsString()).path("items").get(0)
                .path("available").asBoolean());
        time.set(Duration.ofSeconds(30).toNanos());
        mvc.perform(get("/v1/payment-methods")).andReturn();
        assertTrue(circuit.acquire().orElseThrow().probe());
    }

    private static final class StubService extends CheckoutApplicationService {
        CartOwner owner;
        String postalCode;
        int points;
        String error;
        StubService() { super(null, null, null); }
        @Override public CheckoutPricing.Quote preview(CartOwner owner, String postalCode, int points) {
            this.owner = owner;
            this.postalCode = postalCode;
            this.points = points;
            if (error != null) throw new BusinessException(error);
            return new CheckoutPricing.Quote(6600, 660, 0, points, 5940 - points,
                    540, "a".repeat(64), List.of());
        }
        @Override public ShippingPolicy.Options shippingOptions(CartOwner owner, String postalCode) {
            this.owner = owner;
            return new ShippingPolicy(550, 1100, 5000, List.of("900"))
                    .options(postalCode, 0, Instant.parse("2027-01-01T00:00:00Z"));
        }
    }
}
