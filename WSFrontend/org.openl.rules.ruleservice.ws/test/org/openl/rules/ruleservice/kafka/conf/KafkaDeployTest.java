package org.openl.rules.ruleservice.kafka.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.jupiter.api.Test;

class KafkaDeployTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    @Test
    void readsMethodsWithoutItemsAsNoMethods() throws Exception {
        var kafkaDeploy = YAML.readValue("""
                service:
                  in.topic.name: in
                methods:
                """, KafkaDeploy.class);

        assertTrue(kafkaDeploy.getMethodConfigs().isEmpty());
        assertEquals("in", kafkaDeploy.getServiceConfig().getInTopic());
    }
}
