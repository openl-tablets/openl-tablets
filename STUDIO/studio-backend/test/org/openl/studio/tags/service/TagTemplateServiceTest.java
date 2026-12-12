package org.openl.studio.tags.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    private final TagTemplateService service = new TagTemplateService(tagTypeDao, mock(TagDao.class), tagTemplateDao,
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
