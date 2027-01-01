package com.nexaluvia.api.testsupport;

import com.nexaluvia.api.exception.ApiErrorResponses;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

/** Message catalog for standalone and Spring MVC test fixtures. */
public final class ApiMessageTestSupport {

    private ApiMessageTestSupport() { }

    public static ApiErrorResponses responses() {
        var source = new ResourceBundleMessageSource();
        source.setBasenames("api-errors");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return new ApiErrorResponses(source);
    }

    public static void configure(AnnotationConfigWebApplicationContext context) {
        new ConfigDataApplicationContextInitializer().initialize(context);
        context.register(MessageSourceAutoConfiguration.class, ApiErrorResponses.class);
    }
}
