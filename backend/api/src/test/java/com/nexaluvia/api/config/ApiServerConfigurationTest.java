package com.nexaluvia.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.boot.web.server.Shutdown;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class ApiServerConfigurationTest {

    @Test
    void bindsExplicitServerAndTomcatConfiguration() {
        try (var context = new AnnotationConfigApplicationContext()) {
            new ConfigDataApplicationContextInitializer().initialize(context);
            context.refresh();
            var binder = Binder.get(context.getEnvironment());
            var server = binder.bind("server", ServerProperties.class).get();
            var tomcat = binder.bind("server.tomcat", TomcatServerProperties.class).get();
            assertEquals(8080, server.getPort());
            assertEquals(Shutdown.GRACEFUL, server.getShutdown());
            assertEquals(200, tomcat.getThreads().getMax());
            assertEquals(10, tomcat.getThreads().getMinSpare());
            assertEquals(8192, tomcat.getMaxConnections());
            assertEquals(100, tomcat.getAcceptCount());
            assertEquals(Duration.ofSeconds(20), tomcat.getConnectionTimeout());
            assertEquals(Duration.ofSeconds(60), tomcat.getKeepAliveTimeout());
            assertEquals(100, tomcat.getMaxKeepAliveRequests());
            assertFalse(tomcat.getAccesslog().isEnabled());
            assertEquals(Duration.ofSeconds(30),
                    binder.bind("spring.lifecycle.timeout-per-shutdown-phase", Duration.class).get());
            assertEquals(200, binder.bind("nexaluvia.api.max-concurrent-requests", Integer.class).get());
        }
    }
}
