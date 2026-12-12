package org.openl.rules.ruleservice.storelogdata.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.AbstractEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Builds session factories of the log records on an in-memory database.
 *
 * @author Yury Molchan
 */
class HibernateSessionFactoryBuilderTest {

    @Test
    void buildsSessionFactoriesFromThePropertiesReadOnce() {
        var environment = new AbstractEnvironment() {
        };
        environment.getPropertySources()
                .addFirst(new MapPropertySource("test",
                        Map.of("hibernate.connection.url",
                                "jdbc:h2:mem:store-log;DB_CLOSE_DELAY=-1",
                                "hibernate.hbm2ddl.auto",
                                "create")));
        var applicationContext = mock(ApplicationContext.class);
        when(applicationContext.getEnvironment()).thenReturn(environment);
        var builder = new HibernateSessionFactoryBuilder();
        builder.setApplicationContext(applicationContext);

        try (var first = builder.buildSessionFactory(new Class<?>[]{DefaultEntity.class});
             var second = builder.buildSessionFactory(new Class<?>[]{DefaultEntity.class})) {
            var entity = new DefaultEntity();
            entity.setServiceName("service");
            first.inTransaction(session -> session.persist(entity));

            var stored = second.fromSession(session -> session.find(DefaultEntity.class, entity.getId()));
            assertEquals("service", stored.getServiceName());
        }
        verify(applicationContext, times(1)).getEnvironment();
    }
}
