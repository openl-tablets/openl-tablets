package org.openl.rules.ruleservice.storelogdata.db;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.binding.MethodUtil;
import org.openl.rules.ruleservice.storelogdata.AbstractStoreLogDataService;
import org.openl.rules.ruleservice.storelogdata.Inject;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataException;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataMapper;
import org.openl.rules.ruleservice.storelogdata.annotation.AnnotationUtils;
import org.openl.rules.ruleservice.storelogdata.db.annotation.InjectEntityManager;
import org.openl.rules.ruleservice.storelogdata.db.annotation.StoreLogDataToDB;
import org.openl.spring.config.ConditionalOnEnable;

@Service
@ConditionalOnEnable("ruleservice.store.logs.db.enabled")
@RequiredArgsConstructor
public class DBStoreLogDataService extends AbstractStoreLogDataService {

    private final EntityManagerOperations hibernateSessionOperations;

    private final StoreLogDataMapper storeLogDataMapper = new StoreLogDataMapper();

    private Collection<Inject<?>> supportedInjects;

    @PostConstruct
    public void setup() {
        supportedInjects = Set.of(new Inject<>(InjectEntityManager.class, this::getEntityManager, EntityManager::close));
    }

    @Override
    public boolean isSync(StoreLogData storeLogData) {
        StoreLogDataToDB storeLogDataToDB = AnnotationUtils.getAnnotationInServiceClassOrServiceMethod(storeLogData,
                StoreLogDataToDB.class);
        return storeLogDataToDB != null && storeLogDataToDB.sync();
    }

    /**
     * Opens an entity manager for the records the injection names. An injection that names none takes the records
     * of the service method, or else of the service.
     */
    private EntityManager getEntityManager(Method m, Annotation annotation) {
        var entityClasses = ((InjectEntityManager) annotation).value();
        if (entityClasses.length == 0) {
            var storeLogDataToDB = m.isAnnotationPresent(StoreLogDataToDB.class)
                    ? m.getAnnotation(StoreLogDataToDB.class)
                    : m.getDeclaringClass().getAnnotation(StoreLogDataToDB.class);
            if (storeLogDataToDB != null) {
                entityClasses = entityClassesOf(storeLogDataToDB).toArray(Class<?>[]::new);
            }
        }
        var entityManagerFactory = hibernateSessionOperations.getSessionFactory(entityClasses);
        return entityManagerFactory.createEntityManager();
    }

    @Override
    public Collection<Inject<?>> additionalInjects() {
        return supportedInjects;
    }

    @Override
    protected void save(StoreLogData storeLogData, boolean sync) throws StoreLogDataException {
        var storeLogDataToDBAnnotation = storeLogData.getServiceClass()
                .getAnnotation(StoreLogDataToDB.class);
        var serviceMethod = storeLogData.getServiceMethod();
        if (serviceMethod != null && serviceMethod.isAnnotationPresent(StoreLogDataToDB.class)) {
            storeLogDataToDBAnnotation = serviceMethod.getAnnotation(StoreLogDataToDB.class);
        }
        if (storeLogDataToDBAnnotation == null) {
            return;
        }
        var entities = createEntities(storeLogData, storeLogDataToDBAnnotation, serviceMethod);
        var entityClasses = populateEntities(storeLogData, entities, serviceMethod);
        for (Object entity : entities) {
            if (entity != null) {
                try {
                    hibernateSessionOperations.save(entityClasses.toArray(new Class<?>[0]), entity);
                } catch (Exception e) {
                    // Continue the loop if exception occurs
                    throw new StoreLogDataException("Failed on database save operation.", e);
                }
            }
        }
    }

    private static List<Object> createEntities(StoreLogData storeLogData,
                                               StoreLogDataToDB storeLogDataToDBAnnotation,
                                               @Nullable Method serviceMethod) throws StoreLogDataException {
        var entities = new ArrayList<>();
        for (Class<?> entityClass : entityClassesOf(storeLogDataToDBAnnotation)) {
            if (!storeLogData.isIgnorable(entityClass)) {
                entities.add(newEntity(entityClass, serviceMethod));
            }
        }
        return entities;
    }

    /**
     * The records the annotation names. An annotation that names none, or names the default one, stores a
     * {@link DefaultEntity}.
     */
    private static List<Class<?>> entityClassesOf(StoreLogDataToDB storeLogDataToDBAnnotation) {
        var entityClasses = storeLogDataToDBAnnotation.value();
        if (entityClasses.length == 0) {
            return List.of(DefaultEntity.class);
        }
        return Arrays.stream(entityClasses)
                .<Class<?>>map(entityClass -> entityClass == StoreLogDataToDB.DEFAULT.class
                        ? DefaultEntity.class
                        : entityClass)
                .toList();
    }

    private static Object newEntity(Class<?> entityClass,
                                    @Nullable Method serviceMethod) throws StoreLogDataException {
        try {
            return entityClass.getDeclaredConstructor().newInstance();
        } catch (InstantiationException | IllegalAccessException | NoSuchMethodException |
                 InvocationTargetException e) {
            throw new StoreLogDataException(
                    "Failed to instantiate entity class '%s'%s."
                            .formatted(
                                    entityClass.getTypeName(),
                                    serviceMethod != null ? (" for method '" + MethodUtil
                                            .printQualifiedMethodName(serviceMethod) + "'") : StringUtils.EMPTY),
                    e);
        }
    }

    /**
     * Fills the entities with the logged data and returns their classes.
     */
    private Set<Class<?>> populateEntities(StoreLogData storeLogData,
                                           List<Object> entities,
                                           @Nullable Method serviceMethod) throws StoreLogDataException {
        var entityClasses = new HashSet<Class<?>>();
        for (Object entity : entities) {
            try {
                storeLogDataMapper.map(storeLogData, entity);
                entityClasses.add(entity.getClass());
            } catch (Exception e) {
                if (serviceMethod != null) {
                    throw new StoreLogDataException("Failed to populate entity '%s' for method '%s'.".formatted(
                            entity.getClass().getTypeName(),
                            MethodUtil.printQualifiedMethodName(serviceMethod)), e);
                }
                throw new StoreLogDataException(
                        "Failed to populate entity '%s'.".formatted(entity.getClass().getTypeName()),
                        e);
            }
        }
        return entityClasses;
    }
}
