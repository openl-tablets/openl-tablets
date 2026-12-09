package org.openl.studio.tags.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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

    public List<Tag> getTags(String name) {
        final List<TagTemplate> templates = tagTemplateDao.getAll();
        for (TagTemplate template : templates) {
            var tagTypes = new ArrayList<TagType>();
            var regexPattern = buildPatternAndFindTagTypes(template.getTemplate(), tagTypes);

            if (tagTypes.isEmpty()) {
                log.warn("Template '{}' doesn't contain tag types.", template.getTemplate());
                continue;
            }

            final var matcher = Pattern.compile(regexPattern).matcher(name);
            if (matcher.matches()) {
                var tags = new ArrayList<Tag>();
                for (var i = 0; i < tagTypes.size(); i++) {
                    var tagType = tagTypes.get(i);
                    final var tagValue = matcher.group(i + 1).trim();
                    var tag = tagDao.getByTagTypeAndName(tagType.getName(), tagValue);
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
        }

        return List.of();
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

    private static String escapeNonTagPart(String nonTagPart) {
        // Quote all characters except the wildcards: * stands for any text, ? for any single symbol
        return NONE_WILDCARD_PATTERN.matcher(nonTagPart)
                .replaceAll(match -> Matcher.quoteReplacement(Pattern.quote(match.group())))
                .replace("*", ".*")
                .replace("?", ".");
    }
}
