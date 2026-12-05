package org.openl.rules.table.properties.model;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.jspecify.annotations.Nullable;

import org.openl.util.PropertiesUtils;

/**
 * Reads the files of the business properties into a {@link PropertyModel} and checks them.
 *
 * <p>A file {@code <name>.properties} declares one dimension or one label. A line that starts with {@code @} is a
 * setting, a line that starts with {@code ~} is a text a person reads, and any other line is a value.
 * {@code priority.conf} lists the rules the tables are compared by, one per line. A file of another extension is
 * not read, and a file of a subfolder is a mistake.
 *
 * <p>A file {@code <name>_<locale>.properties} gives the texts and the display names of a dimension in a language.
 *
 * <p>The folder of a project is read over the models of the projects it depends on, and those over the built-in
 * one. A setting and a text are taken by their key from the highest layer that gives them. A list of values and
 * the priority list are taken as a whole.
 *
 * <p>The first mistake stops the reading with a {@link PropertyModelException} that names the file and the line.
 *
 * @author Yury Molchan
 */
public final class PropertyModelLoader {

    static final String PRIORITY_FILE = "priority.conf";

    /**
     * Stands for the text of a file that could not be read as a text in UTF-8. Reading such a file is a mistake
     * that names it. It starts with two code points no text holds, so no file can spell it.
     */
    public static final String NOT_A_TEXT = "\uFFFF\uFFFE not a text in UTF-8";

    private static final String EXTENSION = ".properties";
    private static final Pattern NAME = Pattern.compile("[a-z][A-Za-z0-9]*");
    private static final String ENGINE_ATTRIBUTE = "locale";
    private static final String DISPLAY_NAME = "displayName";
    private static final String DESCRIPTION = "description";
    private static final String PATTERN = "pattern";
    private static final String PATTERN_MESSAGE = "pattern.message";

    private static final Map<String, Role> ROLES = Map
        .of("from", Role.FROM, "to", Role.TO, "in", Role.IN, "is", Role.IS, "label", Role.LABEL);
    private static final Map<String, ValueType> TYPES = Map
        .of("Date", ValueType.DATE, "Integer", ValueType.INTEGER, "String", ValueType.STRING, "Enum", ValueType.ENUM);
    private static final Map<String, Status> STATUSES = Map
        .of("active", Status.ACTIVE, "deprecated", Status.DEPRECATED, "disabled", Status.DISABLED);
    private static final Map<String, PriorityRule.Kind> KINDS = Map
        .of("max", PriorityRule.Kind.MAX, "min", PriorityRule.Kind.MIN, "specific", PriorityRule.Kind.SPECIFIC);
    private static final Set<String> SETTINGS = Set.of("type", "from", "to", "in", "is", "label", PATTERN, "status");
    private static final Map<Role, Set<ValueType>> TYPES_OF_ROLE = Map.of(Role.FROM,
        EnumSet.of(ValueType.DATE, ValueType.INTEGER, ValueType.ENUM),
        Role.TO,
        EnumSet.of(ValueType.DATE, ValueType.INTEGER, ValueType.ENUM),
        Role.IN,
        EnumSet.of(ValueType.STRING, ValueType.ENUM),
        Role.IS,
        EnumSet.allOf(ValueType.class),
        Role.LABEL,
        EnumSet.allOf(ValueType.class));

    private PropertyModelLoader() {
    }

    /**
     * Reads the files of a folder that has no layer under it.
     *
     * @param files         the text of each file by its name, in the order the dimensions are kept in
     * @param reservedNames the names of the properties OpenL defines itself, which no file may take
     * @throws PropertyModelException when a file has a mistake
     */
    public static PropertyModel load(Map<String, String> files, Set<String> reservedNames) {
        return build(new Layer(Map.of(), List.of(), Map.of(), new LinkedHashMap<>(), Set.of()), files, reservedNames);
    }

