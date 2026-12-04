package org.openl.rules.table.properties.model;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * not read.
 *
 * <p>The first mistake stops the reading with a {@link PropertyModelException} that names the file and the line.
 *
 * @author Yury Molchan
 */
public final class PropertyModelLoader {

    static final String PRIORITY_FILE = "priority.conf";

    private static final String EXTENSION = ".properties";
    private static final Pattern NAME = Pattern.compile("[a-z][A-Za-z0-9]*");
    private static final String ENGINE_ATTRIBUTE = "locale";
    private static final String DISPLAY_NAME = "displayName";
    private static final String DESCRIPTION = "description";
    private static final String PATTERN_MESSAGE = "pattern.message";

    private static final Map<String, Role> ROLES = Map
        .of("from", Role.FROM, "to", Role.TO, "in", Role.IN, "is", Role.IS, "label", Role.LABEL);
    private static final Map<String, ValueType> TYPES = Map
        .of("Date", ValueType.DATE, "Integer", ValueType.INTEGER, "String", ValueType.STRING, "Enum", ValueType.ENUM);
    private static final Map<String, Status> STATUSES = Map
        .of("active", Status.ACTIVE, "deprecated", Status.DEPRECATED, "disabled", Status.DISABLED);
    private static final Map<String, PriorityRule.Kind> KINDS = Map
        .of("max", PriorityRule.Kind.MAX, "min", PriorityRule.Kind.MIN, "specific", PriorityRule.Kind.SPECIFIC);
    private static final Set<String> SETTINGS = Set.of("type", "from", "to", "in", "is", "label", "pattern", "status");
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
     * Reads the files of one folder.
     *
     * @param files         the text of each file by its name, in the order the dimensions are kept in
     * @param reservedNames the names of the properties OpenL defines itself, which no file may take
     * @throws PropertyModelException when a file has a mistake
     */
    public static PropertyModel load(Map<String, String> files, Set<String> reservedNames) {
        var dimensions = new ArrayList<Dimension>();
        files.forEach((file, text) -> {
            if (file.endsWith(EXTENSION)) {
                dimensions.add(new DimensionFile(file, text).read());
            }
        });
        checkNames(dimensions, reservedNames);
        var priority = readPriority(files.get(PRIORITY_FILE), dimensions);
        return new PropertyModel(dimensions, priority);
    }

