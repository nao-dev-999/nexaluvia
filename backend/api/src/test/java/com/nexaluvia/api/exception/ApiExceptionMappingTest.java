package com.nexaluvia.api.exception;

import com.nexaluvia.api.testsupport.ApiMessageTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import jakarta.validation.constraints.Min;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import com.nexaluvia.api.filter.RequestTracingFilter;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.exception.ExternalApiException;
import tools.jackson.databind.json.JsonMapper;

public class ApiExceptionMappingTest {
    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Fixture())
            .setControllerAdvice(new ApiInputExceptionHandler(ApiMessageTestSupport.responses()))
            .addFilters(new RequestTracingFilter()).build();

    @Test
    void mapsBusinessErrorsFromCatalog() throws Exception {
        check("stock", 409, "E1001");
        check("coupon", 422, "E3001");
        check("locked", 423, "E4002");
        check("external-unavailable", 503, "E2002");
        check("unknown-business", 500, "E0007");
    }

    @Test
    void mapsDatabaseAndUnexpectedExceptionsWithoutLeakingDetails() throws Exception {
        check("optimistic", 409, "E0005");
        check("pessimistic", 503, "E0008");
        check("query-timeout", 503, "E0008");
        check("db-down", 503, "E0008");
        check("transaction", 503, "E0008");
        check("constraint", 500, "E0007");
        check("unexpected", 500, "E0007");
        check("uncaught-client", 500, "E0007");
    }

    @Test
    void mapsAuthenticationAndUploadFailure() throws Exception {
        check("auth", 401, "E0002");
        check("upload", 400, "E0001");
    }

    @Test
    void missingRequiredHeaderReturnsFieldCode() throws Exception {
        var response = mvc.perform(get("/required-header")).andReturn().getResponse();
        assertEquals(400, response.getStatus(), response.getContentAsString());
        var field = mapper.readTree(response.getContentAsString()).get("fields").get(0);
        assertEquals("Idempotency-Key", field.get("name").asText());
        assertEquals("V0001", field.get("code").asText());
    }

    @Test
    void directMethodConstraintUsesCommonValidationResponse() throws Exception {
        var response = mvc.perform(get("/positive/0")).andReturn().getResponse();
        assertEquals(400, response.getStatus(), response.getContentAsString());
        var field = mapper.readTree(response.getContentAsString()).get("fields").get(0);
        assertEquals("id", field.get("name").asText());
        assertEquals("V0006", field.get("code").asText());
    }

    private void check(String scenario, int status, String code) throws Exception {
        var response = mvc.perform(get("/failure/" + scenario).header("X-Trace-Id", TRACE))
                .andReturn().getResponse();
        assertEquals(status, response.getStatus(), response.getContentAsString());
        assertEquals(TRACE, response.getHeader("X-Trace-Id"));
        assertEquals("no-store", response.getHeader("Cache-Control"));
        var error = mapper.readTree(response.getContentAsString());
        assertEquals(code, error.get("code").asText());
        assertEquals(TRACE, error.get("traceId").asText());
        assertTrue(error.get("fields").isEmpty());
        assertFalse(response.getContentAsString().contains("sensitive-fixture"));
        assertEquals(4, error.size());
    }

    @RestController
    public static class Fixture {
        @GetMapping("/required-header")
        public String requiredHeader(@RequestHeader("Idempotency-Key") String key) { return "ok"; }

        @GetMapping("/positive/{id}")
        public long positive(@PathVariable("id") @Min(value = 1, message = "V0006") long id) { return id; }

        @GetMapping("/failure/{scenario}")
        public String fail(@PathVariable("scenario") String scenario) {
            throw switch (scenario) {
                case "stock" -> new BusinessException("E1001", "sensitive-fixture");
                case "coupon" -> new BusinessException("E3001");
                case "locked" -> new BusinessException("E4002");
                case "external-unavailable" -> new BusinessException("E2002");
                case "unknown-business" -> new BusinessException("E9999");
                case "optimistic" -> new OptimisticLockingFailureException("sensitive-fixture");
                case "pessimistic" -> new PessimisticLockingFailureException("sensitive-fixture");
                case "query-timeout" -> new QueryTimeoutException("sensitive-fixture");
                case "db-down" -> new DataAccessResourceFailureException("sensitive-fixture");
                case "transaction" -> new CannotCreateTransactionException("sensitive-fixture");
                case "constraint" -> new DataIntegrityViolationException("sensitive-fixture");
                case "auth" -> new BadCredentialsException("sensitive-fixture");
                case "upload" -> new MaxUploadSizeExceededException(10);
                case "uncaught-client" -> new ExternalApiException("test-partner", "test-op",
                        ExternalApiException.Result.NO_RESPONSE, new IllegalStateException("sensitive-fixture"));
                default -> new IllegalStateException("sensitive-fixture");
            };
        }
    }
}
