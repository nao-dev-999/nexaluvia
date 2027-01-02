package com.nexaluvia.api.controller.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.nexaluvia.api.config.InputNormalizationConfiguration;
import com.nexaluvia.api.contract.OpenApiContractAssertions;
import com.nexaluvia.api.exception.ApiInputExceptionHandler;
import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import com.nexaluvia.api.filter.RequestTracingFilter;
import com.nexaluvia.api.service.order.OrderConfirmationApplicationService;
import com.nexaluvia.api.service.order.OrderRequestValidator;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Result;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class OrderConfirmationControllerTest {
    private static final String COOKIE = "00000000-0000-4000-8000-000000000001";

    @Test
    void documents201AndPaymentFailure() throws Exception {
        var service = new OrderConfirmationApplicationService(null, null, null, null) {
            @Override public Result confirm(CartOwner owner, String key, OrderRequestValidator.Request request) {
                assertEquals(COOKIE, owner.guestCartId().toString());
                assertEquals("key", key);
                if ("decline".equals(request.paymentToken())) throw new BusinessException("E2001");
                return new Result("2701020000000101", "20", 550, null);
            }
        };
        var mapper = JsonMapper.builder().addModule(InputNormalizationConfiguration.inputNormalizationModule()).build();
        var mvc = MockMvcBuilders.standaloneSetup(new OrderConfirmationController(service))
                .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
                .setMessageConverters(new JacksonJsonHttpMessageConverter(mapper))
                .addFilters(new RequestTracingFilter()).build();
        for (String token : new String[]{"success", "decline"}) {
            var result = mvc.perform(post("/v1/orders").header("Idempotency-Key", "key")
                    .cookie(new Cookie("cartId", COOKIE)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"paymentToken\":\"" + token + "\"}")).andReturn();
            assertEquals("success".equals(token) ? 201 : 422, result.getResponse().getStatus());
            new OpenApiContractAssertions().assertResponse("AP0015", result);
        }
    }
}
