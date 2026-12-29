package test.nexaluvia.ecapi.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.module.SimpleModule;

/** Normalize request strings before Bean Validation; Boot registers the Jackson module. */
@Configuration(proxyBeanMethods = false)
public class InputNormalizationConfiguration {
    @Bean
    public static SimpleModule inputNormalizationModule() {
        var module = new SimpleModule("api-input-normalization");
        module.addDeserializer(String.class, new StringDeserializer() {
            @Override
            public String deserialize(JsonParser parser, DeserializationContext context) {
                return normalize(super.deserialize(parser, context));
            }
        });
        return module;
    }

    @Bean
    JsonMapperBuilderCustomizer ignoreUnknownRequestFields() {
        return builder -> builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
    }

    public static String normalize(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
