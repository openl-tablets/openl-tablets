package org.openl.studio.projects.service.tables;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * Verifies the form a property value takes on the copy API: a date in ISO-8601, read back as the same date.
 */
class TablePropertyTextTest {

    private static final PropertyDefinitions BUILT_IN = PropertyDefinitions.builtIn();

    @Test
    void writesADateInIsoRatherThanInTheFormOfALocale() {
        assertEquals("2009-01-01", format("effectiveDate", date("2009-01-01T00:00")));
    }

    @Test
    void keepsTheTimeOfDayAValueCarries() {
        // A date property may name a moment of the day, which a day alone would silently drop.
        assertEquals("2026-08-21T14:33", format("effectiveDate", date("2026-08-21T14:33")));
        assertEquals("2026-08-21T14:33:12", format("createdOn", date("2026-08-21T14:33:12")));
        // Down to the millisecond: a moment rounded off would read back as another one.
        assertEquals("2026-08-21T14:33:12.345", format("createdOn", date("2026-08-21T14:33:12.345")));
    }

    @Test
    void writesTheDayAPropertyClosingAPeriodNames() {
        // The engine keeps an expiration date at the close of its day. That moment is the engine's, so the day the
        // table declares is what crosses — the way the Table Properties panel shows it.
        assertEquals("2009-12-31",
                format("expirationDate", date("2009-12-31T23:59:59.999")));
        assertEquals("2009-12-31", format("endRequestDate", date("2009-12-31T23:59:59.999")));
        // Read back, it stands for the same moment again: the engine stamps the end of the day onto it.
        assertEquals(date("2009-12-31T23:59:59.999"),
                TableProperties.preprocess(PropertyDefinitions.builtIn(),
                        "expirationDate",
                        parse("expirationDate", "2009-12-31")));
    }

    @Test
    void readsBackTheMomentItWroteWhole() {
        var moment = date("2026-08-21T14:33:12.345");

        assertEquals(moment, parse("createdOn", format("createdOn", moment)));
    }

    @Test
    void writesEveryOtherValueTheWayTheTableDetailsEditorShowsIt() {
        assertEquals("AL,CA",
                format("state", new UsStatesEnum[]{UsStatesEnum.AL, UsStatesEnum.CA}));
        assertEquals("true", format("active", Boolean.TRUE));
        assertEquals("copied table", format("description", "copied table"));
        // A property the definitions do not know is written as it stands.
        assertEquals("as it stands", format("unknown", "as it stands"));
        assertNull(format("description", null));
    }

    @Test
    void readsBackTheDateItWrote() {
        assertEquals(date("2009-01-01T00:00"), parse("effectiveDate", "2009-01-01"));
        assertEquals(date("2026-08-21T14:33:12"), parse("createdOn", "2026-08-21T14:33:12"));
        // The form the dialog was answered with before dates were carried in ISO is still read as that date.
        assertEquals(date("2009-01-01T00:00"), parse("effectiveDate", "01/01/2009 12:00 AM"));
    }

    @Test
    void readsAValueAsThePropertyItNames() {
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.AL, UsStatesEnum.CA},
                (UsStatesEnum[]) parse("state", "AL, CA"));
        // 'No' is one of the ways the engine reads false.
        assertEquals(Boolean.FALSE, parse("active", "No"));
        assertEquals("0.0.2", parse("version", "0.0.2"));
    }

    @Test
    void keepsATextThePropertyCannotBeReadFrom() {
        // Written to the copy as it stands, so what an author typed is reported by the module rather than dropped.
        assertEquals("whenever", parse("effectiveDate", "whenever"));
        assertEquals("Atlantis", parse("state", "Atlantis"));
        assertEquals("maybe", parse("active", "maybe"));
        assertEquals("anything", parse("unknown", "anything"));
    }

    @Test
    void readsACodeOfAListOfTheProjectAndRefusesAnyOther() {
        var own = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
                Map.of("channel.properties", "WEB=Web\nAGENT=Agent\n", "tier.properties", "@type=Integer\n")));

        assertArrayEquals(new String[]{"WEB", "AGENT"},
                (String[]) TablePropertyText.read(own, "channel", "WEB,AGENT"));
        assertNull(TablePropertyText.read(own, "channel", "WEB,PHONE"));
        assertEquals("WEB,AGENT", TablePropertyText.format(own, "channel", new String[]{"WEB", "AGENT"}));
        assertEquals(3L, TablePropertyText.read(own, "tier", "3"));
        // The built-in properties know no channel: the text is kept as it stands.
        assertEquals("WEB", TablePropertyText.read(BUILT_IN, "channel", "WEB"));
    }

    private static String format(String name, Object value) {
        return TablePropertyText.format(BUILT_IN, name, value);
    }

    private static Object parse(String name, String text) {
        return TablePropertyText.parse(BUILT_IN, name, text);
    }

    private static Date date(String isoLocal) {
        return Date.from(LocalDateTime.parse(isoLocal).atZone(ZoneId.systemDefault()).toInstant());
    }
}
