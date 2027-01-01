package com.nexaluvia.api.exception;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.nexaluvia.api.filter.RequestTracingFilter;

class ApiInputExceptionHandlerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
            .addFilters(new RequestTracingFilter())
            .build();

    @Test
    void invalidNumericPathReturns400WithFieldAndTrace() throws Exception {
        String traceId = "a".repeat(32);
        MockHttpServletResponse response = mvc.perform(get("/test/secret")
                .header(RequestTracingFilter.HEADER, traceId)).andReturn().getResponse();

        assertEquals(400, response.getStatus());
        assertEquals(traceId, response.getHeader(RequestTracingFilter.HEADER));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        String body = response.getContentAsString();
        assertTrue(body.contains("\"code\":\"E0001\""));
        assertTrue(body.contains("\"name\":\"id\""));
        assertTrue(body.contains("\"code\":\"V0006\""));
        assertTrue(body.contains(traceId));
        assertFalse(body.contains("secret"));
    }

    @Test
    void invalidDateReturnsV0013() throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/test/date/not-a-date"))
                .andReturn().getResponse();
        assertEquals(400, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"code\":\"E0001\""));
        assertTrue(response.getContentAsString().contains("\"code\":\"V0013\""));
    }

    @Test
    void invalidBooleanReturnsV0009() throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/test/flag/invalid"))
                .andReturn().getResponse();
        assertEquals(400, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"code\":\"E0001\""));
        assertTrue(response.getContentAsString().contains("\"code\":\"V0009\""));
    }

    @Test
    void malformedJsonReturnsEmptyFieldsAndGeneratedTrace() throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/test")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":")).andReturn().getResponse();

        assertEquals(400, response.getStatus());
        String traceId = response.getHeader(RequestTracingFilter.HEADER);
        assertTrue(traceId.matches("[a-z0-9]{32}"));
        String body = response.getContentAsString();
        assertTrue(body.contains("\"code\":\"E0001\""));
        assertTrue(body.contains("\"fields\":[]"));
        assertTrue(body.contains(traceId));
    }

    @Test
    void validNumericPathStillSucceeds() throws Exception {
        assertEquals(200, mvc.perform(get("/test/12")).andReturn().getResponse().getStatus());
    }

    @RestController
    static class TestController {
        @GetMapping("/test/{id}")
        long getValue(@PathVariable("id") long id) {
            return id;
        }

        @GetMapping("/test/date/{date}")
        String getDate(@PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
            return date.toString();
        }

        @GetMapping("/test/flag/{flag}")
        boolean getFlag(@PathVariable("flag") boolean flag) {
            return flag;
        }

        @PostMapping("/test")
        Body postValue(@RequestBody Body body) {
            return body;
        }
    }

    record Body(String value) {}
}
