package org.openl.rules.project.resolving;

import java.lang.reflect.Array;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.jspecify.annotations.Nullable;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.def.ValueTypes;
import org.openl.util.BooleanUtils;

/**
 * Extracts module properties from a path. Each wildcard takes the longest match that allows the rest of the
 * pattern to match. A text property takes the shortest non-empty match.
 */
public class DefaultPropertiesFileNameProcessor implements PropertiesFileNameProcessor {

    private static final String ARRAY_SEPARATOR = ",";
    private static final String ASCII_LETTERS_PATTERN = "[a-zA-Z]+";
    private static final Pattern TOKEN = Pattern.compile("%[^%]+%|(?<=/)\\*\\*?/|\\.?\\*");
    private static final String STATE_PROPERTY_NAME = "state";
    private static final String CW_STATE_VALUE = "CW";
    private static final String ALL_KEYWORD = "Any";

    private final Set<String> propertyNames = LinkedHashSet.newLinkedHashSet(0);
    private final Map<String, SimpleDateFormat> dateFormats;
    private final FileNamePattern fileName = new FileNamePattern();
    private final String pattern;
    private final PropertyDefinitions definitions;

    public DefaultPropertiesFileNameProcessor(String pattern) throws InvalidFileNamePatternException {
        this(pattern, PropertyDefinitions.builtIn());
    }

    /**
     * Reads the properties of a project from the names of its files.
     *
     * @param pattern     the file name pattern
     * @param definitions the definitions of the properties of the project, its business properties included
     */
    public DefaultPropertiesFileNameProcessor(String pattern,
                                              PropertyDefinitions definitions) throws InvalidFileNamePatternException {
        this.dateFormats = new HashMap<>();
        this.pattern = pattern;
        this.definitions = definitions;
        try {
            parsePattern();
        } catch (PatternSyntaxException e) {
            throw new InvalidFileNamePatternException(
                    "Invalid file name pattern at: " + pattern + "\n" + e.getMessage());
        }

        // Validate date formats
        for (Map.Entry<String, SimpleDateFormat> entry : dateFormats.entrySet()) {
            var format = entry.getValue();
            format.setLenient(false);
            try {
                var dateForCheck = "2014-06-20";
                SimpleDateFormat correctFormat = createDateFormat("yyyy-MM-dd");
                var date = correctFormat.parse(dateForCheck);

                var parsedDate = format.parse(format.format(date));

                if (!correctFormat.format(parsedDate).equals(dateForCheck)) {
                    throw new InvalidFileNamePatternException(
                            "Invalid date format for property '%s'.".formatted(entry.getKey()));
                }
            } catch (ParseException e) {
                throw new InvalidFileNamePatternException(
                        "Invalid date format for property '%s'.".formatted(entry.getKey()));
            }
        }
    }

    // The message breaks lines with \r\n so it reads the same on every platform.
    @SuppressWarnings("java:S3457")
    @Override
    public ITableProperties process(String modulePath) throws NoMatchFileNameException {

        var values = fileName.match(modulePath);
        if (values == null) {
            throw new NoMatchFileNameException(
                    "File '%s' does not match file name pattern '%s'.".formatted(modulePath, pattern));
        }
        var props = new TableProperties();
        props.useDefinitions(definitions);
        for (String propertyName : propertyNames) {
            var group = values.get(propertyName);
            try {
                var value = convert(propertyName, group);
                props.setPropertyValue(propertyName, value);
            } catch (Exception e) {
                throw new NoMatchFileNameException("File '%s' does not match file name pattern '%s'.\r\n Invalid property: %s.\r\n Message: %s.".formatted(
                        modulePath,
                        pattern,
                        propertyName,
                        e.getMessage()));
            }
        }

        return props;
    }

    private void parsePattern() throws InvalidFileNamePatternException {
        int start = pattern.startsWith("/") ? 1 : 0;
        if (start == 0) {
            fileName.folders(true);
        }
        var matcher = TOKEN.matcher(pattern);
        while (matcher.find()) {
            addText(start, matcher.start());
            switch (matcher.group()) {
                case "**/" -> fileName.folders(true);
                case "*/" -> fileName.folders(false);
                case "*" -> fileName.wildcard();
                case ".*" -> {
                    // A trailing .* requires one character before the wildcard, as in *.*.
                    if (matcher.end() == pattern.length()) {
                        fileName.expression(".", List.of());
                    }
                    fileName.wildcard();
                }
                default -> addProperty(matcher.group());
            }
            start = matcher.end();
        }
        addText(start, pattern.length());
    }

    private void addText(int start, int end) {
        if (start < end) {
            var expression = pattern.substring(start, end)
                    .replace(".", "\\.")
                    .replace("+", "\\+")
                    .replace("^", "\\^")
                    .replace("$", "\\$")
                    .replace("(", "\\(")
                    .replace(")", "\\)")
                    .replace("[", "\\[")
                    .replace("]", "\\]")
                    .replace("?", "[^/]");
            fileName.fragment(expression);
        }
    }

