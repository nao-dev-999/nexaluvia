package com.nexaluvia.api.controller.cart;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.nexaluvia.api.config.InputNormalizationConfiguration;
import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.filter.RequestTracingFilter;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.service.cart.CartApplicationService;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.cart.CartView;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

class CartControllerTest {
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final CartOwner OWNER = new CartOwner(null, ID);
    private final StubService service = new StubService();
    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(InputNormalizationConfiguration.inputNormalizationModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new CartController(service))
            .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
            .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
            .addFilters(new RequestTracingFilter()).build();

    @Test void invalidGuestCookieIsEmptyAndMemberIgnoresGuestCookie() throws Exception {
        var noOwner = new CartOwner(null, null);
        service.expectedOwner = noOwner;
        service.view = CartView.empty();
        var res = mvc.perform(get("/v1/cart").cookie(new Cookie("cartId", "1-2-3-4-5"))).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0008", res);
        assertTrue(mapper.readTree(res.getResponse().getContentAsString()).path("cartId").isNull());
        var principal = new SessionPrincipal(42, SessionPrincipal.Realm.MEMBER, null, 1);
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        service.expectedOwner = new CartOwner(42L, null);
        service.view = view();
        res = mvc.perform(get("/v1/cart").principal(auth).cookie(new Cookie("cartId", ID.toString()))).andReturn();
        assertEquals(200, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0008", res);
        assertEquals(new CartOwner(42L, null), service.lastOwner);
    }

    @Test void addSetsSecureCookieOnlyForNewGuestCart() throws Exception {
        service.expectedOwner = new CartOwner(null, null);
        service.view = view();
        service.newGuest = true;
        var res = mvc.perform(post("/v1/cart/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"skuCode\":\" SKU-1 \",\"quantity\":2}")).andReturn();
        assertEquals(201, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0009", res);
        String cookie = res.getResponse().getHeader("Set-Cookie");
        assertTrue(cookie.contains("cartId=" + ID));
        assertTrue(cookie.contains("Max-Age=2592000"));
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("Secure") && cookie.contains("SameSite=Lax"));
        service.expectedOwner = OWNER;
        service.newGuest = false;
        res = mvc.perform(post("/v1/cart/items").cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"skuCode\":\"SKU-1\",\"quantity\":2}")).andReturn();
        assertEquals(201, res.getResponse().getStatus());
        assertNull(res.getResponse().getHeader("Set-Cookie"));
    }

    @Test void changeAndDeleteReturnSharedContractAndInvalidIds404() throws Exception {
        service.expectedOwner = OWNER;
        service.view = view();
        var res = mvc.perform(patch("/v1/cart/items/1").cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0010", res);
        service.view = new CartView(ID, List.of(), 0, 0, null, null);
        res = mvc.perform(delete("/v1/cart/items/1").cookie(new Cookie("cartId", ID.toString()))).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0011", res);
        for (var bad : List.of("abc", "0", "-1", "999999999999999999999")) {
            res = mvc.perform(delete("/v1/cart/items/" + bad)).andReturn();
            assertEquals(404, res.getResponse().getStatus());
            new OpenApiContractAssertions().assertResponse("AP0011", res);
        }
    }

    @Test void validationAndBusinessErrorsUseStandardCodes() throws Exception {
        var res = mvc.perform(post("/v1/cart/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"skuCode\":\" \",\"quantity\":100}")).andReturn();
        assertEquals(400, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0009", res);
        assertEquals(mapper.readTree("[{\"name\":\"skuCode\",\"code\":\"V0001\"},{\"name\":\"quantity\",\"code\":\"V0006\"}]"),
                mapper.readTree(res.getResponse().getContentAsString()).path("fields"));
        service.expectedOwner = OWNER;
        service.error = "E1003";
        res = mvc.perform(post("/v1/cart/items").cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"skuCode\":\"SKU-1\",\"quantity\":1}")).andReturn();
        assertEquals(422, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0009", res);
    }

    @Test void couponRequiresMemberAndSupportsBlankRemovalWithIndividualResponseContract() throws Exception {
        var principal = new SessionPrincipal(42, SessionPrincipal.Realm.MEMBER, null, 1);
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        service.expectedOwner = new CartOwner(42L, null);
        service.view = view();
        var res = mvc.perform(post("/v1/cart/coupon").principal(auth).cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"couponCode\":\" WINTER10 \"}")).andReturn();
        assertEquals(200, res.getResponse().getStatus(), res.getResponse().getContentAsString());
        new OpenApiContractAssertions().assertResponse("AP0012", res);
        assertEquals("WINTER10", service.couponCode);
        assertFalse(mapper.readTree(res.getResponse().getContentAsString()).path("items").get(0).has("isReturnable"));
        res = mvc.perform(post("/v1/cart/coupon").principal(auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"couponCode\":\" \"}")).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        assertNull(service.couponCode);
        res = mvc.perform(post("/v1/cart/coupon").principal(auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"couponCode\":\"invalid!\"}")).andReturn();
        assertEquals(400, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0012", res);
        res = mvc.perform(post("/v1/cart/coupon").cookie(new Cookie("cartId", ID.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn();
        assertEquals(401, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0012", res);
        service.error = "E3003";
        res = mvc.perform(post("/v1/cart/coupon").principal(auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"couponCode\":\"WINTER10\"}")).andReturn();
        assertEquals(409, res.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0012", res);
    }

    private static final class StubService extends CartApplicationService {
        CartOwner expectedOwner;
        CartOwner lastOwner;
        CartView view;
        boolean newGuest;
        String error;
        String couponCode;
        StubService() { super(null, null, null); }
        @Override public CartView get(CartOwner owner) {
            lastOwner = owner;
            assertEquals(expectedOwner, owner);
            return view;
        }
        @Override public Result applyCoupon(CartOwner owner, String couponCode) {
            assertEquals(expectedOwner, owner);
            this.couponCode = couponCode;
            if (error != null) throw new BusinessException(error);
            return new Result(view, false);
        }
        @Override public Result add(CartOwner owner, String code, int qty) {
            assertEquals(expectedOwner, owner);
            assertEquals("SKU-1", code);
            if (error != null) throw new BusinessException(error);
            assertEquals(2, qty);
            return new Result(view, newGuest);
        }
        @Override public Result change(CartOwner owner, long id, int qty) {
            assertEquals(expectedOwner, owner);
            assertEquals(1, id);
            assertEquals(2, qty);
            return new Result(view, false);
        }
        @Override public Result delete(CartOwner owner, long id) {
            assertEquals(expectedOwner, owner);
            assertEquals(1, id);
            return new Result(view, false);
        }
    }

    private static CartView view() {
        return new CartView(ID, List.of(new CartView.Item(1, "SKU-1", "Test product", null, null, null,
                3300, 2, true, null, true)), 6600, 0, null, null);
    }
}