    /**
     * Reads the files of the folder of a project over the models of the layers under it.
     *
     * <p>A project with no file of its own, over one model, takes that model as it is.
     *
     * @param lower the models of the projects the project depends on, in their order, or the built-in model alone
     * @param files the text of each file of the folder by its name; a file of a subfolder by its path in the
     *              folder, which is a mistake
     * @throws PropertyModelException when a file has a mistake, or two lower models disagree on what the project
     *                                does not give itself
     */
    public static PropertyModel load(List<PropertyModel> lower, Map<String, String> files) {
        files.keySet().stream().filter(file -> file.indexOf('/') >= 0).findFirst().ifPresent(file -> {
            throw new PropertyModelException(file, "A file in a subfolder is not allowed: move it up to the folder.");
        });
        files.forEach((file, text) -> {
            if (NOT_A_TEXT.equals(text)) {
                throw new PropertyModelException(file, "The file is not a text in UTF-8: save it in UTF-8.");
            }
        });
        var first = lower.getFirst();
        var own = files.keySet().stream().anyMatch(PropertyModelLoader::isRead);
        if (!own && lower.stream().allMatch(model -> model == first)) {
            return first;
        }
        return build(Layer.of(lower), files, first.reservedNames());
    }

    /**
     * The business properties read from a folder that may have mistakes.
     *
     * @param model    the model built from the files that have no mistake
     * @param mistakes the mistakes of the other files, each with its file and, when there is one, its line
     */
    public record Loaded(PropertyModel model, List<String> mistakes) {
    }

    /**
     * Reads the files of the folder of a project and keeps what can be kept when a file has a mistake.
     *
     * <p>A file with a mistake is left out, with the files of its locales, and the rest of the folder is read
     * again: the dimensions of the other files stay. Each mistake is told once.
     *
     * <p>When the lower models disagree on what the project does not give, the first of them alone is taken.
     *
     * @param lower the models of the projects the project depends on, in their order, or the built-in model alone
     * @param files the text of each file of the folder by its name
     */
    public static Loaded loadLeniently(List<PropertyModel> lower, Map<String, String> files) {
        var kept = new LinkedHashMap<>(files);
        var layers = lower;
        var mistakes = new ArrayList<String>();
        while (true) {
            try {
                return new Loaded(load(layers, kept), List.copyOf(mistakes));
            } catch (PropertyModelException e) {
                mistakes.add(e.getMessage());
                if (kept.remove(e.getFile()) != null) {
                    dropLocales(kept, e.getFile());
                } else if (layers.size() > 1) {
                    layers = List.of(layers.getFirst());
                } else {
                    return new Loaded(layers.getFirst(), List.copyOf(mistakes));
                }
            }
        }
    }

    /** Leaves out the files of the locales of a dimension whose file was left out. */
    private static void dropLocales(Map<String, String> files, String file) {
        if (file.endsWith(EXTENSION) && file.indexOf('_') < 0) {
            var prefix = file.substring(0, file.length() - EXTENSION.length()) + "_";
            files.keySet().removeIf(name -> name.startsWith(prefix));
        }
    }

    /** Whether a file of the folder is read: a file of a dimension, of a locale or of the priority. */
    public static boolean isRead(String file) {
        return file.endsWith(EXTENSION) || PRIORITY_FILE.equals(file);
    }

    private static PropertyModel build(Layer lower, Map<String, String> files, Set<String> reservedNames) {
        var sources = new LinkedHashMap<>(lower.sources());
        var given = new HashMap<String, Source>();
        var locales = new ArrayList<Source>();
        files.forEach((file, text) -> {
            if (file.endsWith(EXTENSION)) {
                var source = Source.read(file, text);
                if (source.name().contains("_")) {
                    locales.add(source);
                } else {
                    given.put(source.name(), source);
                    sources.merge(source.name(), source, (low, high) -> high.over(low));
                }
            }
        });
        var priorityText = files.get(PRIORITY_FILE);
        lower.checkDisagreements(given, priorityText != null);
        var dimensions = new ArrayList<Dimension>();
        sources.values().forEach(source -> dimensions.add(new DimensionReader(source).read()));
        checkNames(dimensions, reservedNames, given.keySet());
        lower.checkShapes(dimensions);
        var translations = new LinkedHashMap<>(lower.locales());
        given.values().stream().filter(source -> !source.values().isEmpty()).forEach(source -> translations
            .replaceAll((name, locale) -> dimensionOf(name).equals(source.name()) ? locale.withoutValues() : locale));
        locales.forEach(locale -> {
            checkLocale(locale, sources);
            translations.merge(locale.name(), locale, (low, high) -> high.overLocale(low));
        });
        var priority = priorityText == null ? inheritedPriority(lower.priority(), dimensions)
                : readPriority(priorityText, dimensions);
        return new PropertyModel(dimensions, priority, sources, translations, reservedNames, lower.models());
    }

