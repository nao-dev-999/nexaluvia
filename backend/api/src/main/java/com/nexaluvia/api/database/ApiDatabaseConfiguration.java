package com.nexaluvia.api.database;

import java.time.Duration;
import java.util.Map;
import javax.sql.DataSource;
import com.nexaluvia.core.component.SqlLoggingDataSource;
import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.repository.CartRepository;
import com.nexaluvia.core.repository.CartItemRepository;
import com.nexaluvia.core.repository.CartCatalogRepository;
import com.nexaluvia.core.repository.CouponRepository;
import com.nexaluvia.core.service.cart.CartReadService;
import com.nexaluvia.core.service.cart.CartMutationService;
import org.springframework.context.annotation.Import;
import com.nexaluvia.core.repository.CategoryRepository;
import com.nexaluvia.core.repository.InventoryRepository;
import com.nexaluvia.core.repository.PriceRepository;
import com.nexaluvia.core.repository.ProductImageRepository;
import com.nexaluvia.core.repository.ProductRepository;
import com.nexaluvia.core.repository.ProductSearchFallbackRepository;
import com.nexaluvia.core.repository.SkuRepository;
import com.nexaluvia.core.service.catalog.ProductReadService;
import com.nexaluvia.core.service.catalog.ProductSearchFallbackService;
import java.time.Clock;
import com.nexaluvia.core.service.CategoryQueryService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import jakarta.persistence.EntityManagerFactory;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@Profile("database")
@EnableConfigurationProperties(ApiDatabaseProperties.class)
@EnableScheduling
@EnableTransactionManagement
@Import(OperationAuditContext.class)
@EnableJpaRepositories(basePackages = "com.nexaluvia.core.repository")
class ApiDatabaseConfiguration {
    @Bean(destroyMethod = "close")
    @Profile("!local-development")
    SecretsManagerClient databaseSecrets() {
        return SecretsManagerClient.builder().overrideConfiguration(c -> c
                .apiCallTimeout(Duration.ofSeconds(3)).apiCallAttemptTimeout(Duration.ofSeconds(2))).build();
    }

    @Bean(destroyMethod = "close")
    @Profile("!local-development")
    HikariDataSource writerPool(ApiDatabaseProperties properties, @Value("${DB_SECRET_ID}") String secret,
            SecretsManagerClient databaseSecrets, JsonMapper mapper) {
        return pool("writer", properties.writer().maximumPoolSize(), false,
                new RotatingPostgresDataSource(properties.writer().host(), secret, databaseSecrets, mapper),
                properties.hikari());
    }

    @Bean(destroyMethod = "close")
    @Profile("!local-development")
    HikariDataSource readerPool(ApiDatabaseProperties properties, @Value("${DB_SECRET_ID}") String secret,
            SecretsManagerClient databaseSecrets, JsonMapper mapper) {
        return pool("reader", properties.reader().maximumPoolSize(), true,
                new RotatingPostgresDataSource(properties.reader().host(), secret, databaseSecrets, mapper),
                properties.hikari());
    }

    @Bean(name = "writerPool", destroyMethod = "close")
    @Profile("local-development")
    HikariDataSource localWriterPool(ApiDatabaseProperties properties, @Value("${LOCAL_DB_PASSWORD}") String password) {
        return pool("writer", properties.writer().maximumPoolSize(), false, localSource(password), properties.hikari());
    }

    @Bean(name = "readerPool", destroyMethod = "close")
    @Profile("local-development")
    HikariDataSource localReaderPool(ApiDatabaseProperties properties, @Value("${LOCAL_DB_PASSWORD}") String password) {
        return pool("reader", properties.reader().maximumPoolSize(), true, localSource(password), properties.hikari());
    }

    static DataSource localSource(String password) {
        if (password.isBlank()) {
            throw new IllegalArgumentException("Local database password is required");
        }
        // Fixed Compose-only destination; never fall back to AWS credentials or a deployed host.
        return new DriverManagerDataSource("jdbc:postgresql://postgres:5432/nexaluvia?sslmode=disable",
                "ec_migration", password);
    }

