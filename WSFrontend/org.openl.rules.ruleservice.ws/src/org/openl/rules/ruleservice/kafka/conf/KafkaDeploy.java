package org.openl.rules.ruleservice.kafka.conf;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class KafkaDeploy {


    @JsonProperty("service")
    private KafkaServiceConfig serviceConfig;

    @JsonProperty("methods")
    private List<KafkaMethodConfig> methodConfigs = new ArrayList<>();

}
