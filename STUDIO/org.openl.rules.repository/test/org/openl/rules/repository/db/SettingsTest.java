package org.openl.rules.repository.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

/**
 * The placeholders of the queries of a database repository.
 *
 * @author Yury Molchan
 */
class SettingsTest {

    private static Map<String, String> resolve(Map<String, String> queries) {
        var resolved = new TreeMap<>(queries);
        Settings.resolve(resolved);
        return resolved;
    }

    @Test
    void replacesAPlaceholderWithTheQueryItNamesAndItsOwnPlaceholders() {
        var resolved = resolve(Map.of("query", "SELECT ${_.columns} FROM ${setting.tablename}",
                "_.columns", "id, ${_.name}",
                "_.name", "name",
                "setting.tablename", "repo"));

        assertEquals("SELECT id, name FROM repo", resolved.get("query"));
        assertEquals("id, name", resolved.get("_.columns"));
    }

    @Test
    void keepsAPlaceholderOfNoQuery() {
        assertEquals("SELECT ${absent}", resolve(Map.of("query", "SELECT ${absent}")).get("query"));
    }

    @Test
    void takesTheDefaultOfAPlaceholderOfNoQuery() {
        assertEquals("SELECT 1", resolve(Map.of("query", "SELECT ${absent:-1}")).get("query"));
    }

    @Test
    void keepsAnEscapedPlaceholder() {
        assertEquals("SELECT ${name}", resolve(Map.of("query", "SELECT $${name}", "name", "x")).get("query"));
    }

    @Test
    void rejectsPlaceholdersThatNameEachOther() {
        var queries = Map.of("a", "${b}", "b", "${a}");
        assertThrows(RuntimeException.class, () -> resolve(queries));
    }
}
