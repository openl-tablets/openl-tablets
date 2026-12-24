package org.openl.rules.ruleservice.storelogdata.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Set;
import jakarta.persistence.EntityManager;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataException;
import org.openl.rules.ruleservice.storelogdata.db.annotation.InjectEntityManager;
import org.openl.rules.ruleservice.storelogdata.db.annotation.StoreLogDataToDB;

class DBStoreLogDataServiceTest {

    private final EntityManagerOperations operations = mock(EntityManagerOperations.class);
    private final DBStoreLogDataService service = new DBStoreLogDataService(operations);

    @Test
    void storesSynchronouslyOnlyWhenTheAnnotationOfTheMethodOrElseOfTheServiceAsksForIt() throws Exception {
        assertTrue(service.isSync(data(SyncService.class, "inherited")));
        assertFalse(service.isSync(data(SyncService.class, "async")));
        assertTrue(service.isSync(data(Service.class, "sync")));
        assertFalse(service.isSync(data(Service.class, "plain")));
        assertFalse(service.isSync(data(NotStoredService.class, "call")));
    }

    @Test
    void storesTheDefaultRecordOfAServiceStoredToTheDatabase() throws Exception {
        service.save(data(Service.class, "plain"), true);

        verify(operations).save(eq(new Class<?>[]{DefaultEntity.class}), any(DefaultEntity.class));
    }

    @Test
    void storesTheRecordsTheMethodNamesInsteadOfThoseOfTheService() throws Exception {
        var saved = ArgumentCaptor.forClass(Object.class);

        service.save(data(Service.class, "custom"), true);

        verify(operations, times(2)).save(
                argThat(classes -> Set.of(classes).equals(Set.of(FirstEntity.class, SecondEntity.class))),
                saved.capture());
        assertEquals(Set.of(FirstEntity.class, SecondEntity.class),
                Set.copyOf(saved.getAllValues().stream().map(Object::getClass).toList()));
    }

    @Test
    void skipsTheRecordsTheCallIgnores() throws Exception {
        var data = data(Service.class, "custom");
        data.ignore(FirstEntity.class);

        service.save(data, true);

        verify(operations).save(argThat(classes -> Arrays.equals(classes, new Class<?>[]{SecondEntity.class})),
                any(SecondEntity.class));
    }

    @Test
    void skipsTheDefaultRecordWhenTheCallIgnoresIt() throws Exception {
        var data = data(Service.class, "plain");
        data.ignore(DefaultEntity.class);

        service.save(data, true);

        verify(operations, never()).save(any(), any());
    }

    @Test
    void storesNothingForAServiceNotStoredToTheDatabase() throws Exception {
        service.save(data(NotStoredService.class, "call"), true);

        verify(operations, never()).save(any(), any());
    }

    @Test
    void reportsARecordThatCannotBeCreated() {
        var e = assertThrows(StoreLogDataException.class, () -> service.save(data(Service.class, "broken"), true));

        assertEquals("Failed to instantiate entity class '%s' for method '%s.broken()'."
                .formatted(NoDefaultConstructorEntity.class.getTypeName(), Service.class.getTypeName()), e.getMessage());
        verify(operations, never()).save(any(), any());
    }

    @Test
    void reportsARecordThatCannotBeSaved() {
        var failure = new IllegalStateException("database is down");
        doThrow(failure).when(operations).save(any(), any());

        var e = assertThrows(StoreLogDataException.class, () -> service.save(data(Service.class, "plain"), true));

        assertEquals("Failed on database save operation.", e.getMessage());
        assertSame(failure, e.getCause());
    }

    @Test
    void injectsAnEntityManagerForTheRecordsOfTheMethodAndClosesIt() throws Exception {
        service.setup();
        var inject = service.additionalInjects().iterator().next();
        var entityManager = mock(EntityManager.class);
        var sessionFactory = mock(SessionFactory.class);
        when(sessionFactory.createEntityManager()).thenReturn(entityManager);
        when(operations.getSessionFactory(any())).thenReturn(sessionFactory);
        var method = Service.class.getMethod("custom");

        var injected = inject.getResource(method,
                Injected.class.getMethod("byMethod").getAnnotation(InjectEntityManager.class));
        inject.destroy(injected);

        assertSame(InjectEntityManager.class, inject.getAnnotationClass());
        assertSame(entityManager, injected);
        verify(operations).getSessionFactory(new Class<?>[]{FirstEntity.class, SecondEntity.class});
        verify(entityManager).close();
    }