    static HikariDataSource pool(String name, int size, boolean readOnly, DataSource source,
            ApiDatabaseProperties.Hikari settings) {
        return new HikariDataSource(poolConfig(name, size, readOnly, source, settings));
    }

    static HikariConfig poolConfig(String name, int size, boolean readOnly, DataSource source,
            ApiDatabaseProperties.Hikari settings) {
        if (size <= 0) {
            throw new IllegalArgumentException("Pool size must be positive");
        }
        var config = new HikariConfig();
        config.setPoolName(name);
        config.setDataSource(source);
        config.setMaximumPoolSize(size);
        config.setMinimumIdle(size);
        config.setConnectionTimeout(settings.connectionTimeout().toMillis());
        config.setValidationTimeout(settings.validationTimeout().toMillis());
        config.setMaxLifetime(settings.maxLifetime().toMillis());
        config.setKeepaliveTime(settings.keepaliveTime().toMillis());
        config.setLeakDetectionThreshold(settings.leakDetectionThreshold().toMillis());
        config.setReadOnly(readOnly);
        return config;
    }

    @Bean
    @Primary
    DataSource dataSource(@Qualifier("writerPool") HikariDataSource writer,
            @Qualifier("readerPool") HikariDataSource reader) {
        var routing = new AbstractRoutingDataSource() {
            @Override
            protected Object determineCurrentLookupKey() {
                return CustomerReadRouting.readerSelected() ? "reader" : "writer";
            }
        };
        routing.setTargetDataSources(Map.of("writer", writer, "reader", reader));
        routing.setDefaultTargetDataSource(writer);
        routing.setLenientFallback(false);
        routing.afterPropertiesSet();
        return new SqlLoggingDataSource(routing);
    }

    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory(@Qualifier("dataSource") DataSource source,
            @Value("${spring.jpa.hibernate.ddl-auto}") String ddlAuto) {
        // Flyway owns schema changes; never let Hibernate create, update, or drop it.
        if (!"validate".equals(ddlAuto)) {
            throw new IllegalArgumentException("JPA ddl-auto must be validate");
        }
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(source);
        factory.setPackagesToScan("com.nexaluvia.core.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", ddlAuto));
        return factory;
    }

    @Bean
    JpaTransactionManager transactionManager(EntityManagerFactory factory) {
        return new JpaTransactionManager(factory);
    }

    @Bean
    CategoryQueryService categoryQueryService(CategoryRepository repository) {
        return new CategoryQueryService(repository);
    }

    @Bean
    ProductReadService productReadService(ProductRepository products, ProductImageRepository images,
            SkuRepository skus, PriceRepository prices, InventoryRepository inventories) {
        return new ProductReadService(products, images, skus, prices, inventories, Clock.systemUTC());
    }

    @Bean
    ProductSearchFallbackService productSearchFallbackService(@Qualifier("dataSource") DataSource source) {
        return new ProductSearchFallbackService(new ProductSearchFallbackRepository(source), Clock.systemUTC());
    }

    @Bean
    CartReadService cartReadService(CartRepository carts, CartCatalogRepository catalog,
            ProductImageRepository images, PriceRepository prices, InventoryRepository inventories,
            CouponRepository coupons) {
        return new CartReadService(carts, catalog, images, prices, inventories, coupons);
    }

    @Bean
    CartMutationService cartMutationService(CartRepository carts, CartItemRepository items,
            CartCatalogRepository catalog, PriceRepository prices, CartReadService reader) {
        return new CartMutationService(carts, items, catalog, prices, reader);
    }

    @Bean
    DatabaseMetrics databaseMetrics(@Qualifier("writerPool") HikariDataSource writer,
            @Qualifier("readerPool") HikariDataSource reader) {
        return new DatabaseMetrics(writer, reader);
    }
}
