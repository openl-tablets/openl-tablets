package org.openl.rules.cmatch.test;

import lombok.Getter;
import lombok.Setter;
import org.junit.jupiter.api.Disabled;

@Getter
@Setter
@Disabled("Auxiliary class")
public class TestObj {
    private String tempLevel;
    private Integer wind;

    public TestObj(String tempLevel, int wind) {
        this.tempLevel = tempLevel;
        this.wind = wind;
    }
}
