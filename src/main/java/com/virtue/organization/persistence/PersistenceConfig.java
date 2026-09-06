package com.virtue.organization.persistence;

import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wraps whatever {@link DataSource} Spring Boot builds so that every connection
 * is tenant scoped.
 *
 * <p>Done as a post-processor rather than by declaring a replacement bean: Boot
 * keeps its own datasource configuration, and there is no undecorated
 * {@code DataSource} bean left for anything to obtain by accident.
 */
@Configuration
public class PersistenceConfig {

    @Bean
    public static BeanPostProcessor tenantScopedDataSourcePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof TenantScopedDataSource)) {
                    return new TenantScopedDataSource(dataSource);
                }
                return bean;
            }
        };
    }
}
