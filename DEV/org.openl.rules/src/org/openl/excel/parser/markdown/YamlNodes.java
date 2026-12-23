package org.openl.excel.parser.markdown;

import java.io.StringReader;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.composer.Composer;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.parser.ParserImpl;
import org.yaml.snakeyaml.reader.StreamReader;
import org.yaml.snakeyaml.resolver.Resolver;

/**
 * Reads a YAML text into its nodes, as {@link Yaml#compose} does.
 *
 * <p>A {@link Yaml} is made for one thread and is costly to make: it prepares everything needed to load and to dump
 * objects of any type, which reading the nodes never uses. A project of Markdown tables reads the front matter of
 * every table, so the options and the rules that tell the type of a value are made once here and shared by all
 * threads; they are only read.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class YamlNodes {

    private static final LoaderOptions OPTIONS = new LoaderOptions();
    private static final Resolver RESOLVER = new Resolver();

    /**
     * Returns the root node of a YAML text of one document.
     *
     * @param yaml the text
     * @return the root node, or {@code null} when the text holds no document
     * @throws org.yaml.snakeyaml.error.YAMLException when the text is not YAML or holds more than one document
     */
    static @Nullable Node compose(String yaml) {
        var parser = new ParserImpl(new StreamReader(new StringReader(yaml)), OPTIONS);
        return new Composer(parser, RESOLVER, OPTIONS).getSingleNode();
    }
}