    /** The name of the dimension a file of a language translates: {@code channel} for {@code channel_pt_BR}. */
    private static String dimensionOf(String localeName) {
        return localeName.substring(0, localeName.indexOf('_'));
    }

    /**
     * Gives a dimension the texts of a language: its title, hint and pattern message, the titles and hints of its
     * table properties, and the display names of its values.
     *
     * @param translations the files of the language, the less specific one first; a later file wins
     */
    static Dimension localize(Dimension dimension, List<Source> translations) {
        var texts = new HashMap<String, String>();
        var names = new HashMap<String, String>();
        for (var translation : translations) {
            translation.texts().forEach((key, entry) -> putText(texts, key, entry));
            translation.values().forEach((key, entry) -> putText(names, key, entry));
        }
        if (texts.isEmpty() && names.isEmpty()) {
            return dimension;
        }
        var displayName = texts.getOrDefault(DISPLAY_NAME, dimension.displayName());
        var properties = dimension.properties().stream().map(property -> {
            var key = roleKey(property.role());
            var title = property.displayName().equals(dimension.displayName()) ? displayName : property.displayName();
            return new TableProperty(property.name(),
                property.role(),
                texts.getOrDefault(key + "." + DISPLAY_NAME, title),
                texts.getOrDefault(key + "." + DESCRIPTION, property.description()));
        }).toList();
        var values = dimension.values()
            .stream()
            .map(value -> new Value(value.code(), names.getOrDefault(value.code(), value.displayName())))
            .toList();
        return new Dimension(dimension.name(),
            dimension.type(),
            properties,
            values,
            dimension.ownList(),
            dimension.pattern(),
            texts.getOrDefault(PATTERN_MESSAGE, dimension.patternMessage()),
            dimension.status(),
            displayName,
            texts.getOrDefault(DESCRIPTION, dimension.description()));
    }

    private static void putText(Map<String, String> texts, String key, PropertiesUtils.Entry entry) {
        if (entry.value() != null && !entry.value().isBlank()) {
            texts.put(key, entry.value().strip());
        }
    }

    private static String roleKey(Role role) {
        return ROLES.entrySet()
            .stream()
            .filter(entry -> entry.getValue() == role)
            .map(Map.Entry::getKey)
            .findFirst()
            .orElseThrow();
    }

    /** A file of a language gives texts and display names only, for a dimension and for the values it has. */
    private static void checkLocale(Source locale, Map<String, Source> sources) {
        var name = dimensionOf(locale.name());
        var source = sources.get(name);
        if (source == null) {
            throw new PropertyModelException(locale.file(),
                "The dimension '%s' is not declared: add '%s%s'.".formatted(name, name, EXTENSION));
        }
        locale.settings().values().stream().findFirst().ifPresent(entry -> {
            throw new PropertyModelException(locale.file(),
                entry.line(),
                "The setting '%s' is given in '%s%s' only.".formatted(entry.key(), name, EXTENSION));
        });
        locale.values().values().stream().filter(entry -> !source.values().containsKey(entry.key())).findFirst().ifPresent(entry -> {
            throw new PropertyModelException(locale.file(),
                entry.line(),
                "'%s' is not a value of '%s'.".formatted(entry.key(), name));
        });
    }

    /** The rules of the lower layers still name the table properties of this one. */
    private static List<PriorityRule> inheritedPriority(List<PriorityRule> rules, List<Dimension> dimensions) {
        var roles = roles(dimensions);
        for (var rule : rules) {
            var role = roles.get(rule.property());
            if (role == null || rule.kind() == PriorityRule.Kind.SPECIFIC && role != Role.IN) {
                throw new PropertyModelException(PRIORITY_FILE,
                    "The rule '%s %s' of a lower layer does not fit the property any more: give the list of the rules."
                        .formatted(rule.kind().name().toLowerCase(Locale.ROOT), rule.property()));
            }
        }
        return rules;
    }

    private static Map<String, Role> roles(List<Dimension> dimensions) {
        var roles = new HashMap<String, Role>();
        dimensions.forEach(dimension -> dimension.properties()
            .forEach(property -> roles.put(property.name(), property.role())));
        return roles;
    }

