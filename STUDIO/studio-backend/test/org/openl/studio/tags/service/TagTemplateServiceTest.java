package org.openl.studio.tags.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.security.standalone.dao.TagDao;
import org.openl.rules.security.standalone.dao.TagTemplateDao;
import org.openl.rules.security.standalone.dao.TagTypeDao;
import org.openl.rules.security.standalone.persistence.Tag;
import org.openl.rules.security.standalone.persistence.TagTemplate;
import org.openl.rules.security.standalone.persistence.TagType;
import org.openl.studio.audit.service.TagAuditor;

/**
 * Tags derived from a project name by the project name templates.
 *
 * @author Yury Molchan
 */
class TagTemplateServiceTest {

    private final TagTypeDao tagTypeDao = mock(TagTypeDao.class);
    private final TagTemplateDao tagTemplateDao = mock(TagTemplateDao.class);
    private final TagDao tagDao = mock(TagDao.class);
    private final TagTemplateService service = new TagTemplateService(tagTypeDao, tagDao, tagTemplateDao,
            mock(TagAuditor.class));

    @BeforeEach
    void setUp() {
        when(tagTypeDao.getByName(anyString())).thenAnswer(invocation -> {
            var type = new TagType();
            type.setName(invocation.getArgument(0));
            return type;
        });
    }

    @Test
    void questionMarkStandsForOneSymbol() {
        templates("%Domain%-?-*");

        assertEquals(List.of("Domain:Policy"), tags("Policy-X-rules"));
        assertEquals(List.of(), tags("Policy--rules"));
    }

    @Test
    void questionMarkStartsTheTemplate() {
        templates("?%Domain%");

        assertEquals(List.of("Domain:Policy"), tags("XPolicy"));
    }

    @Test
    void otherSymbolsAreLiteral() {
        templates("%Domain%.(+)\\E*");

        assertEquals(List.of("Domain:Policy"), tags("Policy.(+)\\E-rules"));
        assertEquals(List.of(), tags("Policy-(+)\\E-rules"));
    }

    @Test
    void readsTheTemplatesOncePerDeriver() {
        templates("%Domain%-*", "%LOB%_*");

        var deriver = service.tagDeriver();
        for (var i = 0; i < 50; i++) {
            assertEquals(List.of("LOB:Auto"), deriver.apply("Auto_" + i).stream().map(TagTemplateServiceTest::text)
                    .toList());
        }

        verify(tagTemplateDao, times(1)).getAll();
        verify(tagTypeDao, times(2)).getByName(anyString());
    }

    @Test
    void readsTheSavedTagsOncePerDeriver() {
        templates("%Domain%-*");
        var type = new TagType();
        type.setName("DOMAIN");
        var saved = new Tag();
        saved.setType(type);
        saved.setName("Policy");
        when(tagDao.getAll()).thenReturn(List.of(saved));

        var deriver = service.tagDeriver();
        for (var i = 0; i < 50; i++) {
            // The tag saved is the tag of the value, whatever case the name spells it in
            assertSame(saved, deriver.apply("policy-" + i).getFirst());
            assertEquals(List.of("Domain:Claim"), deriver.apply("Claim-" + i).stream().map(TagTemplateServiceTest::text)
                    .toList());
        }

        verify(tagDao, times(1)).getAll();
    }

    @Test
    void skipsTemplateWithoutTagTypes() {
        templates("Policy-*", "%Domain%-*");

        assertEquals(List.of("Domain:Policy"), tags("Policy-rules"));
    }

    private void templates(String... templates) {
        when(tagTemplateDao.getAll()).thenReturn(List.of(templates).stream().map(t -> {
            var template = new TagTemplate();
            template.setTemplate(t);
            return template;
        }).toList());
    }

    private List<String> tags(String projectName) {
        return service.tagDeriver().apply(projectName).stream().map(TagTemplateServiceTest::text).toList();
    }

    private static String text(Tag tag) {
        return tag.getType().getName() + ":" + tag.getName();
    }
}