    @Test
    void injectsAnEntityManagerForTheRecordsTheInjectionNames() throws Exception {
        service.setup();
        var inject = service.additionalInjects().iterator().next();
        var sessionFactory = mock(SessionFactory.class);
        var entityManager = mock(EntityManager.class);
        when(sessionFactory.createEntityManager()).thenReturn(entityManager);
        when(operations.getSessionFactory(any())).thenReturn(sessionFactory);

        inject.getResource(Service.class.getMethod("custom"),
                Injected.class.getMethod("named").getAnnotation(InjectEntityManager.class));

        verify(operations).getSessionFactory(new Class<?>[]{SecondEntity.class});
    }

    @Test
    void injectsAnEntityManagerForTheRecordsOfTheService() throws Exception {
        assertEquals(DefaultEntity.class, injectedFor(Service.class, "plain"));
        assertEquals(DefaultEntity.class, injectedFor(SyncService.class, "async"));
        assertEquals(FirstEntity.class, injectedFor(CustomService.class, "inherited"));
        assertEquals(DefaultEntity.class, injectedFor(CustomService.class, "byDefault"));
    }

    @Test
    void injectsAnEntityManagerWithoutRecordsForAServiceNotStoredToTheDatabase() throws Exception {
        service.setup();
        var sessionFactory = mock(SessionFactory.class);
        when(operations.getSessionFactory(any())).thenReturn(sessionFactory);

        service.additionalInjects().iterator().next().getResource(NotStoredService.class.getMethod("call"),
                Injected.class.getMethod("byMethod").getAnnotation(InjectEntityManager.class));

        verify(operations).getSessionFactory(new Class<?>[0]);
    }

    /**
     * The only record of the entity manager injected, without classes named, into a call of the method.
     */
    private Class<?> injectedFor(Class<?> serviceClass, String method) throws NoSuchMethodException {
        var entityManagers = mock(EntityManagerOperations.class);
        var logService = new DBStoreLogDataService(entityManagers);
        logService.setup();
        var sessions = mock(SessionFactory.class);
        when(entityManagers.getSessionFactory(any())).thenReturn(sessions);
        var classes = ArgumentCaptor.forClass(Class[].class);

        logService.additionalInjects().iterator().next().getResource(serviceClass.getMethod(method),
                Injected.class.getMethod("byMethod").getAnnotation(InjectEntityManager.class));

        verify(entityManagers).getSessionFactory(classes.capture());
        assertEquals(1, classes.getValue().length);
        return classes.getValue()[0];
    }

    private static StoreLogData data(Class<?> serviceClass, String method) throws NoSuchMethodException {
        var data = new StoreLogData();
        data.setServiceClass(serviceClass);
        data.setServiceMethod(serviceClass.getMethod(method));
        data.setPublisherType(RulesDeploy.PublisherType.RESTFUL);
        return data;
    }

    @StoreLogDataToDB
    public interface Service {
        void plain();

        @StoreLogDataToDB(sync = true)
        void sync();

        @StoreLogDataToDB({FirstEntity.class, SecondEntity.class})
        void custom();

        @StoreLogDataToDB(NoDefaultConstructorEntity.class)
        void broken();
    }

    @StoreLogDataToDB(sync = true)
    public interface SyncService {
        void inherited();

        @StoreLogDataToDB
        void async();
    }

    @StoreLogDataToDB(FirstEntity.class)
    public interface CustomService {
        void inherited();

        @StoreLogDataToDB(StoreLogDataToDB.DEFAULT.class)
        void byDefault();
    }

    public interface NotStoredService {
        void call();
    }

    public interface Injected {
        @InjectEntityManager
        void byMethod();

        @InjectEntityManager(SecondEntity.class)
        void named();
    }

    public static class FirstEntity {
    }

    public static class SecondEntity {
    }

    public static class NoDefaultConstructorEntity {
        public NoDefaultConstructorEntity(String value) {
        }
    }

}
