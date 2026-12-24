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
import java.util.List;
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
 */
final class ReceivedRecords {

    private ReceivedRecords() {
    }

    /** The attribute of an IKE Document's header that names this document, by its public id. */
    static final String ATTRIBUTE = "cde-record-as-received";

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
     * @return the document's text
     */
    static String document(CdeRecord record, String from, Instant when, List<Received> records) {
        StringBuilder document = new StringBuilder();
        document.append("= ").append(title(record.name())).append('\n');
        document.append(':').append(CdeToQuestionnaire.RECORD_ATTRIBUTE).append(": ").append(CdeToQuestionnaire.REGISTRY).append(record.tinyId()).append('\n');
        document.append(":cde-received: ").append(when.truncatedTo(ChronoUnit.SECONDS)).append('\n');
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
        return document.toString();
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
}