    private static void checkNames(List<Dimension> dimensions, Set<String> reservedNames, Set<String> given) {
        var owners = new HashMap<String, String>();
        var spellings = new HashMap<String, String>();
        for (var dimension : dimensions) {
            var other = spellings.putIfAbsent(dimension.name().toLowerCase(Locale.ROOT), dimension.name());
            if (other != null) {
                throw new PropertyModelException(dimension.name() + EXTENSION,
                    "The name differs from '%s' only by the case of its letters: one folder cannot keep both files."
                        .formatted(other));
            }
        }
        for (var dimension : dimensions) {
            var file = dimension.name() + EXTENSION;
            if (ENGINE_ATTRIBUTE.equals(dimension.name())) {
                throw new PropertyModelException(file, "'%s' is an attribute of the engine.".formatted(ENGINE_ATTRIBUTE));
            }
            dimension.properties()
                .forEach(property -> checkName(property.name(), dimension, owners, reservedNames, given));
        }
        for (var dimension : dimensions) {
            var owner = owners.get(dimension.name());
            if (owner != null && !owner.equals(dimension.name())) {
                throw taken(dimension.name(), dimension.name(), owner);
            }
        }
    }

    private static void checkName(String property,
                                  Dimension dimension,
                                  Map<String, String> owners,
                                  Set<String> reservedNames,
                                  Set<String> given) {
        if (reservedNames.contains(property)) {
            throw new PropertyModelException(dimension.name() + EXTENSION,
                "'%s' is a property of OpenL and cannot be declared.".formatted(property));
        }
        var owner = owners.putIfAbsent(property, dimension.name());
        if (owner != null) {
            // The file to change is the one named as the property, else the one this folder gives.
            var named = owner.equals(property) || given.contains(owner) && !given.contains(dimension.name());
            throw taken(property, named ? owner : dimension.name(), named ? dimension.name() : owner);
        }
    }

    /** The mistake of a dimension that takes a table property another dimension declares. */
    private static PropertyModelException taken(String property, String dimension, String owner) {
        return new PropertyModelException(dimension + EXTENSION,
            "'%s' is a property of the dimension '%s': change '%s%s'.".formatted(property, owner, owner, EXTENSION));
    }

    private static List<PriorityRule> readPriority(String text, List<Dimension> dimensions) {
        var roles = roles(dimensions);
        var rules = new LinkedHashMap<String, PriorityRule>();
        var lines = text.split("\\R", -1);
        for (var i = 0; i < lines.length; i++) {
            var line = lines[i].strip();
            if (!line.isEmpty() && !line.startsWith("#")) {
                var rule = readRule(line, i + 1, roles);
                if (rules.putIfAbsent(rule.property(), rule) != null) {
                    throw new PropertyModelException(PRIORITY_FILE,
                        i + 1,
                        "The property '%s' is named by two rules.".formatted(rule.property()));
                }
            }
        }
        return List.copyOf(rules.values());
    }

    private static PriorityRule readRule(String line, int number, Map<String, Role> roles) {
        var words = line.split("\\s+");
        var kind = words.length == 2 ? KINDS.get(words[0]) : null;
        if (kind == null) {
            throw new PropertyModelException(PRIORITY_FILE,
                number,
                "'%s' is not a rule. A rule is 'max', 'min' or 'specific' and the name of a property.".formatted(line));
        }
        var role = roles.get(words[1]);
        if (role == null) {
            throw new PropertyModelException(PRIORITY_FILE,
                number,
                "The property '%s' does not exist.".formatted(words[1]));
        }
        if (kind == PriorityRule.Kind.SPECIFIC && role != Role.IN) {
            throw new PropertyModelException(PRIORITY_FILE,
                number,
                "'specific' needs a property that lists values, and '%s' does not.".formatted(words[1]));
        }
        return new PriorityRule(kind, words[1]);
    }

