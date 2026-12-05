package org.openl.rules.table.properties.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import lombok.Synchronized;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.def.OpenLPropertyDefinitions;
import org.openl.rules.table.properties.def.TablePropertyDefinition;

/**
 * The business properties of a project: its dimensions and labels, and the order the tables that fit one call are
 * compared in.
 *
 * <p>The model is immutable. {@link #builtIn()} gives the one OpenL Tablets ships, which a project with no files
 * of its own uses.
 *
 * @author Yury Molchan
 */
public final class PropertyModel {

    /** The key of the external parameter of a compilation that gives the model of the project. */
    public static final String EXTERNAL_PARAMETER = "business-properties-model";

    /** The folder of the built-in files on the classpath. */
    static final String BUILT_IN_FOLDER = "/org/openl/rules/business-properties/";

    /** The built-in files. A jar cannot be listed, so the files it holds are named here. */
    static final List<String> BUILT_IN_FILES = List.of("currentDate.properties",
            "requestDate.properties",
            "caRegion.properties",
            "caProvince.properties",
            "country.properties",
            "region.properties",
            "currency.properties",
            "lang.properties",
            "lob.properties",
            "origin.properties",
            "usRegion.properties",
            "usState.properties",
            "nature.properties",
            PropertyModelLoader.PRIORITY_FILE);

    private final Map<String, Dimension> dimensions;
    private final Map<String, Dimension> dimensionsByProperty;
    private final List<PriorityRule> priority;
    private final Map<String, PropertyModelLoader.Source> sources;
    private final Map<String, PropertyModelLoader.Source> locales;
    private final Set<String> reservedNames;
    private final Set<PropertyModel> lower;
    private final Map<Object, Object> derived = new HashMap<>();

    PropertyModel(List<Dimension> dimensions,
                  List<PriorityRule> priority,
                  Map<String, PropertyModelLoader.Source> sources,
                  Map<String, PropertyModelLoader.Source> locales,
                  Set<String> reservedNames,
                  Set<PropertyModel> lower) {
        this.lower = lower;
        this.sources = Collections.unmodifiableMap(new LinkedHashMap<>(sources));
        this.locales = Collections.unmodifiableMap(new LinkedHashMap<>(locales));
        this.reservedNames = Set.copyOf(reservedNames);
        this.dimensions = new LinkedHashMap<>();
        this.dimensionsByProperty = new LinkedHashMap<>();
        for (var dimension : dimensions) {
            this.dimensions.put(dimension.name(), dimension);
            dimension.properties().forEach(property -> dimensionsByProperty.put(property.name(), dimension));
        }
        this.priority = List.copyOf(priority);
    }

    /** The model of the business properties OpenL Tablets ships. */
    public static PropertyModel builtIn() {
        return BuiltIn.MODEL;
    }

    /**
     * Gives what is built from the model once and kept with it, such as the definitions of its table properties.
     *
     * @param key     tells the built things apart
     * @param factory builds the thing the first time it is asked for
     */
    // A factory may ask the model for another built thing, which computeIfAbsent of a HashMap refuses.
    @Synchronized("derived")
    @SuppressWarnings({"unchecked", "java:S3824"})
    public <T> T derived(Object key, Supplier<T> factory) {
        var value = derived.get(key);
        if (value == null) {
            value = factory.get();
            derived.put(key, value);
        }
        return (T) value;
    }

    /** The dimensions and the labels, in the order they were declared. */
    public List<Dimension> dimensions() {
        return List.copyOf(dimensions.values());
    }

    /** The dimension or the label of the name, or {@code null} when the model has none. */
    public @Nullable Dimension dimension(String name) {
        return dimensions.get(name);
    }

    /**
     * The dimension or the label of the name with the texts of a language: its title, hint and pattern message, the
     * titles of its table properties and the display names of its values.
     *
     * <p>A text the language does not give is taken from the language without its country, then from the file with
     * no language. The codes are the same in every language.
     *
     * @return the dimension, or {@code null} when no file is named so
     */
    public @Nullable Dimension dimension(String name, Locale locale) {
        var dimension = dimensions.get(name);
        if (dimension == null || locale.getLanguage().isEmpty()) {
            return dimension;
        }
        var translations = new ArrayList<PropertyModelLoader.Source>();
        var language = locales.get(name + "_" + locale.getLanguage());
        if (language != null) {
            translations.add(language);
        }
        var country = locales.get(name + "_" + locale.getLanguage() + "_" + locale.getCountry());
        if (country != null && !locale.getCountry().isEmpty()) {
            translations.add(country);
        }
        return PropertyModelLoader.localize(dimension, translations);
    }

    /** The dimension or the label the table property belongs to, or {@code null} when no one declares it. */
    public @Nullable Dimension dimensionOf(String property) {
        return dimensionsByProperty.get(property);
    }

    /** The table property of the name, or {@code null} when no dimension declares it. */
    public @Nullable TableProperty property(String name) {
        var dimension = dimensionsByProperty.get(name);
        if (dimension == null) {
            return null;
        }
        return dimension.properties()
                .stream()
                .filter(property -> property.name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    /** The names of the table properties of every dimension and label, in the order they were declared. */
    public Set<String> propertyNames() {
        return Set.copyOf(dimensionsByProperty.keySet());
    }

    /** The rules the tables that fit one call are compared by, in their order. */
    public List<PriorityRule> priority() {
        return priority;
    }

    /** The lines each dimension was read from, for the layers put over this model. */
    Map<String, PropertyModelLoader.Source> sources() {
        return sources;
    }

    /** The lines of each file of a language by its name, for the layers put over this model. */
    Map<String, PropertyModelLoader.Source> locales() {
        return locales;
    }

    /** The models of every layer under this one, the layers of those included. */
    Set<PropertyModel> lower() {
        return lower;
    }

    /** The names of the properties OpenL defines itself, which no file may take. */
    Set<String> reservedNames() {
        return reservedNames;
    }

    private static final class BuiltIn {

        private static final PropertyModel MODEL = load();

        private static PropertyModel load() {
            var files = new LinkedHashMap<String, String>();
            BUILT_IN_FILES.forEach(file -> files.put(file, read(file)));
            return PropertyModelLoader.load(files, openlPropertyNames());
        }

        private static String read(String file) {
            try (var input = PropertyModel.class.getResourceAsStream(BUILT_IN_FOLDER + file)) {
                if (input == null) {
                    throw new IllegalStateException("The built-in file '%s' is not found.".formatted(file));
                }
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** The names of the properties OpenL defines in Java, which no file may take. */
        private static Set<String> openlPropertyNames() {
            return Arrays.stream(OpenLPropertyDefinitions.getDefinitions())
                    .map(TablePropertyDefinition::getName)
                    .collect(Collectors.toUnmodifiableSet());
        }
    }
}
