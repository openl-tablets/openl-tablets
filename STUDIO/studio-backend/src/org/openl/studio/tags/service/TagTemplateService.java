package org.openl.studio.tags.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

@RequiredArgsConstructor
@Service
@Slf4j
public class TagTemplateService {
    private static final Pattern TAG_PATTERN = Pattern.compile("%([^%]+)%");
    private static final Pattern NONE_WILDCARD_PATTERN = Pattern.compile("([^*?]+)");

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
        var tagTypes = new ArrayList<TagType>();
        var regexPattern = buildPatternAndFindTagTypes(template.getTemplate(), tagTypes);
        if (tagTypes.isEmpty()) {
            log.warn("Template '{}' doesn't contain tag types.", template.getTemplate());
            return Optional.empty();
        }
        return Optional.of(new CompiledTemplate(Pattern.compile(regexPattern), List.copyOf(tagTypes)));
    }

    private static List<Tag> derive(List<CompiledTemplate> templates, Map<String, Tag> saved, String name) {
        for (var template : templates) {
            var matcher = template.pattern().matcher(name);
            if (matcher.matches()) {
                return tagsOf(template.tagTypes(), saved, matcher);
            }
        }
        return List.of();
    }

    private static List<Tag> tagsOf(List<TagType> tagTypes, Map<String, Tag> saved, Matcher matcher) {
        var tags = new ArrayList<Tag>();
        for (var i = 0; i < tagTypes.size(); i++) {
            var tagType = tagTypes.get(i);
            final var tagValue = matcher.group(i + 1).trim();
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

    private String buildPatternAndFindTagTypes(String tagTemplate, List<TagType> tagTypes) {
        final var matcher = TAG_PATTERN.matcher(tagTemplate);
        var pos = 0;
        var regexPattern = new StringBuilder();
        while (matcher.find()) {
            // Part before tag type
            final var start = matcher.start();
            if (pos < start) {
                var nonTagRegex = tagTemplate.substring(pos, start);
                nonTagRegex = escapeNonTagPart(nonTagRegex);
                regexPattern.append(nonTagRegex);
            }

            // Actual tag type.
            final var tagTypeName = matcher.group(1);
            final var tagType = tagTypeDao.getByName(tagTypeName);
            if (tagType != null) {
                tagTypes.add(tagType);
                regexPattern.append("(.+)"); // Capturing group order will be same as in groupTypes.
            } else {
                log.warn("Cannot find tag type '{}'. Skip it.", tagTypeName);
            }

            pos = matcher.end();
        }
        regexPattern.append(escapeNonTagPart(tagTemplate.substring(pos)));
        return regexPattern.toString();
    }

    private record CompiledTemplate(Pattern pattern, List<TagType> tagTypes) {
    }

    private static String escapeNonTagPart(String nonTagPart) {
        // Quote all characters except the wildcards: * stands for any text, ? for any single symbol
        return NONE_WILDCARD_PATTERN.matcher(nonTagPart)
                .replaceAll(match -> Matcher.quoteReplacement(Pattern.quote(match.group())))
                .replace("*", ".*")
                .replace("?", ".");
    }
}
