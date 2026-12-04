/*
 * Created on Oct 24, 2003
 *
 *  Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.table;

import lombok.Getter;
import lombok.Setter;

/**
 * @author snshor
 */
@Getter
@Setter
public class Bean1 {

    private String key;
    private String name;

    private int intvalue;
    private Bean1 bref;

    public Bean1(String s) {
        throw new RuntimeException("zopa");
    }

    public Bean1() {
    }

    @Override
    public String toString() {
        return key + ":" + name + ":" + intvalue + ":" + (bref == null ? "n/a" : bref.key);
    }
}
