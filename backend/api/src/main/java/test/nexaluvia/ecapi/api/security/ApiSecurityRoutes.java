package test.nexaluvia.ecapi.api.security;

import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/** Method-specific allowlist of current API contracts; a route is not proof of implementation. */
public final class ApiSecurityRoutes {

    public enum Access {
        PUBLIC, MEMBER, ADMIN, MEMBER_OR_ADMIN, WEBHOOK
    }

    public record Route(String apiId, HttpMethod method, String path, Access access, RequestMatcher matcher) {}

    private static final List<Route> ROUTES = List.of(
            route("AP0001", HttpMethod.GET, "/v1/products", Access.PUBLIC),
            route("AP0002", HttpMethod.GET, "/v1/products/{id}", Access.PUBLIC),
            route("AP0003", HttpMethod.GET, "/v1/categories", Access.PUBLIC),
            route("AP0008", HttpMethod.GET, "/v1/cart", Access.PUBLIC),
            route("AP0009", HttpMethod.POST, "/v1/cart/items", Access.PUBLIC),
            route("AP0010", HttpMethod.PATCH, "/v1/cart/items/{id}", Access.PUBLIC),
            route("AP0011", HttpMethod.DELETE, "/v1/cart/items/{id}", Access.PUBLIC),
            route("AP0012", HttpMethod.POST, "/v1/cart/coupon", Access.MEMBER),
            route("AP0013", HttpMethod.POST, "/v1/orders/preview", Access.PUBLIC),
            route("AP0014", HttpMethod.GET, "/v1/payment-methods", Access.PUBLIC),
            route("AP0015", HttpMethod.POST, "/v1/orders", Access.PUBLIC),
            route("AP0016", HttpMethod.GET, "/v1/orders/{id}", Access.MEMBER),
            route("AP0017", HttpMethod.POST, "/v1/orders/{id}/cancel", Access.MEMBER),
            route("AP0018", HttpMethod.POST, "/v1/orders/{id}/returns", Access.MEMBER),
            route("AP0019", HttpMethod.POST, "/v1/webhooks/payment", Access.WEBHOOK),
            route("AP0020", HttpMethod.POST, "/v1/shipping-options/search", Access.PUBLIC),
            route("AP0021", HttpMethod.POST, "/v1/members", Access.PUBLIC),
            route("AP0022", HttpMethod.POST, "/v1/members/verify", Access.PUBLIC),
            route("AP0023", HttpMethod.POST, "/v1/auth/login", Access.PUBLIC),
            route("AP0024", HttpMethod.POST, "/v1/auth/logout", Access.MEMBER_OR_ADMIN),
            route("AP0025", HttpMethod.POST, "/v1/auth/refresh", Access.MEMBER_OR_ADMIN),
            route("AP0026", HttpMethod.POST, "/v1/auth/password-reset-requests", Access.PUBLIC),
            route("AP0027", HttpMethod.POST, "/v1/auth/password-resets", Access.PUBLIC),
            route("AP0028", HttpMethod.GET, "/v1/members/me", Access.MEMBER),
            route("AP0029", HttpMethod.DELETE, "/v1/members/me", Access.MEMBER),
            route("AP0030", HttpMethod.PATCH, "/v1/members/me", Access.MEMBER),
            route("AP0031", HttpMethod.GET, "/v1/members/me/orders", Access.MEMBER),
            route("AP0032", HttpMethod.GET, "/v1/members/me/addresses", Access.MEMBER),
            route("AP0033", HttpMethod.POST, "/v1/members/me/addresses", Access.MEMBER),
            route("AP0034", HttpMethod.PATCH, "/v1/members/me/addresses/{id}", Access.MEMBER),
            route("AP0035", HttpMethod.DELETE, "/v1/members/me/addresses/{id}", Access.MEMBER),
            route("AP0036", HttpMethod.GET, "/v1/members/me/benefits", Access.MEMBER),
            route("AP0037", HttpMethod.GET, "/v1/admin/products", Access.ADMIN),
            route("AP0038", HttpMethod.GET, "/v1/admin/products/{id}", Access.ADMIN),
            route("AP0040", HttpMethod.PATCH, "/v1/admin/products/{id}", Access.ADMIN),
            route("AP0041", HttpMethod.POST, "/v1/admin/products/import", Access.ADMIN),
            route("AP0042", HttpMethod.POST, "/v1/admin/categories", Access.ADMIN),
            route("AP0043", HttpMethod.PATCH, "/v1/admin/categories/{id}", Access.ADMIN),
            route("AP0044", HttpMethod.GET, "/v1/admin/inventories", Access.ADMIN),
            route("AP0045", HttpMethod.PATCH, "/v1/admin/inventories/{sku}", Access.ADMIN),
            route("AP0046", HttpMethod.GET, "/v1/admin/prices", Access.ADMIN),
            route("AP0047", HttpMethod.PUT, "/v1/admin/prices/{sku}", Access.ADMIN),
            route("AP0048", HttpMethod.GET, "/v1/admin/orders", Access.ADMIN),
            route("AP0049", HttpMethod.GET, "/v1/admin/orders/{id}", Access.ADMIN),
            route("AP0050", HttpMethod.PATCH, "/v1/admin/orders/{id}/status", Access.ADMIN),
            route("AP0051", HttpMethod.POST, "/v1/admin/orders/{id}/cancel", Access.ADMIN),
            route("AP0052", HttpMethod.PATCH, "/v1/admin/returns/{id}", Access.ADMIN),
            route("AP0053", HttpMethod.POST, "/v1/admin/members/search", Access.ADMIN),
            route("AP0054", HttpMethod.GET, "/v1/admin/members/{id}", Access.ADMIN),
            route("AP0055", HttpMethod.GET, "/v1/admin/coupons", Access.ADMIN),
            route("AP0056", HttpMethod.PUT, "/v1/admin/coupons/{id}", Access.ADMIN),
            route("AP0059", HttpMethod.GET, "/v1/admin/users", Access.ADMIN),
            route("AP0060", HttpMethod.PUT, "/v1/admin/users/{id}", Access.ADMIN),
            route("AP0061", HttpMethod.POST, "/v1/orders/guest/search", Access.PUBLIC),
            route("AP0062", HttpMethod.POST, "/v1/admin/prices/import", Access.ADMIN),
            route("AP0063", HttpMethod.POST, "/v1/admin/orders/hold", Access.ADMIN),
            route("AP0066", HttpMethod.PATCH, "/v1/admin/orders/{id}/shipping-address", Access.ADMIN),
            route("AP0067", HttpMethod.GET, "/v1/admin/imports/{runId}", Access.ADMIN),
            route("AP0068", HttpMethod.POST, "/v1/admin/orders/{id}/returns", Access.ADMIN),
            route("HEALTH", HttpMethod.GET, "/health", Access.PUBLIC));

    private ApiSecurityRoutes() {}

    public static List<Route> all() {
        return ROUTES;
    }

    public static RequestMatcher[] matchers(Access access) {
        return ROUTES.stream()
                .filter(route -> route.access() == access)
                .map(Route::matcher)
                .toArray(RequestMatcher[]::new);
    }

    private static Route route(String apiId, HttpMethod method, String path, Access access) {
        return new Route(apiId, method, path, access,
                PathPatternRequestMatcher.withDefaults().matcher(method, path));
    }
}
