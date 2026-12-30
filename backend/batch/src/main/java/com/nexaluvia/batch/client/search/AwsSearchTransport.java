package com.nexaluvia.batch.client.search;

import com.nexaluvia.core.client.search.SearchHttpTransport;
import com.nexaluvia.core.client.search.SearchIndexException;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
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
public final class AwsSearchTransport implements SearchHttpTransport, AutoCloseable {
    private final URI endpoint;
    private final CloseableHttpClient httpClient;
    private final RestClient restClient;

    public AwsSearchTransport(URI endpoint, String region, AwsCredentialsProvider credentials) {
        this.endpoint = Objects.requireNonNull(endpoint);
        if (!"https".equals(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null
                || !endpoint.getPath().isEmpty() && !"/".equals(endpoint.getPath())) {
            throw new IllegalArgumentException("Expected an HTTPS OpenSearch origin");
        }
        Objects.requireNonNull(region);
        Objects.requireNonNull(credentials);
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
        if (!path.startsWith("/") || path.startsWith("//")) {
            throw new IllegalArgumentException("Expected a relative OpenSearch path");
        }
        try {
            var request = restClient.method(HttpMethod.valueOf(method)).uri(endpoint.resolve(path))
                    .header("Content-Type", contentType);
            if (!body.isEmpty()) {
                request.body(body.getBytes(StandardCharsets.UTF_8));
            }
            return request.exchange((sent, received) -> new Response(received.getStatusCode().value(),
                    new String(received.getBody().readAllBytes(), StandardCharsets.UTF_8)));
        } catch (ResourceAccessException failure) {
            throw new SearchIndexException("OpenSearch connection failed", true);
        }
    }

    @Override
    public void close() throws java.io.IOException {
        httpClient.close();
    }
}
