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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Writes a record of the NIH CDE Repository as NLM's own XML, from the record as received.
 *
 * <p>NLM writes the XML of an element and the XML of a form in two ways, and the writer follows
 * each, so that a record read from NLM's XML is written back as the same text.
 * <ul>
 *   <li>An element begins with an XML declaration. Each element of it is on a line of its own,
 *       indented by tabs. The five characters {@code & < > " '} are written as entities. An
 *       object with nothing in it is its two tags with a line break between them.</li>
 *   <li>A form is one line with no declaration. Only {@code &} and {@code <} are written as
 *       entities. An object with nothing in it is {@code <name/>}.</li>
 * </ul>
 * In both, a list is a repeated element and an empty list is left out.
 *
 * <p>A record that came as JSON is written as NLM writes the same record: without the record's
 * {@code _id} and its {@code history}, for an element without {@code updated}, and with an
 * element's dates in the clock form of NLM's XML. Each of these is counted in {@link Written}.
 */
final class CdeRecordWriter {

    private CdeRecordWriter() {
    }

    /**
     * A record as XML.
     *
     * @param xml     the text
     * @param leftOut what of the JSON is not written, by name, with how many
     * @param dates   how many dates were written in the clock form
     */
    record Written(String xml, Map<String, Integer> leftOut, int dates) {
    }

    /** The fields of a record's JSON that NLM's XML does not have. */
    private static final Set<String> NOT_IN_XML = Set.of("_id", "history");
    /** The field of an element's JSON that NLM's XML of an element does not have. */
    private static final String NOT_IN_ELEMENT_XML = "updated";
    /** The names whose value is a moment. NLM's XML of an element writes it in a clock form. */
    private static final Set<String> MOMENTS = Set.of("created", "imported", "updated", "uploadDate", "effectiveDate", "untilDate");
    private static final Pattern ISO = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z$");
    /** The form of a JavaScript date as a string, in the time zone of NLM's server. */
    private static final DateTimeFormatter CLOCK = DateTimeFormatter
            .ofPattern("EEE MMM dd yyyy HH:mm:ss 'GMT'Z '('zzzz')'", Locale.US).withZone(ZoneId.of("America/New_York"));

    /** Writes a record. */
    static Written write(CdeRecord record) {
        Writer writer = new Writer(record.kind() == CdeRecord.Kind.ELEMENT, record.format() == CdeRecord.Format.JSON);
        return writer.record(record.root());
    }

    private static final class Writer {
        private final boolean element;
        private final boolean fromJson;
        private final StringBuilder out = new StringBuilder();
        private final Map<String, Integer> leftOut = new java.util.TreeMap<>();
        private int dates;

        Writer(boolean element, boolean fromJson) {
            this.element = element;
            this.fromJson = fromJson;
        }

        Written record(Node root) {
            String name = element ? "dataElement" : "element";
            if (element) {
                out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            }
            if (!(root instanceof Node.Obj(Map<String, Node> fields))) {
                throw new IllegalArgumentException("a record is an object");
            }
            List<Map.Entry<String, Node>> written = new ArrayList<>();
            for (Map.Entry<String, Node> field : fields.entrySet()) {
                boolean skipped = fromJson && (NOT_IN_XML.contains(field.getKey()) || (element && NOT_IN_ELEMENT_XML.equals(field.getKey())));
                if (skipped) {
                    if (!field.getValue().isEmpty()) {
                        leftOut.merge(field.getKey(), 1, Integer::sum);
                    }
                } else {
                    written.add(field);
                }
            }
            object(name, written, 0);
            return new Written(out.toString(), leftOut, dates);
        }

        /** Writes a value under a name; returns whether anything was written. */
        private boolean value(String name, Node node, int depth) {
            switch (node) {
                case Node.Val(String text, Node.Kind kind) -> {
                    if (kind == Node.Kind.NULL) {
                        leftOut.merge("a null", 1, Integer::sum);
                        return false;
                    }
                    if (kind == Node.Kind.EMPTY || (kind == Node.Kind.TEXT && text.isEmpty())) {
                        empty(name, depth);
                    } else {
                        indent(depth);
                        out.append('<').append(name).append('>').append(escape(moment(name, text, kind))).append("</").append(name).append('>');
                    }
                    return true;
                }
                case Node.Arr(List<Node> items) -> {
                    boolean any = false;
                    for (Node item : items) {
                        int before = out.length();
                        if (any && element) {
                            out.append('\n');
                        }
                        // a list inside a list has no form in this XML; each inner item is written under the same name
                        if (value(name, item, depth)) {
                            any = true;
                        } else {
                            out.setLength(before);
                        }
                    }
                    return any;
                }
                case Node.Obj(Map<String, Node> fields) -> {
                    object(name, new ArrayList<>(fields.entrySet()), depth);
                    return true;
                }
            }
        }

        private void object(String name, List<Map.Entry<String, Node>> fields, int depth) {
            int start = out.length();
            indent(depth);
            out.append('<').append(name).append('>');
            boolean any = false;
            for (Map.Entry<String, Node> field : fields) {
                int before = out.length();
                if (element) {
                    out.append('\n');
                }
                if (value(field.getKey(), field.getValue(), depth + 1)) {
                    any = true;
                } else {
                    out.setLength(before);
                }
            }
            if (!any) {
                out.setLength(start);
                empty(name, depth);
                return;
            }
            if (element) {
                out.append('\n');
                indent(depth);
            }
            out.append("</").append(name).append('>');
        }

        /** An object with nothing in it, or a text with nothing in it. */
        private void empty(String name, int depth) {
            indent(depth);
            if (element) {
                out.append('<').append(name).append(">\n");
                indent(depth);
                out.append("</").append(name).append('>');
            } else {
                out.append('<').append(name).append("/>");
            }
        }

        private void indent(int depth) {
            if (element) {
                out.repeat('\t', depth);
            }
        }

        /** A moment of an element's JSON in the clock form of NLM's XML; any other text as it is. */
        private String moment(String name, String text, Node.Kind kind) {
            if (!fromJson || !element || kind != Node.Kind.TEXT || !MOMENTS.contains(name) || !ISO.matcher(text).matches()) {
                return text;
            }
            try {
                String clock = CLOCK.format(Instant.parse(text));
                dates++;
                return clock;
            } catch (DateTimeParseException notAMoment) {
                return text;
            }
        }

        private String escape(String text) {
            StringBuilder escaped = null;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                String entity = switch (c) {
                    case '&' -> "&amp;";
                    case '<' -> "&lt;";
                    case '>' -> element ? "&gt;" : null;
                    case '"' -> element ? "&quot;" : null;
                    case '\'' -> element ? "&apos;" : null;
                    default -> null;
                };
                if (entity != null) {
                    if (escaped == null) {
                        escaped = new StringBuilder(text.length() + 16).append(text, 0, i);
                    }
                    escaped.append(entity);
                } else if (escaped != null) {
                    escaped.append(c);
                }
            }
            return escaped == null ? text : escaped.toString();
        }
    }
}
