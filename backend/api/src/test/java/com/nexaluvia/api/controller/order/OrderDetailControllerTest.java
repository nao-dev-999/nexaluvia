package com.nexaluvia.api.controller.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.filter.RequestTracingFilter;
import com.nexaluvia.api.security.SessionPrincipal;
import com.nexaluvia.api.service.order.OrderDetailApplicationService;
import com.nexaluvia.api.service.order.OrderDetailApplicationService.Result;
import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.OrderDetailRepository.*;
import com.nexaluvia.core.service.order.OrderDetailQueryService.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class OrderDetailControllerTest {
    private static final String NO = "2701020000000101";
    private static final Instant NOW = Instant.parse("2027-01-02T00:00:00.999Z");
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Test
    void returnsDocumentedMemberOrderWithJapanTimeAndNullableFields() throws Exception {
        var service = new OrderDetailApplicationService(null, null) {
            @Override public Result detail(long memberId, String orderNo) {
                assertEquals(42, memberId);
                if (!NO.equals(orderNo)) throw new BusinessException("E0004");
                var order = new Order(1, NO, "40", NOW, "Recipient", "Address", null, 100, 0, 0, 0, 100, 9);
                var item = new DetailItem(new Item(2, 3, "Snapshot", 100, 10, 2, true), 1);
                var history = new ReturnDetail(4, "10", NOW, null, List.of(new ReturnItem(4, 2, "Snapshot", 1)));
                return new Result(new Detail(order, List.of(item), new Shipment("10", "TRACK", NOW),
                        false, true, List.of(history)), null);
            }
        };
        var mvc = MockMvcBuilders.standaloneSetup(new OrderDetailController(service))
                .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
                .setMessageConverters(new JacksonJsonHttpMessageConverter(MAPPER))
                .addFilters(new RequestTracingFilter()).build();
        var principal = new SessionPrincipal(42, SessionPrincipal.Realm.MEMBER, null, 1);
        var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities());
        var response = mvc.perform(get("/v1/orders/{id}", NO).principal(auth)).andReturn();
        assertEquals(200, response.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0016", response);
        var body = MAPPER.readTree(response.getResponse().getContentAsString());
        assertEquals("2027-01-02T09:00:00+09:00", body.path("orderedAt").asString());
        assertTrue(body.path("deliveryDate").isNull());
        assertTrue(body.path("deliveryStatus").isNull());
        assertTrue(body.path("returns").get(0).path("refundAmount").isNull());
        assertEquals(1, body.path("items").get(0).path("returnableQuantity").asInt());
        response = mvc.perform(get("/v1/orders/{id}", "missing").principal(auth)).andReturn();
        assertEquals(404, response.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0016", response);
        response = mvc.perform(get("/v1/orders/{id}", NO)).andReturn();
        assertEquals(401, response.getResponse().getStatus());
        new OpenApiContractAssertions().assertResponse("AP0016", response);
    }
}
