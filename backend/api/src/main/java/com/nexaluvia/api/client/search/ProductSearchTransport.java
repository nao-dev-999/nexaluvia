package com.nexaluvia.api.client.search;

import com.nexaluvia.core.client.search.SearchHttpTransport;
import com.nexaluvia.core.client.search.SearchIndexException;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.springframework.web.client.RestClientException;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.http.auth.aws.signer.AwsV4HttpSigner;

/** IAM-authenticated Amazon OpenSearch Service transport; no SDK retry or embedded credentials. */
public final class ProductSearchTransport implements SearchHttpTransport, AutoCloseable {
    private final URI endpoint;
    private final CloseableHttpClient httpClient;
    private final RestClient restClient;

    static ProductSearchTransport local() {
        return new ProductSearchTransport(URI.create("http://opensearch:9200"), null, null, true);
    }

    public ProductSearchTransport(URI endpoint, String region, AwsCredentialsProvider credentials) {
        this(endpoint, region, credentials, false);
    }

    private ProductSearchTransport(URI endpoint, String region, AwsCredentialsProvider credentials, boolean local) {
        this.endpoint = Objects.requireNonNull(endpoint);
        if ((!local && !"https".equals(endpoint.getScheme())) || endpoint.getHost() == null
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null
                || !endpoint.getPath().isEmpty() && !"/".equals(endpoint.getPath())) {
            throw new IllegalArgumentException("Expected an HTTPS OpenSearch origin");
        }
        if (!local) {
            Objects.requireNonNull(region);
            Objects.requireNonNull(credentials);
        }
        var pool = PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnTotal(10).setMaxConnPerRoute(10)
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(1))
                        .setTimeToLive(TimeValue.ofMinutes(5)).build()).build();
        this.httpClient = HttpClients.custom().setConnectionManager(pool)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(Timeout.ofMilliseconds(500))
                        .setResponseTimeout(Timeout.ofSeconds(2)).build())
                .disableAutomaticRetries().disableRedirectHandling()
                .evictIdleConnections(TimeValue.ofSeconds(30)).build();
        var signer = AwsV4HttpSigner.create();
        this.restClient = RestClient.builder()
                .requestFactory(new HttpComponentsClientHttpRequestFactory(httpClient))
                .requestInterceptor((request, body, execution) -> {
                    if (local) return execution.execute(request, body);
                    var unsigned = SdkHttpRequest.builder().uri(request.getURI())
                            .method(SdkHttpMethod.valueOf(request.getMethod().name()));
                    request.getHeaders().forEach(unsigned::putHeader);
                    var signed = signer.sign(r -> r.identity(credentials.resolveCredentials())
                            .request(unsigned.build())
                            .payload(() -> new ByteArrayInputStream(body))
                            .putProperty(AwsV4HttpSigner.SERVICE_SIGNING_NAME, "es")
                            .putProperty(AwsV4HttpSigner.REGION_NAME, region));
                    signed.request().headers().forEach((key, values) -> request.getHeaders().put(key, values));
                    return execution.execute(request, body);
                }).build();
    }

    @Override
    public Response execute(String method, String path, String contentType, String body) {
        if (!"POST".equals(method) || !"/products/_search".equals(path)) {
            throw new IllegalArgumentException("Expected a relative OpenSearch path");
        }
        try {
            var request = restClient.method(HttpMethod.valueOf(method)).uri(endpoint.resolve(path))
                    .header("Content-Type", contentType);
            if (!body.isEmpty()) {
                request.body(body.getBytes(StandardCharsets.UTF_8));
            }
            return request.exchange((sent, received) -> new Response(received.getStatusCode().value(),
                    new String(received.getBody().readNBytes(1_048_577), StandardCharsets.UTF_8),
                    received.getHeaders().getFirst("Retry-After")));
        } catch (ResourceAccessException failure) {
            boolean saturated = false;
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.apache.hc.core5.http.ConnectionRequestTimeoutException) {
                    saturated = true;
                    break;
                }
            }
            throw new SearchIndexException("OpenSearch connection failed", !saturated);
        } catch (RestClientException | software.amazon.awssdk.core.exception.SdkClientException failure) {
            throw new SearchIndexException("OpenSearch transport failed", false);
        }
    }

    @Override
    public void close() throws java.io.IOException {
        httpClient.close();
    }
}