    /** Properties sharing one position must have the same type and read the same value. */
    private void addProperty(String reference) throws InvalidFileNamePatternException {
        var colon = reference.indexOf(':');
        var format = colon < 0 ? null : reference.substring(colon + 1, reference.length() - 1);
        var group = reference.substring(1, colon < 0 ? reference.length() - 1 : colon);
        var names = List.of(group.split(ARRAY_SEPARATOR, -1));
        Class<?> type = null;
        for (var name : names) {
            var definition = definitions.byName(name);
            if (definition == null) {
                throw new UnknownFileNamePropertyException(name);
            }
            if (!propertyNames.add(name)) {
                throw new InvalidFileNamePatternException(
                        "Property '%s' is declared in pattern '%s' several times.".formatted(name, pattern));
            }
            var current = definition.getType().getInstanceClass();
            if (type != null && current != type) {
                throw new InvalidFileNamePatternException("Incompatible properties in the group: " + names + ".");
            }
            type = current;
        }
        try {
            addValue(names, type, format);
        } catch (IllegalArgumentException e) {
            throw new InvalidFileNamePatternException("Invalid file name pattern at: %s.".formatted(reference));
        }
    }

    private void addValue(List<String> names, Class<?> type, @Nullable String format) {
        var item = type.isArray() ? type.componentType() : type;
        if (item.isEnum()) {
            fileName.enumeration(names, type.isArray());
            return;
        }
        String expression;
        if (item == Boolean.class) {
            expression = ASCII_LETTERS_PATTERN;
        } else if (item == Integer.class) {
            expression = "-?\\d+";
        } else if (item == Date.class) {
            var dateFormat = format == null ? "yyyyMMdd" : format;
            for (var name : names) {
                dateFormats.put(name, createDateFormat(dateFormat));
            }
            expression = dateFormatToPattern(dateFormat);
        } else if (item.isArray()) {
            throw new IllegalArgumentException("Two dim arrays are not supported.");
        } else {
            fileName.text(names);
            return;
        }
        if (type.isArray()) {
            expression = "(?:%s)(?:%s(?:%s))*".formatted(expression, ARRAY_SEPARATOR, expression);
        }
        fileName.expression(expression, names);
    }

    private String dateFormatToPattern(String format) {
        var datePattern = format.replaceAll("[ydDwWHkmsSuF]", "\\\\d");
        datePattern = datePattern.replaceAll("MMM+", ASCII_LETTERS_PATTERN);
        datePattern = datePattern.replace("MM", "\\d{2}");
        datePattern = datePattern.replace("M", "\\d{1,2}");
        return datePattern;
    }

    private Object convert(String propertyName, String value) {
        var countryWide = STATE_PROPERTY_NAME.equals(propertyName) && CW_STATE_VALUE.equals(value);
        var type = definitions.byName(propertyName).getType();
        var codes = type.isArray() ? ValueTypes.codes(type) : null;
        if (codes != null) {
            return countryWide || ALL_KEYWORD.equals(value) ? codes : listed(value, codes);
        }
        if (countryWide) {
            return UsStatesEnum.values();
        }
        return getObject(propertyName, value, type.getInstanceClass());
    }

    /** The codes a file name gives, each of which the list of values holds. */
    private static String[] listed(String value, String[] codes) {
        var values = value.split(ARRAY_SEPARATOR, -1);
        var known = Set.of(codes);
        for (var code : values) {
            if (!known.contains(code)) {
                throw new OpenlNotCheckedException("The list of values has no code '%s'".formatted(code));
            }
        }
        return values;
    }

    private Object getObject(String propertyName, String value, Class<?> clazz) {
        Object propValue;
        if (Boolean.class == clazz || boolean.class == clazz) {
            propValue = BooleanUtils.toBoolean(value);
        } else if (String.class == clazz) {
            propValue = value;
        } else if (Integer.class == clazz) {
            propValue = Integer.valueOf(value);
        } else if (Date.class == clazz) {
            try {
                propValue = dateFormats.get(propertyName).parse(value);
            } catch (ParseException e) {
                throw new OpenlNotCheckedException("Failed to parse a date '%s'.".formatted(value));
            }
        } else if (clazz.isEnum()) {
            propValue = Enum.valueOf((Class) clazz, value);
        } else if (clazz.isArray()) {
            Class<?> componentClass = clazz.getComponentType();
            if (componentClass.isArray()) {
                throw new OpenlNotCheckedException("Two dim arrays are not supported.");
            }
            propValue = ALL_KEYWORD.equals(value) && componentClass.isEnum() ? componentClass
                    .getEnumConstants() : toArray(propertyName, value, componentClass);
        } else {
            throw new OpenlNotCheckedException("Unsupported data type '%s'.".formatted(clazz.getTypeName()));
        }
        return propValue;
    }

    private Object[] toArray(String propertyName, String sourceValue, Class<?> componentClass) {
        var values = sourceValue.split(ARRAY_SEPARATOR, -1);
        var arrObject = new ArrayList<>(values.length);
        for (String str : values) {
            var arrayValue = getObject(propertyName, str, componentClass);
            arrObject.add(arrayValue);
        }
        return arrObject.toArray((Object[]) Array.newInstance(componentClass, 0));
    }

    private static SimpleDateFormat createDateFormat(String pattern) {
        var dateFormat = new SimpleDateFormat(pattern);
        dateFormat.setLenient(false); // strict match
        return dateFormat;
    }
}