    /**
     * The lines of one dimension: of one file, or of the files of several layers put together.
     *
     * @param file     the name of the file of the highest layer
     * @param settings the {@code @} lines by their key
     * @param texts    the {@code ~} lines by their key
     * @param values   the lines of the values by their code; empty when the file lists none
     * @param ownList  whether the list of values replaced the list of a lower layer
     */
    record Source(String file,
                  Map<String, PropertiesUtils.Entry> settings,
                  Map<String, PropertiesUtils.Entry> texts,
                  Map<String, PropertiesUtils.Entry> values,
                  boolean ownList) {

        static Source read(String file, String text) {
            var source = new Source(file, new HashMap<>(), new HashMap<>(), new LinkedHashMap<>(), false);
            try {
                for (var entry : PropertiesUtils.readEntries(new StringReader(text))) {
                    source.readLine(entry);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return source;
        }

        String name() {
            return file.substring(0, file.length() - EXTENSION.length());
        }

        /**
         * Puts this file over the lines of a lower layer. A line taken from the lower layer loses its number: a
         * mistake it takes part in is a mistake of this file.
         */
        Source over(Source lower) {
            return new Source(file,
                over(settings, lower.settings),
                over(texts, lower.texts),
                values.isEmpty() ? inherited(lower.values) : values,
                !values.isEmpty() || lower.ownList);
        }

        /** Puts this file of a language over the file of the same language of a lower layer. */
        Source overLocale(Source lower) {
            return new Source(file, settings, over(texts, lower.texts), over(values, lower.values), false);
        }

        /** This file of a language without its display names, for a dimension whose list a project replaced. */
        Source withoutValues() {
            return new Source(file, settings, texts, Map.of(), false);
        }

        private static Map<String, PropertiesUtils.Entry> over(Map<String, PropertiesUtils.Entry> high,
                                                               Map<String, PropertiesUtils.Entry> low) {
            var merged = inherited(low);
            merged.putAll(high);
            return merged;
        }

        private static Map<String, PropertiesUtils.Entry> inherited(Map<String, PropertiesUtils.Entry> low) {
            var inherited = new LinkedHashMap<String, PropertiesUtils.Entry>();
            low.forEach((key, entry) -> inherited.put(key, new PropertiesUtils.Entry(entry.key(), entry.value(), 0)));
            return inherited;
        }

        private void readLine(PropertiesUtils.Entry entry) {
            var key = entry.key();
            if (key.startsWith("@")) {
                put(settings, key.substring(1), entry, SETTINGS.contains(key.substring(1)));
            } else if (key.startsWith("~")) {
                put(texts, key.substring(1), entry, isText(key.substring(1)));
            } else if (key.isEmpty() || key.contains(",")) {
                throw error(file, entry, "'%s' is not a code: a code is a text with no comma.".formatted(key));
            } else if (values.put(key, entry) != null) {
                throw error(file, entry, "The value '%s' is given twice.".formatted(key));
            }
        }

        private void put(Map<String, PropertiesUtils.Entry> target,
                         String key,
                         PropertiesUtils.Entry entry,
                         boolean known) {
            if (!known) {
                throw error(file, entry, "The key '%s' is unknown.".formatted(entry.key()));
            }
            if (target.put(key, entry) != null) {
                throw error(file, entry, "The key '%s' is given twice.".formatted(entry.key()));
            }
        }

        private static boolean isText(String key) {
            if (DISPLAY_NAME.equals(key) || DESCRIPTION.equals(key) || PATTERN_MESSAGE.equals(key)) {
                return true;
            }
            var dot = key.indexOf('.');
            var role = dot < 0 ? null : ROLES.get(key.substring(0, dot));
            var text = key.substring(dot + 1);
            return role != null && role != Role.LABEL && (DISPLAY_NAME.equals(text) || DESCRIPTION.equals(text));
        }

    }

    /** The lines of one dimension being read into the dimension. */
    private static final class DimensionReader {

        private final String file;
        private final String name;
        private final Map<String, PropertiesUtils.Entry> settings;
        private final Map<String, PropertiesUtils.Entry> texts;
        private final List<Value> values;
        private final boolean ownList;

        DimensionReader(Source source) {
            this.ownList = source.ownList();
            this.file = source.file();
            this.name = source.name();
            this.settings = source.settings();
            this.texts = source.texts();
            this.values = source.values().values().stream().map(DimensionReader::value).toList();
        }

        Dimension read() {
            checkName(name, 1);
            var type = type();
            var properties = properties(type);
            checkValues(type);
            return new Dimension(name,
                type,
                properties,
                values,
                ownList,
                pattern(type),
                patternMessage(),
                status(),
                text(DISPLAY_NAME, name),
                text(DESCRIPTION));
        }

        private static Value value(PropertiesUtils.Entry entry) {
            var displayName = entry.value() == null || entry.value().isBlank() ? entry.key() : entry.value().strip();
            return new Value(entry.key(), displayName);
        }

        private ValueType type() {
            var entry = setting("type");
            if (entry == null) {
                return values.isEmpty() ? ValueType.STRING : ValueType.ENUM;
            }
            var type = TYPES.get(entry.value());
            if (type == null) {
                throw error(entry,
                    "'%s' is not a type. The types are Date, Integer, String and Enum.".formatted(entry.value()));
            }
            return type;
        }

        private List<TableProperty> properties(ValueType type) {
            var roles = new EnumMap<Role, PropertiesUtils.Entry>(Role.class);
            ROLES.forEach((key, role) -> {
                var entry = setting(key);
                if (entry != null) {
                    roles.put(role, entry);
                }
            });
            checkRoles(roles);
            checkTexts(roles.keySet());
            var properties = new ArrayList<TableProperty>();
            roles.forEach((role, entry) -> properties.add(property(role, entry, type)));
            if (properties.isEmpty()) {
                var role = type == ValueType.ENUM ? Role.IN : Role.LABEL;
                properties.add(new TableProperty(name, role, text(DISPLAY_NAME, name), text(DESCRIPTION)));
            }
            return properties;
        }

        private void checkRoles(Map<Role, PropertiesUtils.Entry> roles) {
            var period = EnumSet.of(Role.FROM, Role.TO);
            if (roles.size() > 1 && !period.containsAll(roles.keySet())) {
                var entry = roles.values().iterator().next();
                throw error(entry,
                    "A dimension has '@from' and '@to', or one of '@in', '@is' and '@label', and no other mix.");
            }
            var from = roles.get(Role.FROM);
            var to = roles.get(Role.TO);
            if (from != null && to != null && from.value().equals(to.value())) {
                throw error(to, "'@from' and '@to' name one property '%s'.".formatted(to.value()));
            }
        }

        private void checkTexts(Set<Role> roles) {
            for (var entry : texts.values()) {
                var key = entry.key().substring(1);
                var dot = key.indexOf('.');
                var role = dot < 0 ? null : ROLES.get(key.substring(0, dot));
                if (role != null && !roles.contains(role)) {
                    throw error(entry,
                        "The text '%s' is for '@%s', which the dimension does not have."
                            .formatted(entry.key(), key.substring(0, dot)));
                }
            }
        }

        private TableProperty property(Role role, PropertiesUtils.Entry entry, ValueType type) {
            var property = Objects.requireNonNull(entry.value());
            checkName(property, entry.line());
            if (!TYPES_OF_ROLE.get(role).contains(type)) {
                throw error(entry, "'%s' does not fit the type of the dimension.".formatted(entry.key()));
            }
            var prefix = entry.key().substring(1) + ".";
            var description = text(prefix + DESCRIPTION);
            return new TableProperty(property,
                role,
                text(prefix + DISPLAY_NAME, text(DISPLAY_NAME, name)),
                description == null ? text(DESCRIPTION) : description);
        }

        private void checkValues(ValueType type) {
            if (type == ValueType.ENUM && values.isEmpty()) {
                throw new PropertyModelException(file, "An Enum needs a list of values.");
            }
            if (!values.isEmpty() && type != ValueType.ENUM && type != ValueType.STRING) {
                throw new PropertyModelException(file, "A list of values needs the type Enum or String.");
            }
        }

        private @Nullable String pattern(ValueType type) {
            var entry = setting(PATTERN);
            if (entry == null) {
                return null;
            }
            if (type != ValueType.STRING || !values.isEmpty()) {
                throw error(entry, "'@pattern' is for a String with no list of values.");
            }
            try {
                Pattern.compile(entry.value());
            } catch (PatternSyntaxException e) {
                throw error(entry, "'%s' is not a regular expression: %s".formatted(entry.value(), e.getDescription()));
            }
            return entry.value();
        }

        private @Nullable String patternMessage() {
            var entry = texts.get(PATTERN_MESSAGE);
            if (entry != null && text(PATTERN_MESSAGE) != null && setting(PATTERN) == null) {
                throw error(entry, "'~%s' needs a '@pattern'.".formatted(PATTERN_MESSAGE));
            }
            return text(PATTERN_MESSAGE);
        }

        private Status status() {
            var entry = setting("status");
            if (entry == null) {
                return Status.ACTIVE;
            }
            var status = STATUSES.get(entry.value());
            if (status == null) {
                throw error(entry,
                    "'%s' is not a status. The statuses are active, deprecated and disabled."
                        .formatted(entry.value()));
            }
            return status;
        }

        /** The setting of the key, or {@code null} when the file does not give it or gives it no value. */
        private PropertiesUtils.@Nullable Entry setting(String key) {
            var entry = settings.get(key);
            return entry == null || entry.value() == null || entry.value().isBlank() ? null : entry;
        }

        private @Nullable String text(String key) {
            var entry = texts.get(key);
            return entry == null || entry.value() == null || entry.value().isBlank() ? null : entry.value();
        }

        private String text(String key, String byDefault) {
            var text = text(key);
            return text == null ? byDefault : text;
        }

        private void checkName(String value, int line) {
            if (!NAME.matcher(value).matches()) {
                var message = "'%s' is not a name: a name is in lower camel case, as 'salesChannel'.".formatted(value);
                throw line > 0 ? new PropertyModelException(file, line, message)
                        : new PropertyModelException(file, message);
            }
        }

        private PropertyModelException error(PropertiesUtils.Entry entry, String message) {
            return PropertyModelLoader.error(file, entry, message);
        }
    }

    /** A mistake of a line; a line taken from a lower layer has no number, so the file alone is named. */
    private static PropertyModelException error(String file, PropertiesUtils.Entry entry, String message) {
        return entry.line() > 0 ? new PropertyModelException(file, entry.line(), message)
                : new PropertyModelException(file, message);
    }

    /**
     * What the layers under a folder give.
     *
     * @param sources       the lines of each dimension by its name
     * @param priority      the rules of the priority
     * @param locales       the lines of each file of a language by its name; a later model wins
     * @param disagreements what two lower models give differently, by the name of the dimension: the keys of the
     *                      lines, {@link #VALUES} for the list of values; {@link #PRIORITY_FILE} for the rules
     */
    private record Layer(Map<String, Source> sources, List<PriorityRule> priority, Map<String, Source> locales,
                         Map<String, Set<String>> disagreements, Set<PropertyModel> models) {

        private static final String VALUES = "the list of values";

        static Layer of(List<PropertyModel> models) {
            var base = PropertyModel.builtIn();
            var sources = new LinkedHashMap<>(models.getFirst().sources());
            var priority = models.getFirst().priority();
            var disagreements = new LinkedHashMap<String, Set<String>>();
            var locales = new LinkedHashMap<String, Source>();
            models.forEach(model -> locales.putAll(model.locales()));
            var under = Collections.<PropertyModel>newSetFromMap(new IdentityHashMap<>());
            under.addAll(models.getFirst().lower());
            for (var model : models.subList(1, models.size())) {
                for (var source : model.sources().values()) {
                    var name = source.name();
                    var first = sources.get(name);
                    if (first == null || passedThrough(first, name, model.lower())) {
                        sources.put(name, source);
                    } else if (!passedThrough(source, name, under)) {
                        sources.put(name, merge(first, source, base.sources().get(name),
                            disagreements.computeIfAbsent(name, key -> new LinkedHashSet<>())));
                    }
                }
                priority = priority(priority, model, under, disagreements);
                under.addAll(model.lower());
            }
            disagreements.entrySet()
                .removeIf(entry -> entry.getValue().isEmpty() && !PRIORITY_FILE.equals(entry.getKey()));
            under.addAll(models);
            return new Layer(sources, priority, locales, disagreements, Collections.unmodifiableSet(under));
        }

        /**
         * Whether the lines of a dimension are those of a layer under the other model: the model that gave them
         * changed nothing, and the other model, a higher layer, decides.
         */
        private static boolean passedThrough(Source source, String name, Set<PropertyModel> under) {
            return under.stream().anyMatch(model -> model.sources().get(name) == source);
        }

        /** The rules of the models read so far with the rules of one more model. */
        private static List<PriorityRule> priority(List<PriorityRule> priority,
                                                   PropertyModel model,
                                                   Set<PropertyModel> under,
                                                   Map<String, Set<String>> disagreements) {
            var rules = model.priority();
            if (rules.equals(priority) || under.stream().anyMatch(lower -> lower.priority() == rules)) {
                return priority;
            }
            var base = PropertyModel.builtIn().priority();
            var mine = priority;
            if (priority.equals(base) || model.lower().stream().anyMatch(lower -> lower.priority() == mine)) {
                return rules;
            }
            if (!rules.equals(base)) {
                disagreements.put(PRIORITY_FILE, Set.of());
            }
            return priority;
        }

        /** Puts the lines two models give to one dimension together; a line only one of them changed wins. */
        private static Source merge(@Nullable Source first, Source second, @Nullable Source base, Set<String> differ) {
            if (first == null) {
                return second;
            }
            var none = Map.<String, PropertiesUtils.Entry>of();
            var settings = merge("@", first.settings(), second.settings(), base == null ? none : base.settings(), differ);
            var texts = merge("~", first.texts(), second.texts(), base == null ? none : base.texts(), differ);
            var list = first;
            var baseValues = base == null ? none : base.values();
            if (!same(first.values(), second.values())) {
                if (same(first.values(), baseValues)) {
                    list = second;
                } else if (!same(second.values(), baseValues)) {
                    differ.add(VALUES);
                }
            }
            return new Source(first.file(), settings, texts, list.values(), list.ownList() || second.ownList());
        }

        private static Map<String, PropertiesUtils.Entry> merge(String mark,
                                                                Map<String, PropertiesUtils.Entry> first,
                                                                Map<String, PropertiesUtils.Entry> second,
                                                                Map<String, PropertiesUtils.Entry> base,
                                                                Set<String> differ) {
            var merged = new LinkedHashMap<>(first);
            second.forEach((key, entry) -> {
                var mine = value(first.get(key));
                var theirs = value(entry);
                var original = value(base.get(key));
                if (Objects.equals(mine, original)) {
                    merged.put(key, entry);
                } else if (!Objects.equals(theirs, mine) && !Objects.equals(theirs, original)) {
                    differ.add(mark + key);
                }
            });
            return merged;
        }

        private static @Nullable String value(PropertiesUtils.@Nullable Entry entry) {
            return entry == null ? null : entry.value();
        }

        private static boolean same(Map<String, PropertiesUtils.Entry> first, Map<String, PropertiesUtils.Entry> second) {
            return first.keySet().stream().toList().equals(second.keySet().stream().toList()) && first.values()
                .stream()
                .map(Layer::value)
                .toList()
                .equals(second.values().stream().map(Layer::value).toList());
        }

        /** Two lower models that disagree are a mistake, unless the folder gives the line or the list itself. */
        void checkDisagreements(Map<String, Source> given, boolean priorityGiven) {
            disagreements.forEach((name, keys) -> {
                if (PRIORITY_FILE.equals(name)) {
                    if (!priorityGiven) {
                        throw new PropertyModelException(PRIORITY_FILE,
                            "The dependencies give different rules: give the list of the rules in this project.");
                    }
                    return;
                }
                var source = given.get(name);
                keys.stream().filter(key -> !gives(source, key)).findFirst().ifPresent(key -> {
                    throw new PropertyModelException(name + EXTENSION,
                        "The dependencies give a different %s: give it in this project."
                            .formatted(VALUES.equals(key) ? "list of values" : "'" + key + "'"));
                });
            });
        }

        private static boolean gives(@Nullable Source source, String key) {
            if (source == null) {
                return false;
            }
            if (VALUES.equals(key)) {
                return !source.values().isEmpty();
            }
            var lines = key.startsWith("@") ? source.settings() : source.texts();
            return lines.containsKey(key.substring(1));
        }

        /** A dimension keeps the shape its tables in the lower layers were written for. */
        void checkShapes(List<Dimension> dimensions) {
            for (var dimension : dimensions) {
                var source = sources.get(dimension.name());
                if (source != null) {
                    checkShape(dimension, new DimensionReader(source).read());
                }
            }
        }

        /** The type as a file spells it: {@code Integer}, not {@code INTEGER}. */
        private static String spelled(ValueType type) {
            return TYPES.entrySet()
                .stream()
                .filter(spelling -> spelling.getValue() == type)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElseThrow();
        }

        private static void checkShape(Dimension dimension, Dimension lower) {
            var file = dimension.name() + EXTENSION;
            var text = EnumSet.of(ValueType.STRING, ValueType.ENUM);
            if (dimension.type() != lower.type() && !(text.contains(dimension.type()) && text.contains(lower.type()))) {
                throw new PropertyModelException(file,
                    "The type cannot change from %s to %s: the tables of a lower layer would not be read."
                        .formatted(spelled(lower.type()), spelled(dimension.type())));
            }
            if (shape(dimension) != shape(lower)) {
                throw new PropertyModelException(file,
                    "A dimension keeps its '@%s' of a lower layer: the tables of that layer would not be read."
                        .formatted(lower.properties().getFirst().role().name().toLowerCase(Locale.ROOT)));
            }
        }

        private static Role shape(Dimension dimension) {
            var role = dimension.properties().getFirst().role();
            return role == Role.TO ? Role.FROM : role;
        }
    }
}
