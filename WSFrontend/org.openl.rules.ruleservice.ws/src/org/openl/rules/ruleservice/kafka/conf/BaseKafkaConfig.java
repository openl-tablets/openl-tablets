package org.openl.rules.ruleservice.kafka.conf;

import java.util.Properties;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BaseKafkaConfig {
    @JsonProperty("consumer.configs")
    private Properties consumerConfigs = new Properties();

    @JsonProperty("producer.configs")
    private Properties producerConfigs = new Properties();

    @JsonProperty("dlt.producer.configs")
    private Properties dltProducerConfigs = new Properties();

}
