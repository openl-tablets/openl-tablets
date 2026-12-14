package org.openl.rules.project.model;

import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.UnmarshalException;

import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

class JAXBSerializer {
    private final JAXBContext jaxbContext;

    public JAXBSerializer(Class<?> clazz) {
        try {
            this.jaxbContext = JAXBContext.newInstance(clazz);
        } catch (JAXBException e) {
            throw new RuntimeException(e);
        }
    }

    public byte[] toBytes(Object object) {
        var outputStream = new ByteArrayOutputStream();
        try {
            var marshaller = jaxbContext.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true); // excludes header
            marshaller.marshal(object, new SkipUntilBracketOutputStream(outputStream));
        } catch (JAXBException e) {
            throw new IllegalStateException(e);
        }
        return outputStream.toByteArray();
    }

    /**
     * Reads an object from its XML.
     *
     * <p>A document with a document type ({@code <!DOCTYPE>}) is refused, so no entity it declares is read.
     *
     * @param inputStream the XML, left open for the caller to close
     * @return the object
     * @throws JAXBException when the XML is not well-formed, has a document type or does not describe the object
     */
    public Object unmarshal(InputStream inputStream) throws JAXBException {
        try {
            var reader = parser().getXMLReader();
            return jaxbContext.createUnmarshaller().unmarshal(new SAXSource(reader, new InputSource(inputStream)));
        } catch (ParserConfigurationException | SAXException e) {
            throw new UnmarshalException(e);
        }
    }

    private static SAXParser parser() throws ParserConfigurationException, SAXException {
        // The parser of the JDK, whatever library on the class path offers another one: it knows the settings below
        var factory = SAXParserFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newSAXParser();
    }

    static class SkipUntilBracketOutputStream extends FilterOutputStream {

        private boolean foundBracket;

        public SkipUntilBracketOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            if (foundBracket) {
                // The '<' has been found, write directly
                out.write(b);
            } else {
                // 0x3C — is the code of '<' symbol in ASCII and in UTF-8
                if (b == '<') {
                    foundBracket = true;
                    out.write(b);
                }
                // Skip other symbols till '<' will be found. usually it is a `\r` and `\n`
            }
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            if (foundBracket) {
                // Performance optimization
                out.write(b, off, len);
            } else {
                // the beginning of the tag '<' is still not found
                for (var i = off; i < off + len; i++) {
                    if (foundBracket) {
                        out.write(b, i, off + len - i);
                        break;
                    }
                    write(b[i]);
                }
            }
        }
    }
}
