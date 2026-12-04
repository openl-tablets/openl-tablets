/*
 * Created on Oct 24, 2003
 *
 *  Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.table;

import java.util.Arrays;

import lombok.Getter;
import lombok.Setter;

/**
 * @author snshor
 */
@Getter
@Setter
public class Bean2 {

    private String key;
    private String name;

    private int[] intvalue;
    private Bean2 bref;

    @Override
    public String toString() {
        return key + ":" + name + ":" + Arrays.toString(intvalue) + ":" + (bref == null ? "n/a" : bref.key);
    }
}
