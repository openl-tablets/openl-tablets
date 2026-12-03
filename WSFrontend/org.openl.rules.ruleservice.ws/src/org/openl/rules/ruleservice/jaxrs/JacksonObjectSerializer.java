package org.openl.rules.ruleservice.jaxrs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;

import org.openl.rules.ruleservice.storelogdata.ObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.ProcessingException;

@RequiredArgsConstructor
public class JacksonObjectSerializer implements ObjectSerializer {

    private final ObjectMapper objectMapper;

    @Override
    public String writeValueAsString(Object obj) throws ProcessingException {
        if (obj instanceof String string) {
            return string;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new ProcessingException(e);
        }
    }
}
