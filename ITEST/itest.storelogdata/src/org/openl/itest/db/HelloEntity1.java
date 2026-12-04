package org.openl.itest.db;

import static org.openl.itest.db.DBFields.HOUR;
import static org.openl.itest.db.DBFields.VALUE;

import java.time.ZonedDateTime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.SequenceGenerator;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.storelogdata.annotation.IncomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.KafkaMessageHeader;
import org.openl.rules.ruleservice.storelogdata.annotation.MethodName;
import org.openl.rules.ruleservice.storelogdata.annotation.OutcomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.Publisher;
import org.openl.rules.ruleservice.storelogdata.annotation.Request;
import org.openl.rules.ruleservice.storelogdata.annotation.Response;
import org.openl.rules.ruleservice.storelogdata.annotation.ServiceName;
import org.openl.rules.ruleservice.storelogdata.annotation.Url;
import org.openl.rules.ruleservice.storelogdata.annotation.Value;

@Entity(name = "openl_logging_hello_entity1")
@Getter
@Setter
public class HelloEntity1 {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "openl_logging_hello_entity1_generator")
    @SequenceGenerator(name = "openl_logging_hello_entity1_generator", sequenceName = "openl_logging_hello_entity1_generator", allocationSize = 50)
    private Long id;

    @IncomingTime
    private ZonedDateTime incomingTime;

    @OutcomingTime
    private ZonedDateTime outcomingTime;

    @Request(converter = NoConvertorString.class)
    @Lob
    private String request;

    @Response(converter = NoConvertorString.class)
    @Lob
    private String response;

    @ServiceName(converter = NoConvertorString.class)
    private String serviceName;

    @Url(converter = NoConvertorString.class)
    private String url;

    private String methodName;

    private String publisherType;

    @Column(name = HOUR)
    private Integer hour;

    @Column(name = VALUE)
    private String value;

    @Value(value = "result", converter = NoConvertorString.class)
    private String result;

    @Value("intValue1")
    private Integer intValue1;

    @Value("intValue2")
    private Integer intValue2;

    @Value("intValue3")
    private Integer intValue3;

    @Value("boolValue1")
    private boolean boolValue1;

    @Value("boolValue2")
    private boolean boolValue2;

    @Value("awareInstancesFound")
    private boolean awareInstancesFound;

    @Value("dbConnectionFound")
    private boolean dbConnectionFound;

    @Value(value = "stringValue1", converter = NoConvertorString.class)
    private String stringValue1;

    @Value(value = "stringValue2", converter = NoConvertorString.class)
    private String stringValue2;

    @Value(value = "stringValue3", converter = NoConvertorString.class)
    private String stringValue3;

    @KafkaMessageHeader(KafkaHeaders.METHOD_NAME)
    private String header1;

    @KafkaMessageHeader("testHeader")
    private String header2;

    @Value(value = "intValueToString", converter = IntToStringConvertor.class)
    private String intValueToString;

    @MethodName
    public void setMethodName(String methodName) {
        this.methodName = methodName;
    }

    @Publisher
    public String getPublisherType() {
        return publisherType;
    }

    @Value("hour")
    public void setHour(Integer hour) {
        this.hour = hour;
    }

    @Value("value1")
    public void setValue(String value) {
        this.value = value;
    }

    @Override
    public String toString() {
        return "HelloEntity1 [id=" + id + "]";
    }
}
