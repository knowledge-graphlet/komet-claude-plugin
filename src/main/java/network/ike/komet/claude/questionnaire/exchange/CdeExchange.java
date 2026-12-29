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

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import network.ike.komet.document.KeptHereDocuments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The exchange of an IKE Document with a record of the NIH CDE Repository, in a knowledge base
 * (stage 3 of {@code plan-2026-12-23-cde-xml-exchange}): what the three commands of Komet do once
 * the person has said which record, or which file.
 *
 * <p><em>Bringing a record in</em> makes two documents, each saved only in this knowledge base:
 * the IKE Document with the record's questionnaire block, and a document that keeps the record as
 * it was received, which the first names by its public id (decision 3). Nothing else is written:
 * no concept, no statement, and nothing that is shared. A record that is here already is compared
 * instead, and makes two documents more only when it differs from what was received.
 *
 * <p><em>Exporting</em> writes the record of an IKE Document as NLM's XML. It starts from the
 * record as received and adds only what {@link CdeExport} says (decisions 4 and 10).
 *
 * <p><em>Comparing</em> fetches the record as the repository has it now and says what differs from
 * the record as received ({@link CdeChanges}). It writes nothing.
 */
public final class CdeExchange {

    private static final Logger LOG = LoggerFactory.getLogger(CdeExchange.class);

    private CdeExchange() {
    }

    // ── what the person gave ──────────────────────────────────────────────────

    /** What the person gave to say which record: its identifier at the repository, or a file of it. */
    public sealed interface Asked permits Identifier, RecordFile {
    }

    /**
     * A record by its identifier, to fetch.
     *
     * @param id the identifier, as {@code FJKBiPuDC}
     */
    public record Identifier(String id) implements Asked {
    }

    /**
     * A record in a file, as XML or as JSON.
     *
     * @param file the file
     */
    public record RecordFile(Path file) implements Asked {
    }

    /** Why nothing was done, in words for the person; with the report, when a record was read and refused. */
    public static final class NotDone extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient CdeExchangeReport report;

        NotDone(String reason) {
            this(reason, null);
        }

        NotDone(String reason, CdeExchangeReport report) {
            super(reason);
            this.report = report;
        }

