package com.nexaluvia.api.security;

import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import com.nexaluvia.api.security.ratelimit.RateLimitBackend;
import com.nexaluvia.api.security.ratelimit.RedisRateLimiter;
import com.nexaluvia.api.filter.RateLimitFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import com.nexaluvia.api.exception.ApiErrorCode;
import com.nexaluvia.api.exception.ApiErrorResponses;
import com.nexaluvia.api.exception.FilterErrorResponseWriter;
import com.nexaluvia.api.filter.KnownRouteFilter;
import com.nexaluvia.api.filter.ConcurrencyLimitFilter;
import com.nexaluvia.api.filter.ScreenMaintenanceFilter;
import com.nexaluvia.api.filter.AccessLogFilter;
import com.nexaluvia.api.filter.LoginUserLogFilter;
import com.nexaluvia.api.filter.RequestTracingFilter;
import tools.jackson.databind.json.JsonMapper;

import static com.nexaluvia.api.security.ApiSecurityRoutes.Access.*;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig {

    private static final String MEMBER_AUTHORITY = "ROLE_MEMBER";
    private static final String[] ADMIN_AUTHORITIES = {
        "ROLE_SYSTEM_ADMIN", "ROLE_PRODUCT_MANAGER", "ROLE_ORDER_MANAGER", "ROLE_SUPPORT"
    };
    private static final String[] MEMBER_OR_ADMIN_AUTHORITIES = {
        MEMBER_AUTHORITY, "ROLE_SYSTEM_ADMIN", "ROLE_PRODUCT_MANAGER", "ROLE_ORDER_MANAGER", "ROLE_SUPPORT"
    };

    // No accounts or authentication providers exist yet. Suppresses Boot's default user
    // and rejects attempts until the actual authentication implementation replaces it.
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new ProviderNotFoundException("Authentication provider not configured");
        };
    }

    @Bean
    FilterErrorResponseWriter filterErrorResponseWriter(JsonMapper mapper, ApiErrorResponses responses) {
        return new FilterErrorResponseWriter(mapper, responses);
    }

    @Bean(destroyMethod = "close")
    RedisRateLimiter redisRateLimiter(ObjectProvider<RedisConnectionFactory> redis) {
        return new RedisRateLimiter(redis);
    }

    @Bean
    Semaphore apiRequestSlots(@Value("${nexaluvia.api.max-concurrent-requests}") int maxConcurrentRequests) {
        if (maxConcurrentRequests <= 0) {
            throw new IllegalArgumentException("Maximum concurrent API requests must be positive");
        }
        return new Semaphore(maxConcurrentRequests);
    }

    @Bean
    @Order(1)
    SecurityFilterChain webhookSecurity(HttpSecurity http, FilterErrorResponseWriter errors,
            RateLimitBackend rateLimiter, @Qualifier("apiRequestSlots") Semaphore requestSlots) throws Exception {
        common(http, errors, rateLimiter, requestSlots);
        return http
                .securityMatcher(PathPatternRequestMatcher.withDefaults().matcher("/v1/webhooks/**"))
                .securityContext(context -> context
                        .requireExplicitSave(true)
                        .securityContextRepository(new NullSecurityContextRepository()))
                // AP0019 remains closed until webhook signature verification exists.
                .authorizeHttpRequests(auth -> auth.anyRequest().denyAll())
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http, FilterErrorResponseWriter errors,
            ObjectProvider<StringRedisTemplate> redis, RateLimitBackend rateLimiter,
            @Value("${NEXALUVIA_SCREEN_MAINTENANCE_ENABLED:false}") boolean screenMaintenance,
            @Qualifier("apiRequestSlots") Semaphore requestSlots) throws Exception {
        common(http, errors, rateLimiter, requestSlots);
        if (screenMaintenance) {
            http.addFilterAfter(new ScreenMaintenanceFilter(
                    () -> "1".equals(redis.getObject().opsForValue().get(ScreenMaintenanceFilter.KEY)), errors),
                    ConcurrencyLimitFilter.class);
        }
        return http
                .securityContext(context -> context
                        .requireExplicitSave(true)
                        .securityContextRepository(new HttpSessionSecurityContextRepository()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(ApiSecurityRoutes.matchers(PUBLIC)).permitAll()
                        .requestMatchers(ApiSecurityRoutes.matchers(MEMBER)).hasAuthority(MEMBER_AUTHORITY)
                        .requestMatchers(ApiSecurityRoutes.matchers(ADMIN)).hasAnyAuthority(ADMIN_AUTHORITIES)
                        .requestMatchers(ApiSecurityRoutes.matchers(MEMBER_OR_ADMIN))
                        .hasAnyAuthority(MEMBER_OR_ADMIN_AUTHORITIES)
                        .anyRequest().denyAll())
                .build();
    }

    private void common(HttpSecurity http, FilterErrorResponseWriter errors, RateLimitBackend rateLimiter,
            Semaphore requestSlots) throws Exception {
        // The API is intended to be reached through a BFF; origin/CSRF checks belong there.
        // Do not expose cookie-authenticated API endpoints directly to browsers.
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .rememberMe(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.NEVER))
                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint((request, response, exception) ->
                                errors.write(request, response, ApiErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((request, response, exception) ->
                                errors.write(request, response, ApiErrorCode.FORBIDDEN)))
                .addFilterBefore(new KnownRouteFilter(errors), SecurityContextHolderFilter.class)
                .addFilterAfter(new ConcurrencyLimitFilter(requestSlots, errors), KnownRouteFilter.class)
                .addFilterBefore(new AccessLogFilter(), KnownRouteFilter.class)
                .addFilterBefore(new RequestTracingFilter(), AccessLogFilter.class)
                .addFilterAfter(new SessionRealmFilter(errors), SecurityContextHolderFilter.class)
                .addFilterAfter(new LoginUserLogFilter(), SessionRealmFilter.class)
                .addFilterAfter(new RateLimitFilter(rateLimiter, errors), LoginUserLogFilter.class);
    }
}
