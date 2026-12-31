package com.nexaluvia.api.client.search;

import com.nexaluvia.core.client.search.OpenSearchProductClient;
import com.nexaluvia.core.client.search.ProductSearchClient;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.providers.DefaultAwsRegionProviderChain;

@Configuration(proxyBeanMethods = false)
@Profile("database")
class ProductSearchConfiguration {
    @Bean(destroyMethod = "close")
    @Profile("local-development")
    ProductSearchTransport localProductSearchTransport() {
        return ProductSearchTransport.local();
    }

    @Bean(destroyMethod = "close")
    @Profile("!local-development")
    ProductSearchTransport awsProductSearchTransport(@Value("${NEXALUVIA_OPENSEARCH_HOST}") String host) {
        String endpoint = host.startsWith("https://") ? host : "https://" + host;
        return new ProductSearchTransport(URI.create(endpoint),
                DefaultAwsRegionProviderChain.builder().build().getRegion().id(),
                DefaultCredentialsProvider.builder().build());
    }

    @Bean
    ProductSearchClient productSearchClient(ProductSearchTransport transport) {
        return new OpenSearchProductClient(transport);
    }
}
