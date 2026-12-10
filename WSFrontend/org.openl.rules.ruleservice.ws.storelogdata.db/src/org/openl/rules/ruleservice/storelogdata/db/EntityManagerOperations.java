package org.openl.rules.ruleservice.storelogdata.db;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import lombok.Locked;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.springframework.stereotype.Component;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.publish.RuleServicePublisherListener;
import org.openl.spring.config.ConditionalOnEnable;

@Component
@ConditionalOnEnable("ruleservice.store.logs.db.enabled")
@RequiredArgsConstructor
@Slf4j
public class EntityManagerOperations implements RuleServicePublisherListener {

    private final HibernateSessionFactoryBuilder hibernateSessionFactoryBuilder;

    private final AtomicReference<Map<Set<Class<?>>, SessionFactory>> entityManagers = new AtomicReference<>(
            Collections.unmodifiableMap(new HashMap<>()));

    /** Keeps the session factories open while the entities are saved: an undeployment closes them all. */
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * Saves the entity in a transaction of its own. An undeployment that closes the session factories meanwhile waits
     * until the entity is saved.
     */
    @Locked.Read("lock")
    public void save(Class<?>[] entityClasses, Object entity) {
        if (entity == null) {
            return;
        }
        try (var session = getSessionFactory(entityClasses).openSession()) {
            Transaction tx = null;
            try {
                tx = session.beginTransaction();
                session.merge(entity);
                tx.commit();
            } catch (RuntimeException e) {
                if (tx != null && tx.isActive()) {
                    tx.rollback();
                }
                throw e;
            }
        }
    }

    public SessionFactory getSessionFactory(Class<?>[] entityClasses) {
        SessionFactory entityManagerFactory = null;
        Map<Set<Class<?>>, SessionFactory> current;
        Map<Set<Class<?>>, SessionFactory> next;
        do {
            current = entityManagers.get();
            var key = Set.of(Objects.requireNonNull(entityClasses, "entityClasses cannot be null"));
            var currentEntityManager = current.get(key);
            if (currentEntityManager != null) {
                if (entityManagerFactory != null) {
                    // Another thread has stored its session factory first
                    entityManagerFactory.close();
                }
                return currentEntityManager;
            }
            if (entityManagerFactory == null) {
                entityManagerFactory = hibernateSessionFactoryBuilder.buildSessionFactory(entityClasses);
            }
            next = new HashMap<>(current);
            next.put(key, entityManagerFactory);
        } while (!entityManagers.compareAndSet(current, Collections.unmodifiableMap(next)));
        return entityManagerFactory;
    }

    @Override
    public void onDeploy(OpenLService service) {
        // Only onUndeploy is used for clear used classes to prevent memory leak.
    }

    /**
     * Closes all session factories, so none keeps the entity classes of an undeployed service. Waits until the entities
     * being saved are saved.
     */
    @Override
    @Locked.Write("lock")
    public void onUndeploy(String deployPath) {
        var emToClose = entityManagers.getAndSet(Map.of());
        for (SessionFactory sf : emToClose.values()) {
            try {
                sf.close();
            } catch (RuntimeException e) {
                log.error("Failed to close SessionFactory", e);
            }
        }
    }
}
