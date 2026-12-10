package org.openl.util;

import java.io.IOException;
import java.io.InputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

import org.jspecify.annotations.Nullable;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads values of XML documents that come from outside, such as the descriptors of an uploaded project.
 *
 * @author Yury Molchan
 */
public final class XmlUtils {

    private XmlUtils() {
        // Utility class
    }

    /**
     * Evaluates an XPath expression on an XML document and returns the result as text.
     *
     * <p>A document type is read, but no external DTD, schema or entity the document refers to is loaded. A path
     * that selects nothing gives an empty text.
     *
     * <p>A content that is not well-formed XML, such as a document still being written, gives {@code null} and is
     * neither printed nor logged. So does a content that cannot be read.
     *
     * @param in         the content of the document, left open for the caller to close
     * @param expression the XPath expression, such as {@code /project/name}
     * @return the text of the result, or {@code null} when the content is not well-formed XML
     */
    public static @Nullable String evaluate(InputStream in, String expression) {
        try {
            // The parser of the JDK, whatever library on the class path offers another one: it knows the settings below
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            // Not well-formed content is told by the exception alone, neither printed nor logged
            builder.setErrorHandler(new DefaultHandler());
            var document = builder.parse(in);
            return XPathFactory.newDefaultInstance().newXPath().evaluate(expression, document);
        } catch (ParserConfigurationException | SAXException | IOException | XPathExpressionException e) {
            return null;
        }
    }
}