    private static void checkNames(List<Dimension> dimensions, Set<String> reservedNames) {
        var owners = new HashMap<String, String>();
        for (var dimension : dimensions) {
            var file = dimension.name() + EXTENSION;
            if (ENGINE_ATTRIBUTE.equals(dimension.name())) {
                throw new PropertyModelException(file, "'%s' is an attribute of the engine.".formatted(ENGINE_ATTRIBUTE));
            }
            dimension.properties().forEach(property -> checkName(property.name(), dimension, owners, reservedNames));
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
                                  Set<String> reservedNames) {
        if (reservedNames.contains(property)) {
            throw new PropertyModelException(dimension.name() + EXTENSION,
                "'%s' is a property of OpenL and cannot be declared.".formatted(property));
        }
        var owner = owners.putIfAbsent(property, dimension.name());
        if (owner != null) {
            var named = owner.equals(property);
            throw taken(property, named ? owner : dimension.name(), named ? dimension.name() : owner);
        }
    }

    /** The mistake of a dimension that takes a table property another dimension declares. */
    private static PropertyModelException taken(String property, String dimension, String owner) {
        return new PropertyModelException(dimension + EXTENSION,
            "'%s' is a property of the dimension '%s': change '%s%s'.".formatted(property, owner, owner, EXTENSION));
    }

    private static List<PriorityRule> readPriority(@Nullable String text, List<Dimension> dimensions) {
        var roles = new HashMap<String, Role>();
        dimensions.forEach(dimension -> dimension.properties()
            .forEach(property -> roles.put(property.name(), property.role())));
        var rules = new LinkedHashMap<String, PriorityRule>();
        var lines = text == null ? new String[0] : text.split("\\R", -1);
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

    /** One {@code <name>.properties} file being read. */
    private static final class DimensionFile {

        private final String file;
        private final String text;
        private final String name;
        private final Map<String, PropertiesUtils.Entry> settings = new HashMap<>();
        private final Map<String, PropertiesUtils.Entry> texts = new HashMap<>();
        private final Map<String, Value> values = new LinkedHashMap<>();

        DimensionFile(String file, String text) {
            this.file = file;
            this.text = text;
            this.name = file.substring(0, file.length() - EXTENSION.length());
        }

        Dimension read() {
            checkName(name, 1);
            readLines();
            var type = type();
            var properties = properties(type);
            checkValues(type);
            return new Dimension(name,
                type,
                properties,
                List.copyOf(values.values()),
                pattern(type),
                patternMessage(),
                status(),
                text(DISPLAY_NAME, name),
                text(DESCRIPTION, null));
        }

        private void readLines() {
            try {
                for (var entry : PropertiesUtils.readEntries(new StringReader(text))) {
                    readLine(entry);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void readLine(PropertiesUtils.Entry entry) {
            var key = entry.key();
            if (key.startsWith("@")) {
                put(settings, key.substring(1), entry, SETTINGS.contains(key.substring(1)));
            } else if (key.startsWith("~")) {
                put(texts, key.substring(1), entry, isText(key.substring(1)));
            } else {
                readValue(entry);
            }
        }

        private void put(Map<String, PropertiesUtils.Entry> target,
                         String key,
                         PropertiesUtils.Entry entry,
                         boolean known) {
            if (!known) {
                throw error(entry, "The key '%s' is unknown.".formatted(entry.key()));
            }
            if (target.put(key, entry) != null) {
                throw error(entry, "The key '%s' is given twice.".formatted(entry.key()));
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

        private void readValue(PropertiesUtils.Entry entry) {
            var code = entry.key();
            if (code.isEmpty() || code.contains(",")) {
                throw error(entry, "'%s' is not a code: a code is a text with no comma.".formatted(code));
            }
            var displayName = entry.value() == null || entry.value().isBlank() ? code : entry.value().strip();
            if (values.put(code, new Value(code, displayName)) != null) {
                throw error(entry, "The value '%s' is given twice.".formatted(code));
            }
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
                properties.add(new TableProperty(name, role, text(DISPLAY_NAME, name), text(DESCRIPTION, null)));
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
            checkName(entry.value(), entry.line());
            if (!TYPES_OF_ROLE.get(role).contains(type)) {
                throw error(entry, "'%s' does not fit the type of the dimension.".formatted(entry.key()));
            }
            var prefix = entry.key().substring(1) + ".";
            return new TableProperty(entry.value(),
                role,
                text(prefix + DISPLAY_NAME, text(DISPLAY_NAME, name)),
                text(prefix + DESCRIPTION, text(DESCRIPTION, null)));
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
            var entry = setting("pattern");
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
            if (entry != null && setting("pattern") == null) {
                throw error(entry, "'~%s' needs a '@pattern'.".formatted(PATTERN_MESSAGE));
            }
            return text(PATTERN_MESSAGE, null);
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

        private @Nullable String text(String key, @Nullable String byDefault) {
            var entry = texts.get(key);
            return entry == null || entry.value() == null || entry.value().isBlank() ? byDefault : entry.value();
        }

        private void checkName(String value, int line) {
            if (!NAME.matcher(value).matches()) {
                throw new PropertyModelException(file,
                    line,
                    "'%s' is not a name: a name is in lower camel case, as 'salesChannel'.".formatted(value));
            }
        }

        private PropertyModelException error(PropertiesUtils.Entry entry, String message) {
            return new PropertyModelException(file, entry.line(), message);
        }
    }
}
