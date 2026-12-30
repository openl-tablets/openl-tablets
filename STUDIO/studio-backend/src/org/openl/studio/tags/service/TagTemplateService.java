package org.openl.studio.tags.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.openl.rules.security.standalone.dao.TagDao;
import org.openl.rules.security.standalone.dao.TagTemplateDao;
import org.openl.rules.security.standalone.dao.TagTypeDao;
import org.openl.rules.security.standalone.persistence.Tag;
import org.openl.rules.security.standalone.persistence.TagTemplate;
import org.openl.rules.security.standalone.persistence.TagType;
import org.openl.studio.audit.service.TagAuditor;
import org.openl.util.StringUtils;
import org.openl.util.WildcardMatcher;

@RequiredArgsConstructor
@Service
@Slf4j
public class TagTemplateService {
    private static final Pattern TAG_PATTERN = Pattern.compile("%([^%]+)%");
    private static final Pattern TOKEN = Pattern.compile(TAG_PATTERN.pattern() + "|[*?]");

    private final TagTypeDao tagTypeDao;
    private final TagDao tagDao;
    private final TagTemplateDao tagTemplateDao;
    private final TagAuditor tagAuditor;

    public List<String> getTemplates() {
        return tagTemplateDao.getTemplates();
    }

    /**
     * Replaces the project name templates with the given ones, the first one of the highest priority. A blank
     * template is left out. The templates that changed are announced to the audit log.
     */
    @Transactional
    public void save(List<String> templates) {
        var before = getTemplates();
        var saved = templates.stream().filter(StringUtils::isNotBlank).toList();
        if (before.equals(saved)) {
            return;
        }
        tagTemplateDao.deleteAll();

        for (var i = 0; i < saved.size(); i++) {
            final var template = new TagTemplate();
            template.setTemplate(saved.get(i));
            template.setPriority(i + 1);
            tagTemplateDao.save(template);
        }
        tagAuditor.templatesChanged(before, saved);
    }

    /**
     * Derives the tags of a project from its name by the project name templates.
     *
     * <p>The templates and the saved tags are read when this method is called, so a deriver serves one request:
     * deriving the tags of many projects reads them once. The first template the whole name matches gives the tags,
     * sorted by tag type and value; a name no template matches gives none.
     *
     * <p>A value with a tag of the database is that tag, whatever case the type and the value are spelled in; any other
     * value is a new tag not saved yet.
     */
    public Function<String, List<Tag>> tagDeriver() {
        var compiled = tagTemplateDao.getAll().stream().map(this::compile).flatMap(Optional::stream).toList();
        var saved = new HashMap<String, Tag>();
        tagDao.getAll().forEach(tag -> saved.putIfAbsent(key(tag.getType().getName(), tag.getName()), tag));
        return name -> derive(compiled, saved, name);
    }

    private static String key(String tagType, String tagName) {
        return tagType.toLowerCase(Locale.ROOT) + '\n' + tagName.toLowerCase(Locale.ROOT);
    }

    private Optional<CompiledTemplate> compile(TagTemplate template) {
        var text = template.getTemplate();
        var steps = new ArrayList<Step>();
        var tagTypes = new ArrayList<TagType>();
        var matcher = TOKEN.matcher(text);
        int start = 0;
        while (matcher.find()) {
            addLiteral(steps, text.substring(start, matcher.start()));
            switch (text.charAt(matcher.start())) {
                case '*' -> steps.add((name, last, suffix, result) ->
                        WildcardMatcher.star(name, last, suffix, result, WildcardMatcher::isNameCharacter));
                case '?' -> steps.add(WildcardMatcher::single);
                default -> addTag(steps, tagTypes, matcher.group(1));
            }
            start = matcher.end();
        }
        if (tagTypes.isEmpty()) {
            log.warn("Template '{}' doesn't contain tag types.", text);
            return Optional.empty();
        }
        addLiteral(steps, text.substring(start));
        return Optional.of(new CompiledTemplate(List.copyOf(steps.reversed()), List.copyOf(tagTypes)));
    }

    private static void addLiteral(List<Step> steps, String literal) {
        if (!literal.isEmpty()) {
            steps.add((name, last, suffix, result) -> WildcardMatcher.literal(name, last, suffix, result, literal));
        }
    }

    private void addTag(List<Step> steps, List<TagType> tagTypes, String name) {
        var type = tagTypeDao.getByName(name);
        if (type == null) {
            log.warn("Cannot find tag type '{}'. Skip it.", name);
        } else {
            tagTypes.add(type);
            steps.add((text, last, suffix, result) -> WildcardMatcher.capture(text, last, suffix, result,
                    WildcardMatcher::isNameCharacter, true, Capture::new));
        }
    }

    private static List<Tag> derive(List<CompiledTemplate> templates, Map<String, Tag> saved, String name) {
        for (var template : templates) {
            var match = template.match(name);
            if (match != null) {
                return tagsOf(template.tagTypes(), saved, name, match);
            }
        }
        return List.of();
    }

    private static List<Tag> tagsOf(List<TagType> tagTypes, Map<String, Tag> saved, String name, Capture match) {
        var tags = new ArrayList<Tag>();
        for (var tagType : tagTypes) {
            var tagValue = name.substring(match.start, match.end).trim();
            match = match.next;
            var tag = saved.get(key(tagType.getName(), tagValue));
            if (tag == null) {
                tag = new Tag();
                tag.setType(tagType);
                tag.setName(tagValue);
            }
            tags.add(tag);
        }

        tags.sort(Comparator.comparing((Tag t) -> t.getType().getName()).thenComparing(Tag::getName));

        return tags;
    }

    public String validate(String template) {
        var hasTagTypes = false;
        final var matcher = TAG_PATTERN.matcher(template);
        while (matcher.find()) {
            hasTagTypes = true;

            final var tagTypeName = matcher.group(1);
            if (tagTypeDao.getByName(tagTypeName) == null) {
                return "Cannot find tag type '" + tagTypeName + "'.";
            }
        }
        if (!hasTagTypes) {
            return "Template '" + template + "' doesn't contain tag types.";
        }

        return null;
    }

    @FunctionalInterface
    private interface Step {
        void match(String name, int last, @Nullable Capture[] suffix, @Nullable Capture[] result);
    }

    private record Capture(int start, int end, @Nullable Capture next) {
        private static final Capture EMPTY_SUFFIX = new Capture(0, 0, null);
    }

    private record CompiledTemplate(List<Step> steps, List<TagType> tagTypes) {
        private @Nullable Capture match(String name) {
            var suffix = new @Nullable Capture[name.length() + 1];
            var result = new @Nullable Capture[name.length() + 1];
            int last = name.length();
            suffix[last] = Capture.EMPTY_SUFFIX;
            for (var step : steps) {
                step.match(name, last, suffix, result);
                int start = WildcardMatcher.lastMatch(result, last);
                if (start < 0) {
                    return null;
                }
                var old = suffix;
                suffix = result;
                result = old;
                Arrays.fill(result, 0, last + 1, null);
                last = start;
            }
            return suffix[0];
        }
    }
}
