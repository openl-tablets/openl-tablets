package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.kafka.conf.KafkaMethodConfig;
import org.openl.rules.ruleservice.kafka.conf.KafkaServiceConfig;

/**
 * The mandatory settings of {@code kafka-deploy.yaml}.
 *
 * @author Yury Molchan
 */
class KafkaRuleServicePublisherValidateTest {

    @Test
    void refusesAServiceWithoutAnInputTopic() {
        var config = new KafkaServiceConfig();
        config.setInTopic(" ");

        var e = assertThrows(KafkaServiceConfigurationException.class,
                () -> KafkaRuleServicePublisher.validate(config));

        assertEquals("Missed mandatory config [in.topic.name] in the service configuration.", e.getMessage());
    }

    @Test
    void refusesAMethodWithoutAnInputTopic() {
        var config = new KafkaMethodConfig();
        config.setMethodName("hello");

        var e = assertThrows(KafkaServiceConfigurationException.class,
                () -> KafkaRuleServicePublisher.validate(config));

        assertEquals("Missed mandatory configs [in.topic.name] in method 'hello' configuration.", e.getMessage());
    }

    @Test
    void refusesAMethodWithoutAName() {
        var config = new KafkaMethodConfig();

        var e = assertThrows(KafkaServiceConfigurationException.class,
                () -> KafkaRuleServicePublisher.validate(config));

        assertEquals("Missed mandatory configs [method.name,in.topic.name] in a method configuration.",
                e.getMessage());
    }

    @Test
    void acceptsTheMandatorySettings() {
        var config = new KafkaMethodConfig();
        config.setMethodName("hello");
        config.setInTopic("in");

        assertDoesNotThrow(() -> KafkaRuleServicePublisher.validate(config));
    }
}
