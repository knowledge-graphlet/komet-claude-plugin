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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The import of a record of the NIH CDE Repository, as text: the IKE Document with its
 * questionnaire block, the document that keeps the record as received, and the report. Nothing
 * here reads or writes a knowledge base; {@link CdeExchange} keeps the two documents in one.
 *
 * <p>A record is text from outside. It is read only by {@link CdeRecordReader}, which refuses a
 * document type declaration and reads no external entity, and an identifier that a record gives
 * is used to ask for another record only when it is letters, digits, hyphens and underscores.
 *
 * <p>Whether a form that the repository marks as copyrighted, or as not to be rendered, may be
 * brought in for reading is decision 5 of {@code plan-2026-12-23-cde-xml-exchange}, which is open.
 * Until it is ruled such a record is not brought in, and the refusal names the mark.
 */
public final class CdeImport {

    private CdeImport() {
    }

    /**
     * A record's text and where it came from.
     *
     * @param from where the text was received from: an address, or a file's name
     * @param text the text, XML or JSON
     */
    public record Source(String from, String text) {
    }

    /**
     * What an import gives.
     *
     * @param title         the title of the IKE Document: the record's name
     * @param record        the record, as {@code nih-cde:FJKBiPuDC}
     * @param document      the IKE Document's text, which does not yet name the document that keeps the record
     * @param blockId       the id of the questionnaire block in the IKE Document
     * @param receivedTitle the title of the document that keeps the record as received
     * @param received      that document's text, with the report as its last section
     * @param report        the report
     * @param writtenFrom   the public id of the IKE Document that the record was written from, where the record keeps
     *                      that document's block and names it
     */
    public record Imported(String title, String record, String document, String blockId, String receivedTitle, String received,
                           CdeExchangeReport report, Optional<UUID> writtenFrom) {

        /**
         * @param receivedDocument the public id of the document that keeps the record as received
         * @return the IKE Document's text, naming that document in its header
         */
        public String documentNaming(UUID receivedDocument) {
            return naming(document, receivedDocument);
        }
    }

    /** A record that is not brought in, with the reason as its message and a report that says the same. */
    public static final class Refused extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient CdeExchangeReport report;

        Refused(String reason, CdeExchangeReport report) {
            super(reason);
            this.report = report;
        }

