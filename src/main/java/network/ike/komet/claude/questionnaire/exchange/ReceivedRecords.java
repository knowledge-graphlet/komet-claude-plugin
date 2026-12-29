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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The records of the NIH CDE Repository as they were received, as the text of a document: the
 * second document of an import, which the IKE Document made from the record names by its public
 * id (decision 3 of {@code plan-2026-12-23-cde-xml-exchange}, ruled by KEC on 2026-12-23). An
 * export starts from this text.
 *
 * <p>Each record is a listing of the document, under a heading that names it, with its format, its
 * name and the SHA-256 of its text in the listing's attributes:
 * <pre>
 * == Form FJKBiPuDC
 *
 * [source,json,id=form-FJKBiPuDC,sha256=…]
 * ----
 * {"stewardOrg":{"name":"Project 5 (COVID-19)"}, …}
 * ----
 * </pre>
 *
 * <p>A record is text from outside, and a document's lines are read as AsciiDoc, so the text is
 * kept in a form in which no line of it can be read as anything but a line of its listing
 * ({@link #kept(CdeRecord.Format, String)}). JSON is kept as received. In XML a line break inside
 * a value is written {@code &#10;} and a carriage return {@code &#13;}, which say the same to a
 * reader of XML. The reader that made the record reads the kept text again, and a text that does
 * not give the same record is not kept.
 *
 * <p>After the records stands the questionnaire that the import wrote from them, with its id, which
 * an export compares the IKE Document with. A document made before it was kept has no such section;
 * an export of it compares with what the fields of the record give.
 *
 * <p>The last section of the document is the report of the import, whole: every row of
 * {@link CdeExchangeReport}, so that what the import did with the record stays with the record
 * (ruled by KEC on 2026-12-23). An export does not read it. A document made before the report was
 * kept has no such section, and is read and exported as before.
 */
final class ReceivedRecords {

    private ReceivedRecords() {
    }

    /** The attribute of an IKE Document's header that names this document, by its public id. */
    static final String ATTRIBUTE = "cde-record-as-received";

    /** The attribute of this document's own header that says when the records were received. */
    private static final String RECEIVED_ATTRIBUTE = "cde-received";

    /**
     * One record as it is kept.
     *
     * @param name   the record's name here: {@code form-} or {@code de-}, then its identifier
     * @param format what it was received as
     * @param text   its text, as it is kept
     */
    record Received(String name, CdeRecord.Format format, String text) {

        /** @return the record, read from the kept text by the reader that refuses a document type declaration */
        CdeRecord record() {
            return CdeRecordReader.read(text);
        }
    }

    /** A text that cannot be kept, or a document that no longer has the text it was given. */
    static final class NotKept extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotKept(String reason) {
            super(reason);
        }
    }

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    /**
     * @param identifier a record's identifier, as the repository or a record gives it
     * @return whether it can stand in an address, a file name and a listing's attributes
     */
    static boolean isIdentifier(String identifier) {
        return identifier != null && IDENTIFIER.matcher(identifier).matches();
    }

    /**
     * @param record a record
     * @return its name here: {@code form-} or {@code de-}, then its identifier
     */
    static String name(CdeRecord record) {
        return (record.kind() == CdeRecord.Kind.FORM ? "form-" : "de-") + record.tinyId();
    }

    // ---- the text as it is kept -----------------------------------------------------------------

    private static final Pattern JSON_LINE = Pattern.compile("^\\s*[\"{}\\[\\],:0-9tfn-].*$|^\\s*$");
    private static final Pattern XML_LINE = Pattern.compile("^\\s*<.*$");
    private static final Pattern HYPHENS = Pattern.compile("^\\s*-{2,}\\s*$");

    /**
     * The text of a record as it is kept: without the spaces and line breaks around it, and with
     * no line that a document could read as anything but a line of a listing.
     *
     * @param format   what the text is
     * @param received the text as received
     * @return the text to keep
     * @throws NotKept when the text has a line that cannot be kept, or the kept text does not give the same record
     */
    static String kept(CdeRecord.Format format, String received) {
        String text = received.strip();
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1).strip();
        }
        String kept = format == CdeRecord.Format.XML ? lineSafe(text) : text;
        Pattern line = format == CdeRecord.Format.XML ? XML_LINE : JSON_LINE;
        for (String each : kept.split("\n", -1)) {
            if (!line.matcher(each).matches() || HYPHENS.matcher(each).matches() || each.indexOf('\r') >= 0) {
                throw new NotKept("A line of the record does not begin as a line of " + format + " does, so the record is not kept.");
            }
        }
        if (!CdeRecordReader.read(kept).root().equals(CdeRecordReader.read(received).root())) {
            throw new NotKept("The record has a part that cannot be kept as text without changing it, so the record is not kept.");
        }
        return kept;
    }

    /**
     * XML with a carriage return written {@code &#13;} and a line break inside a value written
     * {@code &#10;}. A line break is one between two elements when the next thing after it, past
     * spaces and tabs, is a tag; every other line break stands inside a value.
     */
    private static String lineSafe(String xml) {
        StringBuilder out = new StringBuilder(xml.length() + 16);
        for (int i = 0; i < xml.length(); i++) {
            char c = xml.charAt(i);
            if (c == '\r') {
                out.append("&#13;");
            } else if (c == '\n') {
                int next = i + 1;
                while (next < xml.length() && (xml.charAt(next) == ' ' || xml.charAt(next) == '\t')) {
                    next++;
                }
                out.append(next < xml.length() && xml.charAt(next) == '<' ? "\n" : "&#10;");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * @param text a text
     * @return the SHA-256 of its UTF-8 bytes, as 64 hexadecimal digits
     */
    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // ---- the document ---------------------------------------------------------------------------

    /**
     * The title of the document that keeps a record as received.
     *
     * @param name the record's name in the repository
     * @return the title
     */
    static String title(String name) {
        return "NIH CDE record as received: " + CdeToQuestionnaire.oneLine(name);
    }

    /**
     * Writes the document.
     *
     * @param record  the record the IKE Document is made from
     * @param from    where it was received from, an address or a file's name
     * @param when    when it was received
     * @param records the record and the records of the elements it asks, each as it is kept, the record first
     * @param written the questionnaire that the import wrote from the fields of the record, and its id
     * @param report  the report of the import, with every row it is to have
     * @return the document's text
     * @throws NotKept when a line of the questionnaire or a row of the report cannot be kept as a line of the document
     */
    static String document(CdeRecord record, String from, Instant when, List<Received> records, CdeToQuestionnaire.Block written,
                           CdeExchangeReport report) {
        StringBuilder document = new StringBuilder();
        document.append("= ").append(title(record.name())).append('\n');
        document.append(':').append(CdeToQuestionnaire.RECORD_ATTRIBUTE).append(": ").append(CdeToQuestionnaire.REGISTRY).append(record.tinyId()).append('\n');
        document.append(':').append(RECEIVED_ATTRIBUTE).append(": ").append(when.truncatedTo(ChronoUnit.SECONDS)).append('\n');
        document.append(":cde-received-from: ").append(CdeToQuestionnaire.oneLine(from)).append('\n');
        document.append('\n');
        document.append("This document keeps a record of the NIH CDE Repository as it was received");
        document.append(records.size() > 1 ? ", with the record of each data element that the form asks.\n" : ".\n");
        document.append("An export of the IKE Document made from it starts from this text, so nothing here is to be changed.\n");
        document.append("Each record has the SHA-256 of its text beside it, and an export checks it.\n");
        for (Received each : records) {
            boolean form = each.name().startsWith("form-");
            document.append("\n== ").append(form ? "Form " : "Data element ").append(each.name().substring(form ? 5 : 3)).append("\n\n");
            document.append("[source,").append(each.format() == CdeRecord.Format.XML ? "xml" : "json").append(",id=").append(each.name())
                    .append(",sha256=").append(sha256(each.text())).append("]\n");
            document.append("----\n").append(each.text()).append("\n----\n");
        }
        document.append('\n').append(writtenSection(written));
        document.append('\n').append(reportSection(report));
        return document.toString();
    }

    // ---- the report of the import ---------------------------------------------------------------

    /** The heading of the document's last section, which keeps the report of the import. */
    static final String REPORT_HEADING = "== Report of the import";

    /** The heading of the section that keeps the questionnaire the import wrote. */
    static final String WRITTEN_HEADING = "== Questionnaire as the import wrote it";

    private static final Pattern WRITTEN_LISTING =
            Pattern.compile("^\\[source,text,id=import-questionnaire,block=([A-Za-z0-9_.-]*),sha256=([0-9a-f]{64})]$");

    /**
     * The questionnaire that the import wrote from the fields of the record, as a section of its
     * own. An import may write what the record's fields alone do not give again: the name that a
     * knowledge base has for a code. An export compares the document with this text, so that a
     * document nobody edited gives the record back as it was received.
     */
    private static String writtenSection(CdeToQuestionnaire.Block written) {
        String text = written.text().endsWith("\n") ? written.text().substring(0, written.text().length() - 1) : written.text();
        for (String line : text.split("\n", -1)) {
            if (HYPHENS.matcher(line).matches() || line.indexOf('\r') >= 0) {
                throw new NotKept("A line of the questionnaire cannot be kept as text, so the record is not brought in.");
            }
        }
        return WRITTEN_HEADING + "\n\n"
                + "The questionnaire that the import wrote from the fields of the record. An export compares the IKE Document with it,\n"
                + "so a document that nobody edited gives the record back as it was received.\n\n"
                + "[source,text,id=import-questionnaire,block=" + written.id() + ",sha256=" + sha256(text) + "]\n----\n" + text + "\n----\n";
    }

    /**
     * Reads the questionnaire that the import wrote.
     *
     * @param document the document's text
     * @return the questionnaire and its id; empty when the document keeps none, as a document made before 2026-12-24 keeps none
     * @throws NotKept when the text is not the text that was kept
     */
    static Optional<CdeToQuestionnaire.Block> written(String document) {
        String[] lines = document.split("\n", -1);
        for (int i = 0; i + 1 < lines.length; i++) {
            if (!lines[i + 1].equals("----")) {
                continue;
            }
            Matcher written = WRITTEN_LISTING.matcher(lines[i]);
            boolean found = written.matches();
            if (!found && !LISTING.matcher(lines[i].strip()).matches()) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            int close = i + 2;
            while (close < lines.length && !lines[close].equals("----")) {
                text.append(text.isEmpty() ? "" : "\n").append(lines[close]);
                close++;
            }
            if (found) {
                if (!sha256(text.toString()).equals(written.group(2))) {
                    throw new NotKept("The questionnaire that the import wrote is no longer the text that was kept: its text was changed in this knowledge base.");
                }
                return Optional.of(new CdeToQuestionnaire.Block(text + "\n", written.group(1)));
            }
            i = close; // a record's text: no line of it is looked at
        }
        return Optional.empty();
    }

    private static final String REPORT_LISTING = "[source,tsv,id=import-report]";
    private static final Pattern RECORD_NAME = Pattern.compile("(?:form|de)-[A-Za-z0-9_-]{1,64}");

    /** The kinds of row a report can have, in the order the section explains them, each with what it says. */
    private static final Map<String, String> KINDS = kinds();

    private static Map<String, String> kinds() {
        Map<String, String> kinds = new LinkedHashMap<>();
        kinds.put("count", "how many of a thing the import met or wrote.");
        kinds.put("not-read", "the record of an element that could not be read or fetched.");
        kinds.put("no-line", "a part of the record that the questionnaire has no line for.");
        kinds.put("changed", "a text that the import did not write exactly as the record has it.");
        kinds.put("differs", "a place where the form's copy of an element is not the element's own record.");
        kinds.put("reworded", "a text of the registry that the questionnaire kept in the record has in other words.");
        kinds.put("author", "a part of the questionnaire kept in the record that the record's fields have no place for.");
        kinds.put("not-in-document", "a part of the record that the questionnaire kept in the record does not have.");
        kinds.put("concept", "a code that this knowledge base has a concept for, how many places of the records have the code, and the name and UUID of the concept, or of each where several have the code.");
        kinds.put("no-concept", "a code that this knowledge base has no concept for, and how many places of the records have the code.");
        kinds.put("field", "a field of the record, how many values it has, and where they stand in the IKE Document.");
        return kinds;
    }

    /**
     * The report of an import as the last section of the document: what the section is, the kinds
     * of row it has, and every row of the report as a line of a listing, its five parts separated
     * by tabs.
     *
     * <p>A report has texts of the record in it, and a record is text from outside. Every line of
     * the listing begins with the record's name here and a tab, so no line of it can be read as
     * anything but a line of the listing, and a character that would end a line is written as its
     * number ({@link #reportLine(String)}).
     */
    private static String reportSection(CdeExchangeReport report) {
        if (!RECORD_NAME.matcher(report.record()).matches()) {
            throw new NotKept("The report of the import names no record of the NIH CDE Repository, so it cannot be kept.");
        }
        List<CdeExchangeReport.Row> rows = report.entries();
        StringBuilder section = new StringBuilder();
        section.append(REPORT_HEADING).append("\n\n");
        section.append("What the import did with the record: what it counted, what it left out or wrote in another way,");
        section.append(" and where the values of each field of the record stand in the IKE Document.\n");
        section.append("An export does not read this section.\n");
        section.append("Each row has five parts, separated by tabs: the record, the kind of row, what the row names, how many,");
        section.append(" and the particular text, place or reason.\n");
        section.append("\nThe kinds of row:\n\n");
        KINDS.forEach((kind, says) -> {
            if (rows.stream().anyMatch(row -> row.kind().equals(kind))) {
                section.append("* `").append(kind).append("`: ").append(says).append('\n');
            }
        });
        section.append('\n').append(REPORT_LISTING).append("\n----\n");
        section.append(CdeExchangeReport.HEADER).append('\n');
        for (CdeExchangeReport.Row row : rows) {
            String line = reportLine(row.line());
            if (!line.startsWith(report.record() + "\t")) {
                throw new NotKept("A row of the report of the import does not begin with the record's name, so the report cannot be kept.");
            }
            section.append(line).append('\n');
        }
        section.append("----\n");
        return section.toString();
    }

    /**
     * A row of the report as one line of a document: a character that ends a line, or any other
     * control character but the tab between two parts, is written as its number: a backslash, the
     * letter u and four hexadecimal digits.
     *
     * @param row a row, as {@link CdeExchangeReport.Row#line()} gives it
     * @return the line
     */
    static String reportLine(String row) {
        StringBuilder line = new StringBuilder(row.length());
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (c != '\t' && (Character.isISOControl(c) || c == '\u2028' || c == '\u2029')) {
                line.append(String.format("\\u%04x", (int) c));
            } else {
                line.append(c);
            }
        }
        return line.toString();
    }

    /**
     * Reads the report a document keeps.
     *
     * @param document the document's text
     * @return the rows of the report as the document keeps them, the names of the five parts first; empty when the
     *         document has no report, as a document made before the report was kept has none
     */
    static Optional<List<String>> report(String document) {
        String[] lines = document.split("\n", -1);
        for (int i = 0; i + 1 < lines.length; i++) {
            if (!lines[i + 1].equals("----")) {
                continue;
            }
            boolean report = lines[i].equals(REPORT_LISTING);
            if (!report && !LISTING.matcher(lines[i].strip()).matches()) {
                continue;
            }
            List<String> rows = new ArrayList<>();
            int close = i + 2;
            while (close < lines.length && !lines[close].equals("----")) {
                rows.add(lines[close]);
                close++;
            }
            if (report) {
                return Optional.of(rows);
            }
            i = close; // a record's text: no line of it is looked at
        }
        return Optional.empty();
    }

    private static final Pattern LISTING = Pattern.compile("^\\[source,(xml|json),id=((?:form|de)-[A-Za-z0-9_-]{1,64}),sha256=([0-9a-f]{64})]$");

    /**
     * Reads the records a document keeps.
     *
     * @param document the document's text
     * @return the records, in order
     * @throws NotKept when a record's text is not the text that was kept
     */
    static List<Received> read(String document) {
        List<Received> records = new ArrayList<>();
        String[] lines = document.split("\n", -1);
        for (int i = 0; i + 1 < lines.length; i++) {
            Matcher listing = LISTING.matcher(lines[i].strip());
            if (!listing.matches() || !lines[i + 1].equals("----")) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            int close = i + 2;
            while (close < lines.length && !lines[close].equals("----")) {
                text.append(text.isEmpty() ? "" : "\n").append(lines[close]);
                close++;
            }
            if (!sha256(text.toString()).equals(listing.group(3))) {
                throw new NotKept("The record " + listing.group(2) + " is no longer the text that was received: its text was changed in this knowledge base.");
            }
            records.add(new Received(listing.group(2), "xml".equals(listing.group(1)) ? CdeRecord.Format.XML : CdeRecord.Format.JSON, text.toString()));
            i = close;
        }
        return records;
    }

    /**
     * @param records the records a document keeps
     * @param name    a record's name here
     * @return that record
     */
    static Optional<Received> find(List<Received> records, String name) {
        return records.stream().filter(each -> each.name().equals(name)).findFirst();
    }

    /**
     * @param records    the records a document keeps
     * @param identifier the identifier of the record the IKE Document was made from
     * @return that record: the form of that identifier, or else the data element
     */
    static Optional<Received> own(List<Received> records, String identifier) {
        return find(records, "form-" + identifier).or(() -> find(records, "de-" + identifier));
    }

    /**
     * @param header the lines of a document's header
     * @return whether the document is one that keeps records as received, and not one made from a record
     */
    static boolean keepsRecords(String header) {
        return DocumentBlocks.attribute(header, RECEIVED_ATTRIBUTE).isPresent();
    }

    /**
     * @param document the document's text
     * @return when the records were received; empty when the document does not say
     */
    static Optional<Instant> when(String document) {
        return DocumentBlocks.attribute(document, RECEIVED_ATTRIBUTE).flatMap(CdeRecord::instant);
    }
}
