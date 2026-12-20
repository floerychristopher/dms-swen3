package at.technikum.batchworker;

import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class AccessLogXml {
    private final Schema schema = loadSchema();

    record AccessLog(String source, List<Entry> entries) {}

    record Entry(OffsetDateTime occurredAt, String principal, String resource, String action, String outcome) {}

    AccessLog parse(byte[] content) throws InvalidXmlException {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setSchema(schema);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler() {
                @Override
                public void error(SAXParseException ex) throws SAXException {
                    throw ex;
                }

                @Override
                public void fatalError(SAXParseException ex) throws SAXException {
                    throw ex;
                }
            });
            Element root = builder.parse(new ByteArrayInputStream(content)).getDocumentElement();
            var nodes = root.getElementsByTagNameNS(null, "access");
            List<Entry> entries = new ArrayList<>(nodes.getLength());
            for (int i = 0; i < nodes.getLength(); i++) {
                Element node = (Element) nodes.item(i);
                entries.add(new Entry(
                        OffsetDateTime.parse(node.getAttribute("timestamp").strip()),
                        node.getAttribute("principal").strip(),
                        node.getAttribute("resource").strip(),
                        node.getAttribute("action").strip(),
                        node.getAttribute("outcome").strip()));
            }
            return new AccessLog(root.getAttribute("source").strip(), List.copyOf(entries));
        } catch (SAXException | IOException | DateTimeParseException ex) {
            throw new InvalidXmlException("Invalid access-log XML: " + ex.getMessage(), ex);
        } catch (ParserConfigurationException ex) {
            throw new IllegalStateException("Cannot configure the access-log XML parser", ex);
        }
    }

    private static Schema loadSchema() {
        try {
            var factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newSchema(Objects.requireNonNull(AccessLogXml.class.getResource("/access-log.xsd")));
        } catch (SAXException ex) {
            throw new IllegalStateException("Cannot load access-log.xsd", ex);
        }
    }

    static final class InvalidXmlException extends Exception {
        private static final long serialVersionUID = 1L;

        InvalidXmlException(String message, Exception cause) {
            super(message, cause);
        }
    }
}
