package test.nexaluvia.ecapi.core.component;

import org.aopalliance.intercept.MethodInterceptor;
import org.slf4j.MDC;
import org.springframework.data.repository.core.support.RepositoryProxyPostProcessor;

/** Adds the declared repository method name to JDBC log context, not SQL or parameter values. */
public final class RepositorySqlContext implements RepositoryProxyPostProcessor {
    static final String KEY = "sqlId";

    @Override
    public void postProcess(org.springframework.aop.framework.ProxyFactory factory,
            org.springframework.data.repository.core.RepositoryInformation information) {
        String repository = information.getRepositoryInterface().getSimpleName();
        factory.addAdvice((MethodInterceptor) invocation -> {
            String previous = MDC.get(KEY);
            MDC.put(KEY, repository + "." + invocation.getMethod().getName());
            try {
                return invocation.proceed();
            } finally {
                if (previous == null) MDC.remove(KEY);
                else MDC.put(KEY, previous);
            }
        });
    }
}
