package org.openl.rules.ruleservice.storelogdata.db;

import java.util.Arrays;
import java.util.Properties;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.SessionFactory;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import org.openl.rules.ruleservice.storelogdata.PropertiesLoader;

public class HibernateSessionFactoryBuilder implements ApplicationContextAware {

    @Setter
    private ApplicationContext applicationContext;

    /** The properties of the application, read once, when the first session factory is built. */
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final Properties applicationContextProperties = PropertiesLoader
            .getApplicationContextProperties(applicationContext);

    SessionFactory buildSessionFactory(Class<?>[] entityClasses) {
        var configuration = new Configuration();
        Arrays.stream(entityClasses).forEach(configuration::addAnnotatedClass);
        configuration.setProperties(getApplicationContextProperties());
        var serviceRegistryBuilder = new StandardServiceRegistryBuilder();
        serviceRegistryBuilder.applySettings(configuration.getProperties());
        var serviceRegistry = serviceRegistryBuilder.build();
        return configuration.buildSessionFactory(serviceRegistry);
    }
}
