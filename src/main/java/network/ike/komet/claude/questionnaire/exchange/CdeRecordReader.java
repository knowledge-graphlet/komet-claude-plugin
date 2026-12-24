/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.questionnaire.exchange;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads a record of the NIH CDE Repository, a data element or a form, from NLM's own XML or from
 * its JSON, into one {@link CdeRecord}. Which of the two a text is, is told from its first
 * character.
 *
 * <p>The XML is the JSON record written out as elements: an object is an element with child
 * elements, a list is a repeated element, and an empty list is left out. A list of one item
 * therefore looks like a single value, so the reader needs to know which names are lists.
 * {@link #LISTS} has them, taken from NLM's two JSON Schemas on 2026-12-23.
 */
final class CdeRecordReader {

    private CdeRecordReader() {
    }

    /** The names that NLM's JSON Schemas of the element and of the form declare as lists. */
    static final Set<String> LISTS = Set.of("answers", "attachments", "classification", "concepts", "dataSets",
            "definitions", "derivationRules", "designations", "displayProfiles", "elements", "formElements", "history",
            "ids", "inputs", "outputs", "partOfBundles", "permissibleValues", "properties", "referenceDocuments",
            "sources", "tags", "unitsOfMeasure", "unitsOfMeasureAlias", "urls");

    /** Reads a record from a file. */
    static CdeRecord read(Path file) throws IOException {
        return read(Files.readString(file));
    }

    /** Reads a record from its text. */
    static CdeRecord read(String text) {
        boolean xml = text.stripLeading().startsWith("<");
        Set<String> unknownLists = new TreeSet<>();
        Node root;
        String rootName = "";
        if (xml) {
            // NLM writes a carriage return of a value as it is, and an XML reader turns it into a
            // line feed. Written as a character reference it is read as it was.
            Element element = parse(text.replace("\r", "&#13;")).getDocumentElement();
            rootName = element.getTagName();
            root = node(element, unknownLists);
        } else {
            root = Json.parse(text);
        }
        String type = root.text("elementType");
        CdeRecord.Kind kind;
        if ("form".equals(type) || (type.isEmpty() && "element".equals(rootName))) {
            kind = CdeRecord.Kind.FORM;
        } else if ("cde".equals(type) || (type.isEmpty() && "dataElement".equals(rootName))) {
            kind = CdeRecord.Kind.ELEMENT;
        } else {
            throw new IllegalArgumentException("neither a data element nor a form: elementType is \"" + type + "\"");
        }
        return new CdeRecord(kind, xml ? CdeRecord.Format.XML : CdeRecord.Format.JSON, root, List.copyOf(unknownLists));
    }

    /** Parses XML with document type declarations and external entities refused, as SplToAsciiDoc does. */
    private static Document parse(String text) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            // the reason comes back as the exception's message; nothing is printed
            builder.setErrorHandler(new DefaultHandler() {
                @Override
                public void error(SAXParseException e) throws SAXParseException {
                    throw e;
                }
            });
            return builder.parse(new InputSource(new StringReader(text)));
        } catch (Exception e) {
            throw new IllegalArgumentException("the XML could not be read: " + e.getMessage(), e);
        }
    }

    /** An element as a value: text when it has no child element, otherwise an object. */
    private static Node node(Element element, Set<String> unknownLists) {
        List<Element> children = new ArrayList<>();
        for (org.w3c.dom.Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element childElement) {
                children.add(childElement);
            }
        }
        if (children.isEmpty()) {
            // An object with nothing in it is <name/> in a form, and in an element a line break
            // and the indent between the two tags. Any other text is a value, blank or not.
            String text = element.getTextContent();
            return text.isEmpty() || text.matches("\\n\\t*") ? new Node.Val("", Node.Kind.EMPTY) : new Node.Val(text, Node.Kind.TEXT);
        }
        Map<String, Node> fields = new LinkedHashMap<>();
        for (Element child : children) {
            String name = child.getTagName();
            Node value = node(child, unknownLists);
            Node before = fields.get(name);
            if (before == null) {
                fields.put(name, LISTS.contains(name) ? new Node.Arr(new ArrayList<>(List.of(value))) : value);
            } else if (before instanceof Node.Arr(List<Node> items)) {
                items.add(value);
            } else {
                // a repeated name the schemas do not declare as a list
                unknownLists.add(name);
                fields.put(name, new Node.Arr(new ArrayList<>(List.of(before, value))));
            }
        }
        return new Node.Obj(fields);
    }
}
