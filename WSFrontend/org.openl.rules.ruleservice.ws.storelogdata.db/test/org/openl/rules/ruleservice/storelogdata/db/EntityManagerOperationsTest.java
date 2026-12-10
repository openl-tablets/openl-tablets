package org.openl.rules.ruleservice.storelogdata.db;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import jakarta.persistence.PersistenceException;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EntityManagerOperationsTest {

    @InjectMocks
    private EntityManagerOperations entityManagerOperations;

    @Mock
    private HibernateSessionFactoryBuilder hibernateSessionFactoryBuilder;

    @Mock
    private SessionFactory sessionFactory;

    @Mock
    private Session session;

    @Mock
    private Transaction transaction;

    @BeforeEach
    void setUp() {
        when(hibernateSessionFactoryBuilder.buildSessionFactory(any())).thenReturn(sessionFactory);
        // Not used by the tests that open no session
        lenient().when(sessionFactory.openSession()).thenReturn(session);
        lenient().when(session.beginTransaction()).thenReturn(transaction);
    }

    @Test
    void testCheckClosedConnectionWhenExceptionAndNotActiveTx() {
        var entity = new Object();
        when(session.merge(any())).thenThrow(new PersistenceException());

        assertThrows(PersistenceException.class,
                () -> entityManagerOperations.save(new Class<?>[]{Object.class}, entity));

        verify(transaction, never()).rollback();
        verify(transaction, never()).commit();

        verify(session).beginTransaction();
        verify(session).merge(entity);
        verify(session).close();
    }

    @Test
    void testCheckClosedConnectionWhenExceptionAndActiveTx() {
        var entity = new Object();
        when(session.merge(any())).thenThrow(new PersistenceException());
        when(transaction.isActive()).thenReturn(Boolean.TRUE);

        assertThrows(PersistenceException.class,
                () -> entityManagerOperations.save(new Class<?>[]{Object.class}, entity));

        // make sure that tx rolled back before connection is closed
        var inOrder = inOrder(transaction, session);
        inOrder.verify(transaction).rollback();
        inOrder.verify(session).close();

        verify(transaction, never()).commit();

        verify(session).beginTransaction();
        verify(session).merge(entity);
    }

    @Test
    void testSuccessSave() {
        var entity = new Object();
        entityManagerOperations.save(new Class<?>[]{Object.class}, entity);

        verify(transaction, never()).rollback();
        verify(transaction).commit();

        verify(session).beginTransaction();
        verify(session).merge(entity);
        verify(session).close();
    }

    @Test
    void sessionFactoryBuiltInVainIsClosed() {
        var winner = mock(SessionFactory.class);
        var entityClasses = new Class<?>[]{Object.class};
        // Another thread builds and stores a session factory for the same classes while this one builds its own
        var builds = new AtomicInteger();
        when(hibernateSessionFactoryBuilder.buildSessionFactory(any())).thenAnswer(invocation -> {
            if (builds.getAndIncrement() > 0) {
                return winner;
            }
            entityManagerOperations.getSessionFactory(entityClasses);
            return sessionFactory;
        });

        assertSame(winner, entityManagerOperations.getSessionFactory(entityClasses));

        verify(sessionFactory).close();
        verify(winner, never()).close();
    }

    @Test
    void undeploymentClosesTheSessionFactoriesOnlyAfterTheEntitiesBeingSaved() throws Exception {
        var merging = new CountDownLatch(1);
        var merged = new CountDownLatch(1);
        when(session.merge(any())).thenAnswer(invocation -> {
            merging.countDown();
            assertTrue(merged.await(10, TimeUnit.SECONDS));
            return invocation.getArgument(0);
        });
        var saving = CompletableFuture.runAsync(() -> entityManagerOperations.save(new Class<?>[]{Object.class}, "entity"));
        assertTrue(merging.await(10, TimeUnit.SECONDS));

        var undeploying = CompletableFuture.runAsync(() -> entityManagerOperations.onUndeploy("service"));
        assertThrows(TimeoutException.class, () -> undeploying.get(300, TimeUnit.MILLISECONDS));
        verify(sessionFactory, never()).close();

        merged.countDown();
        saving.get(10, TimeUnit.SECONDS);
        undeploying.get(10, TimeUnit.SECONDS);
        verify(transaction).commit();
        verify(sessionFactory).close();
    }
}