        /** @return the report of a record that was read and not brought in */
        public Optional<CdeExchangeReport> report() {
            return Optional.ofNullable(report);
        }
    }

    private static final Pattern ADDRESS = Pattern.compile("^(?:https?://)?([^/?#\\s]+)(/\\S*)?$");
    private static final Pattern IN_ADDRESS = Pattern.compile("(?:[?&]tinyId=|/api/(?:de|form)/)([A-Za-z0-9_-]{1,64})(?:[&#?].*)?$");

    /**
     * Reads what a person typed or pasted: a file's full path, an identifier, or the address of a
     * record's page at the repository, which has the identifier in it.
     *
     * @param given the text
     * @return which record it says
     * @throws NotDone when the text is none of the three
     */
    public static Asked asked(String given) {
        String text = given == null ? "" : given.strip();
        if (text.isEmpty()) {
            throw new NotDone("Give the record's identifier at the NIH CDE Repository, as FJKBiPuDC, or a file of the record.");
        }
        if (ReceivedRecords.isIdentifier(text)) {
            return new Identifier(text);
        }
        if (text.startsWith("~/")) {
            text = System.getProperty("user.home") + text.substring(1);
        }
        try {
            Path file = Path.of(text);
            if (file.isAbsolute()) {
                if (!Files.isRegularFile(file)) {
                    throw new NotDone("There is no file at " + file + ".");
                }
                return new RecordFile(file);
            }
        } catch (InvalidPathException notAPath) {
            // an address, below
        }
        return address(text).orElseThrow(() -> new NotDone("\"" + CdeToQuestionnaire.oneLine(given) + "\" is neither an identifier of the NIH CDE Repository,"
                + " as FJKBiPuDC, nor the full path of a file."));
    }

    /**
     * Reads which record an identifier or the address of a record's page names. A text that is
     * neither names none, and no file is looked for, whatever the text is.
     *
     * @param given the text
     * @return the record's identifier
     * @throws NotDone when the text is neither, or is an address of another host
     */
    public static Identifier identifier(String given) {
        String text = given == null ? "" : given.strip();
        return ReceivedRecords.isIdentifier(text) ? new Identifier(text) : address(text).orElseThrow(() -> new NotDone(
                "\"" + CdeToQuestionnaire.oneLine(text) + "\" is neither an identifier of the NIH CDE Repository, as FJKBiPuDC, nor the address of a record's page there."));
    }

    /** The record an address of the repository names; empty for a text that is no address, and refused for another host's. */
    private static Optional<Identifier> address(String text) {
        Matcher address = ADDRESS.matcher(text);
        // an address is what begins with http or names the repository; a bare file name, as form.xml, is neither
        boolean named = text.regionMatches(true, 0, "http://", 0, 7) || text.regionMatches(true, 0, "https://", 0, 8);
        if (address.matches() && (named || address.group(1).equalsIgnoreCase(CdeFetch.HOST))) {
            if (!address.group(1).equalsIgnoreCase(CdeFetch.HOST)) {
                throw new NotDone("Only a record of the NIH CDE Repository, " + CdeFetch.HOST + ", is fetched.");
            }
            Matcher id = IN_ADDRESS.matcher(address.group(2) == null ? "" : address.group(2));
            if (id.find()) {
                return Optional.of(new Identifier(id.group(1)));
            }
            throw new NotDone("This address of the NIH CDE Repository names no record: the address of a record's page has tinyId= in it.");
        }
        return Optional.empty();
    }

    // ── bringing a record in ──────────────────────────────────────────────────

    /** Which of the ways an import can go it went. In the first two it made two documents, and in the others none. */
    public enum Outcome {
        /** No document here could be compared with the record: it was brought in. */
        NEW,
        /** The record was here, and what was received now differs: it was brought in as a second pair of documents. */
        DIFFERS,
        /** The record was here, every record of it was compared, and nothing differs: the document that was here is given. */
        NOTHING_DIFFERS,
        /** The record was here, and it or a part of it was not fetched or is gone: the document that was here is given. */
        NOT_COMPARED;

        /** @return whether two documents were made */
        public boolean made() {
            return this == NEW || this == DIFFERS;
        }
    }

    /**
     * What bringing a record in made, or the document of it that was here.
     *
     * @param outcome       which of the two it is, and why
     * @param document      the anchor of the IKE Document
     * @param title         its title
     * @param received      the anchor of the document that keeps the record as received
     * @param receivedTitle that document's title
     * @param sentence      what was done, for the status line
     * @param list          what the author should know of the import, a line to a part, for Warnings and Errors; empty when there is nothing
     * @param differences   what differs from the record as it was received before, a line to a difference, for Warnings and Errors; empty when
     *                      there is nothing to list
     */
    public record Brought(Outcome outcome, PublicId document, String title, PublicId received, String receivedTitle, String sentence,
                          Optional<String> list, Optional<String> differences) {
    }

    /**
     * Brings a record in: fetches or reads it, with the record of each data element a form asks,
     * and makes the two documents. Takes as long as the repository takes to answer, so call it off
     * the JavaFX thread.
     *
     * <p>A record that is in this knowledge base already is compared first (ruled by KEC on
     * 2026-12-29). When nothing differs from what was received then, no document is made, and the
     * one that is here is given, with whatever its author changed in it. When something differs, two
     * documents are made as for a new record, and those that were here are not touched. When a
     * record of it is not fetched, no document is made either, and the sentence says that it was
     * not compared: that is never given as a record in which nothing differs.
     *
     * <p>The elements of a form that is read from a file are read from files beside it, named as
     * the repository's identifiers, {@code de-<identifier>.json} or {@code .xml}; an element with
     * no such file is fetched.
     *
     * @param asked which record
     * @param edit  the edit coordinate of the person, who is the author of the two documents
     * @return what was made, or the document that was here
     * @throws NotDone when a record that is not here is not fetched or read, when it is refused, and in a knowledge
     *                 base kept only in memory, with nothing written; and when the knowledge base does not give the
     *                 record back as received, with the document that keeps the record written and no IKE Document,
     *                 as the message says
     */
    public static Brought bring(Asked asked, EditCoordinate edit) {
        try (HttpClient http = CdeFetch.client()) {
            return bring(asked, (kind, id) -> CdeFetch.fetch(http, kind, id), edit);
        }
    }

    /**
     * As {@link #bring(Asked, EditCoordinate)}, with another way to get a record than from the repository, as a test has.
     *
     * @param repository a record by its kind and its identifier; empty when there is no such record
     */
    static Brought bring(Asked asked, BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository, EditCoordinate edit) {
        KeptHereDocuments.refusedHere().ifPresent(reason -> {
            throw new NotDone(reason);
        });
        RecordTexts texts = switch (asked) {
            case Identifier(String id) -> RecordTexts.fetched(id, repository);
            case RecordFile(Path file) -> {
                CdeImport.Source source = read(file).orElseThrow(() -> new NotDone("There is no file at " + file + "."));
                Path folder = file.toAbsolutePath().getParent();
                boolean xmlFirst = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".xml");
                yield RecordTexts.ofFile(source, id -> besideFile(folder, id, xmlFirst), repository);
            }
        };
        RecordsHere here = texts.id().map(id -> RecordsHere.of(id, texts.kind())).orElse(RecordsHere.NONE);
        if (!here.pairs().isEmpty()) {
            return again(texts, here, edit);
        }
        try {
            CdeImport.Imported imported = imported(texts, texts.record());
            String notCounted = CdeReportText.notCounted(here);
            return keep(imported, Outcome.NEW, sentence -> notCounted.isEmpty() ? sentence : sentence + " " + notCounted, Optional.empty(), edit);
        } catch (CdeFetch.NotFetched failure) {
            throw new NotDone(failure.getMessage());
        } catch (CdeImport.Refused refused) {
            throw new NotDone(refused.getMessage(), refused.report());
        }
    }

    /** The two documents of an import as text; nothing is written. */
    private static CdeImport.Imported imported(RecordTexts texts, CdeImport.Source record) {
        // where each element's record came from is known once the import has asked for them all, and is in the
        // report before the report is kept in the document
        return CdeImport.of(record, texts::element, new KnowledgeBaseCodes(Calculators.View.Default()), Instant.now(), texts::count);
    }

    /**
     * An import of a record that is here already. It is compared with the pair received last, and,
     * when it differs from that one, with those received before it, so that a record that went back
     * to what it was, or an older file of it, does not make one pair more each time.
     */
    private static Brought again(RecordTexts texts, RecordsHere here, EditCoordinate edit) {
        RecordsHere.Pair last = here.pairs().getFirst();
        CdeChanges changes;
        try {
            changes = changes(texts, last);
        } catch (CdeFetch.NotFetched failure) {
            return opened(last, Outcome.NOT_COMPARED, CdeReportText.openedNotCompared(last.title(), failure.getMessage()), Optional.empty());
        }
        if (changes.nothingDiffers()) {
            return opened(last, changes, texts);
        }
        boolean gone = changes.records().getFirst().state() == CdeChanges.State.GONE;
        if (gone || changes.differences() == 0 || !changes.in(CdeChanges.State.NOT_FETCHED).isEmpty()) {
            return opened(last, changes, texts);
        }
        for (RecordsHere.Pair earlier : here.pairs().subList(1, here.pairs().size())) {
            CdeChanges since = changes(texts, earlier);
            if (since.nothingDiffers()) {
                return opened(earlier, since, texts);
            }
        }
        CdeImport.Imported imported;
        try {
            // the text that was compared, which is had already
            CdeRecord.Kind kind = changes.records().getFirst().name().startsWith("form-") ? CdeRecord.Kind.FORM : CdeRecord.Kind.ELEMENT;
            imported = imported(texts, texts.of(kind, texts.id().orElseThrow()).orElseThrow());
        } catch (CdeImport.Refused refused) {
            throw new NotDone(refused.getMessage() + " " + last.title() + ", which was made from this record before, is as it was.", refused.report());
        }
        if (!texts.missing().isEmpty()) {
            return opened(last, changes, texts);
        }
        String title = last.title();
        return keep(imported, Outcome.DIFFERS, sentence -> CdeReportText.second(title, changes, texts.fileName(), sentence),
                CdeReportText.differences(changes, texts.fileName()), edit);
    }

    /** What differs between a pair that is here and the record as it is given now, with the questionnaire that a file's record keeps. */
    private static CdeChanges changes(RecordTexts texts, RecordsHere.Pair pair) {
        String id = texts.id().orElseThrow();
        CdeChanges changes = CdeChanges.since(CdeToQuestionnaire.REGISTRY + id, pair.text(), texts::of);
        return texts.questionnaire().filter(kept -> !pair.has(kept, id)).map(kept -> changes.with(new CdeComparison.Difference(
                "the questionnaire of an IKE Document that the record keeps", "not the one of the document here", "", ""))).orElse(changes);
    }

    private static Brought opened(RecordsHere.Pair pair, CdeChanges changes, RecordTexts texts) {
        return opened(pair, changes.nothingDiffers() ? Outcome.NOTHING_DIFFERS : Outcome.NOT_COMPARED,
                CdeReportText.opened(pair.title(), changes, texts.fileName(), pair.notRead(), texts.missing()),
                CdeReportText.differences(changes, texts.fileName()));
    }

    /** Gives the document that is here. Nothing is written. */
    private static Brought opened(RecordsHere.Pair pair, Outcome outcome, String sentence, Optional<String> differences) {
        LOG.info("{}\n{}", sentence, differences.orElse("nothing to list"));
        return new Brought(outcome, pair.document(), pair.title(), pair.received(), KeptHereDocuments.titleOf(pair.received()), sentence,
                Optional.empty(), differences);
    }

    /** The record of an element in a file beside a form's file, by the name the repository's identifier gives it. */
    private static Optional<CdeImport.Source> besideFile(Path folder, String id, boolean xmlFirst) {
        if (folder == null || !ReceivedRecords.isIdentifier(id)) {
            return Optional.empty();
        }
        for (String ending : xmlFirst ? List.of(".xml", ".json") : List.of(".json", ".xml")) {
            try {
                Optional<CdeImport.Source> found = read(folder.resolve("de-" + id + ending));
                if (found.isPresent()) {
                    return found;
                }
            } catch (NotDone unread) {
                LOG.info("The file of the element {} beside the form is not read: {}", id, unread.getMessage());
            }
        }
        return Optional.empty();
    }

    /** A file's text and its name; empty when there is no such file. */
    private static Optional<CdeImport.Source> read(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            if (Files.size(file) > CdeFetch.LIMIT) {
                throw new NotDone(file.getFileName() + " is longer than " + CdeFetch.LIMIT / (1024 * 1024) + " MB, and is not read.");
            }
            return Optional.of(new CdeImport.Source(String.valueOf(file.getFileName()), Files.readString(file, StandardCharsets.UTF_8)));
        } catch (CharacterCodingException notText) {
            throw new NotDone(file.getFileName() + " is not text in UTF-8, as a record of the NIH CDE Repository is.");
        } catch (IOException unread) {
            throw new NotDone(file.getFileName() + " could not be read: " + unread.getMessage());
        }
    }

    /**
     * Makes the two documents of an import in the knowledge base: first the document that keeps the
     * record as received, the questionnaire as the import wrote it and the report of the import,
     * which is read back and compared with what was received, written and reported, then the IKE Document, which names the first by its public id.
     *
     * @param said makes the sentence for the status line of the import's own sentence
     */
    private static Brought keep(CdeImport.Imported imported, Outcome outcome, UnaryOperator<String> said, Optional<String> differences,
                                EditCoordinate edit) {
        KeptHereDocuments.Made received;
        KeptHereDocuments.Made document;
        try {
            received = KeptHereDocuments.newDocument(imported.receivedTitle(), lines(imported.received()), edit);
            UUID receivedId = KeptHereDocuments.identity(received.anchor()).orElseThrow(() -> new NotDone(
                    "The document that keeps the record as received was written, and has no public id to name it by. No IKE Document was made."));
            String kept = KeptHereDocuments.lines(received.anchor()).map(read -> String.join("\n", read)).orElse("");
            if (!ReceivedRecords.read(kept).equals(ReceivedRecords.read(imported.received()))) {
                throw new NotDone(imported.receivedTitle() + " was written, and what the knowledge base gives back is not the record as received."
                        + " No IKE Document was made.");
            }
            if (!ReceivedRecords.written(kept).equals(ReceivedRecords.written(imported.received()))) {
                throw new NotDone(imported.receivedTitle() + " was written, and what the knowledge base gives back is not the questionnaire as the import"
                        + " wrote it. No IKE Document was made.");
            }
            if (!ReceivedRecords.report(kept).equals(ReceivedRecords.report(imported.received()))) {
                throw new NotDone(imported.receivedTitle() + " was written, and what the knowledge base gives back is not the report of the import."
                        + " No IKE Document was made.");
            }
            document = KeptHereDocuments.newDocument(imported.title(), lines(imported.documentNaming(receivedId)), edit);
        } catch (KeptHereDocuments.Refused | ReceivedRecords.NotKept refused) {
            throw new NotDone(refused.getMessage());
        }
        Optional<String> writtenFrom = imported.writtenFrom().flatMap(KeptHereDocuments::find).map(KeptHereDocuments::titleOf);
        String sentence = said.apply(CdeReportText.brought(imported, writtenFrom));
        LOG.info("{}\n{}", sentence, String.join("\n", imported.report().rows()));
        return new Brought(outcome, document.anchor(), document.title(), received.anchor(), received.title(), sentence,
                CdeReportText.list(imported.title() + " (" + imported.record() + "), brought in from the NIH CDE Repository's record.", imported.report()),
                differences);
    }

    /** A text's lines, with no empty line for a line break at its end. */
    private static List<String> lines(String text) {
        List<String> lines = new java.util.ArrayList<>(List.of(text.split("\n", -1)));
        while (!lines.isEmpty() && lines.getLast().isEmpty()) {
            lines.removeLast();
        }
        return lines;
    }

    // ── exporting ─────────────────────────────────────────────────────────────

    /**
     * Whether a document's header says that it was made from a record and names the document that
     * keeps the record: what an export needs. Quick, for a menu.
     *
     * @param lines the document's lines
     * @return whether Export NIH CDE XML… applies to it
     */
    public static boolean exportable(List<String> lines) {
        String header = String.join("\n", lines.subList(0, Math.min(lines.size(), 40)));
        return CdeExport.recordOf(header).isPresent() && CdeExport.receivedDocumentOf(header).isPresent();
    }

    /**
     * What an export wrote.
     *
     * @param file     the file
     * @param kept     whether the document's block is kept in the record's properties
     * @param sentence what was done, for the status line
     * @param list     what the author should know of, a line to a part, for Warnings and Errors; empty when there is nothing
     * @param report   the whole report
     */
    public record Written(Path file, boolean kept, String sentence, Optional<String> list, CdeExchangeReport report) {
    }

    /**
     * The record of an IKE Document as NLM's XML, ready to be written to a file.
     *
     * @param title    the document's title
     * @param exported the record's XML, the name its file is offered under, and the report
     */
    public record Prepared(String title, CdeExport.Exported exported) {

        /** @return the name the record's file is offered under, as {@code form-FJKBiPuDC.xml} */
        public String fileName() {
            return exported.fileName();
        }
    }

    /**
     * Makes the record of an IKE Document, as last saved, as NLM's XML. Nothing is written. Call it
     * off the JavaFX thread.
     *
     * @param document the document's anchor
     * @return the record, ready to be written
     * @throws NotDone when the document names no record, when the record as received is not in this knowledge base
     *                 or was changed, or when the questionnaire cannot be read
     */
    public static Prepared prepare(PublicId document) {
        Texts texts = texts(document, "export it");
        try {
            return new Prepared(KeptHereDocuments.titleOf(document), CdeExport.of(texts.document(), KeptHereDocuments.identity(document), texts.received()));
        } catch (CdeExport.Refused refused) {
            throw new NotDone(refused.getMessage());
        }
    }

    /** An IKE Document's text as last saved, and the text of the document that keeps its record as received. */
    private record Texts(String document, String received) {
    }

    /** Reads the two texts; {@code to} ends the sentence that says to bring the record in again. */
    private static Texts texts(PublicId document, String to) {
        List<String> lines = KeptHereDocuments.lines(document).orElseThrow(() -> new NotDone("The knowledge base has no text of this document."));
        String text = String.join("\n", lines) + "\n";
        UUID receivedId = CdeExport.receivedDocumentOf(text).orElseThrow(() -> new NotDone(CdeExport.recordOf(text).isPresent()
                ? "This document does not name the document that keeps its record as received: its header has no "
                + ReceivedRecords.ATTRIBUTE + " attribute. Bring the record in again to " + to + "."
                : "This document does not say which NIH CDE record it was made from: its header has no cde-record attribute."));
        PublicId received = KeptHereDocuments.find(receivedId).orElseThrow(() -> new NotDone(
                "The document that keeps the record as received is not in this knowledge base, or is in the Trash. Bring the record in again to " + to + "."));
        String kept = KeptHereDocuments.lines(received).map(read -> String.join("\n", read) + "\n").orElseThrow(() -> new NotDone(
                "The knowledge base has no text of the document that keeps the record as received."));
        return new Texts(text, kept);
    }

    // ── comparing with the record as it is now ────────────────────────────────

    /**
     * What a comparison found.
     *
     * @param sentence what was found, for the status line
     * @param list     what differs, a line to a difference, for Warnings and Errors; empty when there is nothing to list
     */
    public record Compared(String sentence, Optional<String> list) {
    }

    /**
     * Compares the record an IKE Document was made from, as it was received, with the record as the
     * NIH CDE Repository has it now, and so each element's record that was kept with it. Each is
     * fetched as JSON, since the XML of an element does not say when it was last changed. Nothing
     * is written, in either document. Takes as long as the repository takes to answer, so call it
     * off the JavaFX thread.
     *
     * @param document the document's anchor
     * @return what differs, or that nothing does
     * @throws NotDone when the document names no record, when the record as received is not in this knowledge base
     *                 or was changed, and when the record is not fetched, which the message says is not the same as
     *                 a record in which nothing differs
     */
    public static Compared compare(PublicId document) {
        Texts texts = texts(document, "compare it");
        String record = CdeExport.recordOf(texts.document()).orElseThrow(() -> new NotDone(
                "This document does not say which NIH CDE record it was made from: its header has no cde-record attribute."));
        CdeChanges changes;
        try (HttpClient http = CdeFetch.client()) {
            changes = CdeChanges.since(record, texts.received(), (kind, id) -> CdeFetch.fetch(http, kind, id));
        } catch (CdeFetch.NotFetched failure) {
            throw new NotDone("Not compared, so whether the record has changed is not known. " + failure.getMessage());
        } catch (ReceivedRecords.NotKept changed) {
            throw new NotDone(changed.getMessage() + " Bring the record in again to compare it.");
        }
        String sentence = CdeReportText.compared(changes);
        Optional<String> list = CdeReportText.differences(changes);
        LOG.info("{}\n{}", sentence, list.orElse("nothing to list"));
        return new Compared(sentence, list);
    }

    /**
     * Writes a prepared record to a file, which is replaced when it is there.
     *
     * @param prepared the record
     * @param file     the file
     * @return what was written
     * @throws NotDone when the file cannot be written
     */
    public static Written write(Prepared prepared, Path file) {
        CdeExport.Exported exported = prepared.exported();
        try {
            // NLM's XML ends with no line break, and is written so
            Files.writeString(file, exported.xml(), StandardCharsets.UTF_8);
        } catch (IOException notWritten) {
            throw new NotDone(file + " could not be written: " + notWritten.getMessage());
        }
        String sentence = CdeReportText.exported(exported, file.toString());
        LOG.info("{}\n{}", sentence, String.join("\n", exported.report().rows()));
        return new Written(file, exported.kept(), sentence,
                CdeReportText.list(prepared.title() + ", written as NIH CDE XML to " + file + ".", exported.report()), exported.report());
    }
}
