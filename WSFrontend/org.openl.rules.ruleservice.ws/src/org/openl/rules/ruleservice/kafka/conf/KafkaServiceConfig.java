package org.openl.rules.ruleservice.kafka.conf;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KafkaServiceConfig extends BaseKafkaConfig {

    @JsonProperty(value = "in.topic.name", required = true)
    private String inTopic;
    @JsonProperty("out.topic.name")
    private String outTopic;
    @JsonProperty("dlt.topic.name")
    private String dltTopic;
}
