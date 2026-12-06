package org.openl.rules.table.properties.model;

import java.util.AbstractList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

import org.jspecify.annotations.Nullable;

/**
 * The values a business dimension may take, in the order of its file, with their codes at hand.
 *
 * <p>The list never changes. Its codes are kept beside it, and the place of a code is found without going
 * through the list.
 *
 * @author Yury Molchan
 */
// Two lists are equal by their values, which is what the parent compares: the codes are found from them.
@SuppressWarnings("java:S2160")
final class Values extends AbstractList<Value> implements RandomAccess {

    private static final Values NONE = new Values(List.of());

    private final List<Value> list;
    private final Codes codes;

    private Values(List<Value> values) {
        this.list = List.copyOf(values);
        this.codes = new Codes(this.list.stream().map(Value::code).toList());
    }

    /** The values as a list of this class: the list itself when it is one already. */
    static Values of(List<Value> values) {
        if (values instanceof Values kept) {
            return kept;
        }
        return values.isEmpty() ? NONE : new Values(values);
    }

    /** The codes of the values, in their order. */
    List<String> codes() {
        return codes;
    }

    @Override
    public Value get(int index) {
        return list.get(index);
    }

    @Override
    public int size() {
        return list.size();
    }

    /** The codes of a list of values; a code that is given twice has the place of the first one. */
    // Two lists are equal by their codes, which is what the parent compares: the places are found from them.
    @SuppressWarnings("java:S2160")
    private static final class Codes extends AbstractList<String> implements RandomAccess {

        private final List<String> list;
        private final Map<String, Integer> places;

        Codes(List<String> codes) {
            this.list = codes;
            this.places = HashMap.newHashMap(codes.size());
            for (var place = codes.size() - 1; place >= 0; place--) {
                places.put(codes.get(place), place);
            }
        }

        @Override
        public String get(int index) {
            return list.get(index);
        }

        @Override
        public int size() {
            return list.size();
        }

        @Override
        public int indexOf(@Nullable Object code) {
            var place = code == null ? null : places.get(code);
            return place == null ? -1 : place;
        }

        @Override
        public int lastIndexOf(@Nullable Object code) {
            return list.lastIndexOf(code);
        }

        @Override
        public boolean contains(@Nullable Object code) {
            return indexOf(code) >= 0;
        }
    }
}
