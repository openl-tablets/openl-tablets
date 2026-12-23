package org.openl.rules.calc;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;

/**
 * The steps of the Spreadsheet tables of a module by name. It tells which result types a step read from a generic
 * {@code SpreadsheetResult} is looked up in, so that the lookup does not go through every Spreadsheet of the module.
 *
 * <p>A lookup gives the types in the order of the types of the module, as a search through all of them does. It gives
 * a type that has a step of the name, in any case of the letters, and a type whose tables may be not bound yet: the
 * steps of such a type are not known, and looking a step up in it binds its tables. Any other type has no such step
 * and is left out.
 *
 * <p>The types and the steps added while a lookup goes on are given by it too, when their place in the module is after
 * the type given last.
 *
 * @author Yury Molchan
 */
final class SpreadsheetSteps {

    private final XlsModuleOpenClass module;
    /**
     * The types that have a step, by the name of the step in lower case without spaces, as a type keeps its fields
     * to find them in any case of the letters. A type may be there more than once.
     */
    private final Map<String, List<CustomSpreadsheetResultOpenClass>> typesOfSteps = new HashMap<>();
    private @Nullable Order order;
    /** Whether the steps are not kept anymore: the module is compiled to be executed only and looks no step up. */
    private boolean forgotten;

    SpreadsheetSteps(XlsModuleOpenClass module) {
        this.module = module;
    }

    /** Starts a lookup of the types that may have a step of the given name. */
    Lookup lookup(String stepName) {
        return new Lookup(order(), typesOf(stepName));
    }

    /** Keeps a step added to a type whose steps this index keeps. */
    void stepAdded(CustomSpreadsheetResultOpenClass type, String stepName) {
        if (!forgotten) {
            typesOf(stepName).add(type);
        }
    }

    /** Drops the kept steps. The index is not needed once the module is compiled to be executed only. */
    void forget() {
        forgotten = true;
        typesOfSteps.clear();
        order = null;
    }

    private List<CustomSpreadsheetResultOpenClass> typesOf(String stepName) {
        return typesOfSteps.computeIfAbsent(stepName.toLowerCase(Locale.ROOT).replace(" ", ""),
                name -> new ArrayList<>(1));
    }

    /** The Spreadsheet types of the module as they are now, with the steps of each of them kept. */
    private Order order() {
        // the module gives the same collection until a type is added to it
        var types = module.getTypes();
        var known = order;
        if (known == null || known.types != types) {
            var spreadsheets = new ArrayList<CustomSpreadsheetResultOpenClass>();
            for (var type : types) {
                if (type instanceof CustomSpreadsheetResultOpenClass spreadsheet && spreadsheet.isSpreadsheet()) {
                    spreadsheets.add(spreadsheet);
                    if (isOwn(spreadsheet)) {
                        spreadsheet.keepStepsIn(this);
                    }
                }
            }
            known = new Order(types, spreadsheets.toArray(CustomSpreadsheetResultOpenClass[]::new));
            order = known;
        }
        return known;
    }

    /** Tells whether the type is of this module: the steps of such a type are kept, of any other type are not. */
    private boolean isOwn(CustomSpreadsheetResultOpenClass type) {
        return type.getModule() == module;
    }

    /** The Spreadsheet types of the module in the order of its types, and which of them may be not bound yet. */
    private final class Order {
        private final Collection<IOpenClass> types;
        private final CustomSpreadsheetResultOpenClass[] spreadsheets;
        private final Map<CustomSpreadsheetResultOpenClass, Integer> places = new IdentityHashMap<>();
        /** The places of the types whose tables may be not bound yet. */
        private final BitSet notBound = new BitSet();
        /** The number of the Spreadsheet tables the module had to bind when the bound types were told last. */
        private int tablesAdded;

        private Order(Collection<IOpenClass> types, CustomSpreadsheetResultOpenClass[] spreadsheets) {
            this.types = types;
            this.spreadsheets = spreadsheets;
            for (var i = 0; i < spreadsheets.length; i++) {
                places.put(spreadsheets[i], i);
            }
            notBound.set(0, spreadsheets.length);
            tablesAdded = module.getRulesModuleBindingContext().getSpreadsheetsAdded();
        }

        /** The place of the next type after the given place whose tables a lookup may have to bind, or -1. */
        private int nextToBind(int place) {
            var added = module.getRulesModuleBindingContext().getSpreadsheetsAdded();
            if (added != tablesAdded) {
                // a table added to the module since may belong to a type told as bound
                tablesAdded = added;
                notBound.set(0, spreadsheets.length);
            }
            var next = notBound.nextSetBit(place + 1);
            while (next >= 0 && bindsNothing(next)) {
                next = notBound.nextSetBit(next + 1);
            }
            return next;
        }

        /**
         * Tells whether looking a step up in the type at the given place binds no table. That is so for a type whose
         * tables are bound, which is not asked again, and for a type whose tables are being bound.
         */
        private boolean bindsNothing(int place) {
            var type = spreadsheets[place];
            if (!isOwn(type)) {
                return false;
            }
            if (module.getRulesModuleBindingContext().hasSpreadsheetsToBind(type)) {
                return type.isIgnoreCompilation();
            }
            // asked first: a bound type is told so even while it is being bound, and is not asked for each lookup
            notBound.clear(place);
            return true;
        }
    }

    /** One lookup of a step: it gives the types to look the step up in, one by one. */
    final class Lookup {
        private final Order order;
        private final List<CustomSpreadsheetResultOpenClass> having;
        /** The number of the types having the step whose places are taken already. */
        private int taken;
        /** The places of the types having the step. */
        private final BitSet places = new BitSet();
        private int place = -1;

        private Lookup(Order order, List<CustomSpreadsheetResultOpenClass> having) {
            this.order = order;
            this.having = having;
        }

        /**
         * Gives the next type to look the step up in.
         *
         * @return the type, or {@code null} when no type is left
         */
        @Nullable CustomSpreadsheetResultOpenClass next() {
            var nextToBind = order.nextToBind(place);
            var nextHaving = nextHaving();
            var next = nextToBind < 0 || nextHaving < 0 ? Math.max(nextToBind, nextHaving)
                    : Math.min(nextToBind, nextHaving);
            if (next < 0) {
                return null;
            }
            place = next;
            return order.spreadsheets[next];
        }

        /** The place of the next type after the one given last that has the step, or -1. */
        private int nextHaving() {
            while (taken < having.size()) {
                var added = order.places.get(having.get(taken++));
                if (added != null) {
                    places.set(added);
                }
            }
            return places.nextSetBit(place + 1);
        }
    }
}