        /** @return the report, whose one row says why the record was not brought in */
        public CdeExchangeReport report() {
            return report;
        }
    }

    /**
     * Makes the two documents of an import.
     *
     * @param record   the record's text and where it came from
     * @param elements the text of the record of a data element by its identifier, for the elements a form asks;
     *                 empty where the element's record is not to be had
     * @param when     when the record was received
     * @return the documents and the report
     * @throws Refused when the text is not a record, when the repository marks the record as copyrighted or as
     *                 not to be rendered, or when its text cannot be kept
     */
    public static Imported of(Source record, Function<String, Optional<Source>> elements, Instant when) {
        return of(record, elements, CodeConcepts.NONE, when, report -> { });
    }

    /**
     * Makes the two documents of an import, with the concepts of a knowledge base and with rows in the report that
     * only the caller can give.
     *
     * <p>The report is kept whole as the last section of the document that keeps the record, so every row has to
     * be in it before that document is written. What the caller knows only once the elements' records were asked
     * for, as where each came from, it adds in {@code more}.
     *
     * @param record   the record's text and where it came from
     * @param elements the text of the record of a data element by its identifier
     * @param concepts finds the concept of a code: an answer whose name the repository hides is written with the
     *                 concept's name, and the report says which codes have a concept and which have none
     * @param when     when the record was received
     * @param more     adds the caller's rows to the report, after every record was read and before the documents are written
     * @return the documents and the report
     * @throws Refused as {@link #of(Source, Function, Instant)}
     */
    static Imported of(Source record, Function<String, Optional<Source>> elements, CodeConcepts concepts, Instant when,
                       Consumer<CdeExchangeReport> more) {
        CdeRecord read;
        try {
            read = CdeRecordReader.read(record.text());
        } catch (RuntimeException notRead) {
            throw refused("a record", "This is not a record of the NIH CDE Repository that can be read: " + reason(notRead),
                    "a text that is not read as a record");
        }
        if (!ReceivedRecords.isIdentifier(read.tinyId())) {
            throw refused("a record", "This record has no identifier of the NIH CDE Repository, so it is not brought in.",
                    "a record with no identifier");
        }
        String name = ReceivedRecords.name(read);
        List<String> marks = read.licenceMarks();
        if (!marks.isEmpty()) {
            String what = read.kind() == CdeRecord.Kind.FORM ? "form" : "data element";
            throw refused(name, "The NIH CDE Repository marks this " + what + " as " + String.join(" and as ", marks)
                    + ", so it is not brought in. Whether such a " + what + " may be brought in for reading is not yet decided.",
                    "a " + what + " marked as " + String.join(" and as ", marks));
        }

        List<ReceivedRecords.Received> kept = new ArrayList<>();
        Map<String, String> notRead = new LinkedHashMap<>();
        CdeToQuestionnaire.Result result;
        try {
            kept.add(new ReceivedRecords.Received(name, read.format(), ReceivedRecords.kept(read.format(), record.text())));
            if (read.kind() == CdeRecord.Kind.FORM) {
                result = CdeToQuestionnaire.form(read, id -> element(id, elements, kept, notRead), concepts);
            } else {
                result = CdeToQuestionnaire.element(read, concepts);
            }
        } catch (ReceivedRecords.NotKept notKept) {
            throw refused(name, notKept.getMessage(), "a record whose text cannot be kept");
        }
        CdeExchangeReport report = result.report();
        notRead.forEach((id, why) -> report.note("not-read", "the record of an element that could not be read",
                CdeToQuestionnaire.REGISTRY + id + ": " + why));
        report.count("records kept as received", kept.size());
        if (concepts != CodeConcepts.NONE) {
            concepts.report(kept.stream().map(ReceivedRecords.Received::record).toList(), report);
        }
        more.accept(report);
        String received;
        try {
            received = ReceivedRecords.document(read, record.from(), when, kept, result.ofFields(), report);
        } catch (ReceivedRecords.NotKept notKept) {
            throw refused(name, notKept.getMessage(), "a record whose report cannot be kept");
        }
        return new Imported(CdeToQuestionnaire.oneLine(read.name()), CdeToQuestionnaire.REGISTRY + read.tinyId(), result.document(),
                result.blockId(), ReceivedRecords.title(read.name()), received, report,
                result.kept() ? CdeToQuestionnaire.keptDocumentId(read.root()) : Optional.empty());
    }

    /** The record of one element a form asks, read and kept; empty when it is not to be had or cannot be read. */
    private static Optional<CdeRecord> element(String id, Function<String, Optional<Source>> elements, List<ReceivedRecords.Received> kept,
                                               Map<String, String> notRead) {
        if (!ReceivedRecords.isIdentifier(id)) {
            return Optional.empty();
        }
        Optional<Source> source = elements.apply(id);
        if (source.isEmpty()) {
            return Optional.empty();
        }
        try {
            CdeRecord element = CdeRecordReader.read(source.get().text());
            if (element.kind() != CdeRecord.Kind.ELEMENT || !id.equals(element.tinyId())) {
                notRead.put(id, "the text received is not the record of this element");
                return Optional.empty();
            }
            kept.add(new ReceivedRecords.Received(ReceivedRecords.name(element), element.format(),
                    ReceivedRecords.kept(element.format(), source.get().text())));
            return Optional.of(element);
        } catch (RuntimeException unread) {
            notRead.put(id, reason(unread));
            return Optional.empty();
        }
    }

    /**
     * @param document         an IKE Document's text, as an import writes it
     * @param receivedDocument the public id of the document that keeps the record as received
     * @return the text with that id as an attribute of its header, after the attribute that names the record
     */
    static String naming(String document, UUID receivedDocument) {
        String after = ":" + CdeToQuestionnaire.RECORD_ATTRIBUTE + ": ";
        StringBuilder named = new StringBuilder();
        boolean written = false;
        for (String line : document.split("\n", -1)) {
            if (!named.isEmpty()) {
                named.append('\n');
            }
            named.append(line);
            if (!written && line.startsWith(after)) {
                named.append('\n').append(':').append(ReceivedRecords.ATTRIBUTE).append(": ").append(receivedDocument);
                written = true;
            }
        }
        return named.toString();
    }

    private static Refused refused(String record, String reason, String item) {
        CdeExchangeReport report = new CdeExchangeReport(record);
        report.note("refused", item, reason);
        return new Refused(reason, report);
    }

    private static String reason(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && (cause.getMessage() == null || cause.getMessage().isBlank())) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : CdeToQuestionnaire.oneLine(message);
    }
}
