package org.openl.rules.webstudio.web.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRegistration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.XmlWebApplicationContext;

import org.openl.spring.env.DynamicPropertySource;
import org.openl.studio.audit.service.ApplicationAuditor;
import org.openl.studio.audit.service.SignInAuditor;

class SpringInitializerTest {

    @Test
    void dispatcherKeepsSmallMultipartFieldsInMemory() {
        var registration = registerDispatcher();

        var configCaptor = ArgumentCaptor.forClass(MultipartConfigElement.class);
        verify(registration).setMultipartConfig(configCaptor.capture());
        var config = configCaptor.getValue();
        assertEquals(-1L, config.getMaxFileSize());
        assertEquals(-1L, config.getMaxRequestSize());
        assertEquals(8 * 1024, config.getFileSizeThreshold());
    }

    @Test
    void dispatcherAnswersTheRestApiUnderItsPrefixAndTheHandshakeAtItsOwnAddress() {
        var registration = registerDispatcher();

        verify(registration).addMapping("/rest/*", "/ws");
    }

    @Test
    void requestsThatFindTheSettingsChangedAtOnceReloadOnce() throws Exception {
        var applicationContext = mock(XmlWebApplicationContext.class);
        var applicationAuditor = mock(ApplicationAuditor.class);
        var signInAuditor = mock(SignInAuditor.class);
        when(applicationContext.getBean(ApplicationAuditor.class)).thenReturn(applicationAuditor);
        when(applicationContext.getBean(SignInAuditor.class)).thenReturn(signInAuditor);
        var initializer = new SpringInitializer();
        ReflectionTestUtils.setField(initializer, "applicationContext", applicationContext);
        // The first request reads the changed file; one that asks meanwhile waits for it, reads the file once more
        // and finds it changed as well. One that asks after it has read the file finds nothing new.
        var reading = new CountDownLatch(1);
        // The first request reads the file until the second one waits for it
        var secondWaits = new CountDownLatch(1);
        var read = new CountDownLatch(1);
        var settings = mock(DynamicPropertySource.class);
        when(settings.isModified()).thenReturn(true);
        when(settings.reloadIfModified()).thenAnswer(call -> {
            if (read.getCount() == 0) {
                return false;
            }
            if (reading.getCount() == 1) {
                reading.countDown();
                secondWaits.await();
                read.countDown();
            } else {
                read.await();
            }
            return true;
        });
        var previous = ReflectionTestUtils.getField(DynamicPropertySource.class, "THE");
        ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", settings);
        try {
            var first = Thread.ofPlatform().start(initializer);
            reading.await();
            var second = Thread.ofPlatform().start(initializer);
            Awaitility.await().atMost(Duration.ofSeconds(10)).until(() -> second.getState() == Thread.State.WAITING
                    || !second.isAlive());
            secondWaits.countDown();

            first.join(Duration.ofSeconds(10));
            second.join(Duration.ofSeconds(10));

            verify(applicationContext, times(1)).refresh();
        } finally {
            secondWaits.countDown();
            ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", previous);
        }
    }

    @Test
    void requestsThatFindTheSettingsUnchangedNeitherReadNorReloadThem() {
        var applicationContext = mock(XmlWebApplicationContext.class);
        var initializer = new SpringInitializer();
        ReflectionTestUtils.setField(initializer, "applicationContext", applicationContext);
        var settings = mock(DynamicPropertySource.class);
        var previous = ReflectionTestUtils.getField(DynamicPropertySource.class, "THE");
        ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", settings);
        try {
            initializer.run();

            verify(settings, never()).reloadIfModified();
            verify(applicationContext, never()).refresh();
        } finally {
            ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", previous);
        }
    }

    @Test
    void settingsFoundChangedOnceTheShutdownBeganDoNotStartTheContextAgain() {
        var applicationContext = mock(XmlWebApplicationContext.class);
        var initializer = new SpringInitializer();
        ReflectionTestUtils.setField(initializer, "applicationContext", applicationContext);
        ReflectionTestUtils.setField(initializer, "shuttingDown", true);
        var settings = mock(DynamicPropertySource.class);
        when(settings.isModified()).thenReturn(true);
        when(settings.reloadIfModified()).thenReturn(true);
        var previous = ReflectionTestUtils.getField(DynamicPropertySource.class, "THE");
        ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", settings);
        try {
            initializer.run();

            verify(applicationContext, never()).refresh();
        } finally {
            ReflectionTestUtils.setField(DynamicPropertySource.class, "THE", previous);
        }
    }

    private static ServletRegistration.Dynamic registerDispatcher() {
        var applicationContext = mock(XmlWebApplicationContext.class);
        var servletContext = mock(ServletContext.class);
        var registration = mock(ServletRegistration.Dynamic.class);
        when(servletContext.addServlet(eq("springDispatcher"), any(StudioDispatcherServlet.class)))
                .thenReturn(registration);
        var initializer = new SpringInitializer();
        ReflectionTestUtils.setField(initializer, "applicationContext", applicationContext);

        ReflectionTestUtils.invokeMethod(initializer, "registerDispatcherServlet", servletContext);
        return registration;
    }
}
