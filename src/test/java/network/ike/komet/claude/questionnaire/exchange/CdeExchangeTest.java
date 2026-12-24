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

import network.ike.komet.claude.questionnaire.QuestionnaireText;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The exchange of records of the NIH CDE Repository with IKE Documents, on records as NLM gave
 * them out on 2026-12-23: the writer against NLM's own text, the round trip, a document with
 * known edits, the two documents of an import, the report that the second of them keeps, and what
 * is done with a record that is not what it should be.
 *
 * <p>The records are twelve of those fetched for the plan of that day, in the folder
 * {@code records} beside this class, each as XML and as JSON with the address it came from in
 * {@code SOURCES.tsv}: the test bundle {@code form-FJKBiPuDC} with the eight data elements it
 * asks, and three elements read alone, {@code de-OuzUhJWlcv}, {@code de-BSeZ6eUzit} and
 * {@code de-zCnGiiddHE}. None has a mark of copyright or of not to be rendered. The folder
 * {@code before-report} has the document that the import of {@code de-OuzUhJWlcv.xml} wrote before
 * the report was kept in it, as that code wrote it.
 *
 * <p>The same checks run on every record of another folder when the system property
 * {@code cde.exchange.records} names one, as the 571 records NIH endorses, which are not in the
 * repository.
 */
class CdeExchangeTest {

    private static final String BUNDLE = "form-FJKBiPuDC";
    private static final Instant WHEN = Instant.parse("2026-12-23T20:31:49Z");
    private static final UUID DOCUMENT = UUID.fromString("6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10");
    private static final UUID RECEIVED = UUID.fromString("0b9d6a52-3c1f-4d7e-9a44-5e2f8c7b1a90");

    // ---- the records ----------------------------------------------------------------------------

    private static Path resources() {
        try {
            return Path.of(CdeExchangeTest.class.getResource("records/SOURCES.tsv").toURI()).getParent();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The names of the records of a folder that are there as XML and as JSON, in order. */
    private static List<String> names(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".xml"))
                    .map(name -> name.substring(0, name.length() - 4)).filter(name -> Files.exists(folder.resolve(name + ".json")))
                    .sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(Path folder, String name, CdeRecord.Format format) {
        try {
            return Files.readString(folder.resolve(name + (format == CdeRecord.Format.XML ? ".xml" : ".json")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Optional<CdeImport.Source> source(Path folder, String name, CdeRecord.Format format) {
        Path file = folder.resolve(name + (format == CdeRecord.Format.XML ? ".xml" : ".json"));
        return Files.exists(file) ? Optional.of(new CdeImport.Source(file.getFileName().toString(), text(folder, name, format))) : Optional.empty();
    }

    private static Function<String, Optional<CdeRecord>> elements(Path folder, CdeRecord.Format format) {
        return id -> source(folder, "de-" + id, format).map(source -> CdeRecordReader.read(source.text()));
    }

    private static CdeToQuestionnaire.Result read(CdeRecord record, Function<String, Optional<CdeRecord>> elements) {
        return record.kind() == CdeRecord.Kind.FORM ? CdeToQuestionnaire.form(record, elements) : CdeToQuestionnaire.element(record);
    }

    private static CdeImport.Imported imported(Path folder, String name, CdeRecord.Format format) {
        return CdeImport.of(source(folder, name, format).orElseThrow(), id -> source(folder, "de-" + id, format), WHEN);
    }

    /** The document that an import wrote for a record before the report was kept in it. */
    private static String beforeTheReport(String name) {
        try {
            return Files.readString(resources().resolveSibling("before-report").resolve("received-" + name + ".txt"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- texts that differ only where two fetches do --------------------------------------------

    private static final Pattern VIEWS = Pattern.compile("<views>\\d+</views>");
    private static final Pattern BUFFER = Pattern.compile("<_id><buffer>.*?</buffer></_id>");
    private static final Pattern ID = Pattern.compile("<_id>[0-9a-f]{24}</_id>");

    /** A text with the count of reads taken out, which each fetch raises. */
    private static String withoutViews(String xml) {
        return VIEWS.matcher(xml).replaceAll("<views/>");
    }

    /** A text with every nested id taken out, as an id and as the buffer NLM's XML writes for some. */
    private static String withoutIds(String xml) {
        return ID.matcher(BUFFER.matcher(withoutViews(xml)).replaceAll("<_id/>")).replaceAll("<_id/>");
    }

    private static String withoutUpdated(String document) {
        return document.replaceAll("(?m)^:cde-record-updated: .*\\n", "");
    }

    /** The first place two texts differ, with a few characters of each around it. */
    private static String firstDifference(String one, String other) {
        int at = 0;
        while (at < one.length() && at < other.length() && one.charAt(at) == other.charAt(at)) {
            at++;
        }
        return "at " + at + ": \"" + around(one, at) + "\" and \"" + around(other, at) + "\"";
    }

    private static String around(String text, int at) {
        return text.substring(Math.max(0, at - 60), Math.min(text.length(), at + 60)).replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r");
    }

    /** A text as JSON writes it. */
    private static String jsonText(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    private static String replaced(String text, String old, String with) {
        int at = text.indexOf(old);
        if (at < 0 || text.indexOf(old, at + 1) >= 0) {
            throw new IllegalStateException("the test expects this text once: " + old);
        }
        return text.substring(0, at) + with + text.substring(at + old.length());
    }

    // ---- the checks of one record, each giving what it found wrong ------------------------------

    /**
     * The record's XML is read and written, and the text written is the text received. Its JSON is
     * read and written as XML, and that is NLM's XML of the same record, apart from the count of
     * reads and from the ids that NLM's XML writes as a buffer.
     */
    private static List<String> writerFaults(Path folder, String name) {
        List<String> faults = new ArrayList<>();
        String received = text(folder, name, CdeRecord.Format.XML);
        String fromXml = CdeRecordWriter.write(CdeRecordReader.read(received)).xml();
        if (!fromXml.equals(received)) {
            faults.add(name + ", from the XML: " + firstDifference(received, fromXml));
        }
        String fromJson = CdeRecordWriter.write(CdeRecordReader.read(text(folder, name, CdeRecord.Format.JSON))).xml();
        boolean same = withoutViews(fromJson).equals(withoutViews(received));
        boolean sameButBuffers = BUFFER.matcher(received).find() && withoutIds(fromJson).equals(withoutIds(received));
        if (!same && !sameButBuffers) {
            faults.add(name + ", from the JSON: " + firstDifference(withoutIds(received), withoutIds(fromJson)));
        }
        return faults;
    }

    /** The line that the round trip adds as an author's: a field every statement of the form has. */
    private static final String AUTHOR_LINE = "  subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004\n";

    /** A block with one line of an author's added beneath its first line. */
    private static String withAuthorLine(String block) {
        int end = block.indexOf('\n') + 1;
        return block.substring(0, end) + AUTHOR_LINE + block.substring(end);
    }

    /**
     * The round trip of one record, read from one of its two forms.
     * <ol>
     *   <li>The record is read into a document, and the document is written with no edit: the
     *       record written is the record as received, and no property is added.</li>
     *   <li>One line of an author's is added, and the document is written again: the record
     *       written is the record as received, the kept block and its ids apart.</li>
     *   <li>That written record is read again: the document is the document that was written.</li>
     *   <li>The document is written a second time from the record just read: the same text.</li>
     * </ol>
     */
    private static List<String> roundTripFaults(Path folder, String name, CdeRecord.Format format) {
        List<String> faults = new ArrayList<>();
        String of = name + " from " + format + ": ";
        try {
            String text = text(folder, name, format);
            CdeRecord received = CdeRecordReader.read(text);
            Function<String, Optional<CdeRecord>> elements = elements(folder, format);
            String asReceived = CdeRecordWriter.write(received).xml();
            if (format == CdeRecord.Format.XML && !asReceived.equals(text)) {
                faults.add(of + "the writer alone does not give the text received");
            }
            CdeToQuestionnaire.Result document = read(received, elements);

            // compared with the block the import wrote, and, as for a document made before that was kept, with what the fields give
            QuestionnaireToCde.Result plain = QuestionnaireToCde.export(document.block(), document.blockId(), Optional.of(DOCUMENT), received, elements,
                    Optional.of(document.ofFields()));
            if (!CdeRecordWriter.write(QuestionnaireToCde.export(document.block(), document.blockId(), Optional.of(DOCUMENT), received, elements,
                    Optional.empty()).record()).xml().equals(asReceived)) {
                faults.add(of + "written with no edit from a document that does not keep the import's block, the record is not the record as received");
            }
            if (!CdeRecordWriter.write(plain.record()).xml().equals(asReceived)) {
                faults.add(of + "written with no edit, the record is not the record as received");
            }
            if (plain.property()) {
                faults.add(of + "written with no edit, a property is added");
            }

            String edited = withAuthorLine(document.block());
            String editedId = document.blockId() + "-edited";
            String editedDocument = DocumentBlocks.withBlock(document.document(), 0, edited)
                    .replace("[questionnaire, id=" + document.blockId() + "]\n", "[questionnaire, id=" + editedId + "]\n");
            QuestionnaireToCde.Result kept = QuestionnaireToCde.export(edited, editedId, Optional.of(DOCUMENT), received, elements,
                    Optional.of(document.ofFields()));
            String written = CdeRecordWriter.write(kept.record()).xml();
            CdeRecord without = new CdeRecord(received.kind(), received.format(), kept.record().root().copy(), List.of());
            QuestionnaireToCde.drop(without.root());
            if (!kept.property() || !CdeRecordWriter.write(without).xml().equals(asReceived)) {
                faults.add(of + "written with an author's line, the record is not the record as received with the kept block beside it");
            }

            CdeRecord again = CdeRecordReader.read(written);
            CdeToQuestionnaire.Result readAgain = read(again, elements);
            // a record written from the JSON has no date of last change for an element, as NLM's XML has none
            if (!readAgain.kept() || !readAgain.block().equals(edited) || !readAgain.blockId().equals(editedId)
                    || !withoutUpdated(readAgain.document()).equals(withoutUpdated(editedDocument))) {
                faults.add(of + "read again from what was written, the document is not the document that was written");
            }
            if (!CdeToQuestionnaire.keptDocumentId(again.root()).equals(Optional.of(DOCUMENT))) {
                faults.add(of + "read again from what was written, the record does not name the document's public id");
            }

            QuestionnaireToCde.Result second = QuestionnaireToCde.export(readAgain.block(), readAgain.blockId(), Optional.of(DOCUMENT), again, elements,
                    Optional.of(readAgain.ofFields()));
            if (!CdeRecordWriter.write(second.record()).xml().equals(written)) {
                faults.add(of + "written a second time from what was read, the text is not the same");
            }
        } catch (RuntimeException e) {
            faults.add(of + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return faults;
    }

    /**
     * The block an import writes is read by the grammar with no problem, the exchange's reading of
     * it has what the import says it wrote, and no line of it is an author's.
     */
    private static List<String> grammarFaults(Path folder, String name, CdeRecord.Format format) {
        List<String> faults = new ArrayList<>();
        String of = name + " from " + format + ": ";
        CdeToQuestionnaire.Result result = read(CdeRecordReader.read(text(folder, name, format)), elements(folder, format));
        QuestionnaireText.Form form = QuestionnaireText.parse(result.block());
        form.problems().forEach(problem -> faults.add(of + "the grammar: " + problem));
        ExchangeBlock.Block block = ExchangeBlock.read(result.block());
        CdeExchangeReport report = result.report();
        if (block.entries().size() != report.counted("entries written") || block.groups().size() != report.counted("groups written")
                || block.elements().size() != report.counted("elements declared")) {
            faults.add(of + "the block read has " + block.entries().size() + " entries, " + block.groups().size() + " groups and "
                    + block.elements().size() + " elements, and the report " + report.counted("entries written") + ", "
                    + report.counted("groups written") + " and " + report.counted("elements declared"));
        }
        if (block.authorLineCount() != 0) {
            faults.add(of + "lines of the import's own block counted as an author's: " + block.authorLines());
        }
        List<DocumentBlocks.Found> found = DocumentBlocks.blocks(result.document());
        if (found.size() != 1 || !found.getFirst().text().equals(result.block()) || !found.getFirst().id().equals(result.blockId())) {
            faults.add(of + "the document does not have the block as its one questionnaire block");
        }
        return faults;
    }

    /** The text of a record as it is kept gives the same record, and every line of it begins as a line of its format. */
    private static List<String> keptFaults(Path folder, String name, CdeRecord.Format format) {
        try {
            String text = text(folder, name, format);
            String kept = ReceivedRecords.kept(format, text);
            CdeRecord record = CdeRecordReader.read(text);
            CdeToQuestionnaire.Block block = read(record, id -> Optional.empty()).ofFields();
            String document = ReceivedRecords.document(record, name, WHEN,
                    List.of(new ReceivedRecords.Received(ReceivedRecords.name(record), format, kept)), block,
                    new CdeExchangeReport(ReceivedRecords.name(record)));
            if (!ReceivedRecords.written(document).equals(Optional.of(block))) {
                return List.of(name + " from " + format + ": the questionnaire read from the document that keeps it is not the one the import wrote");
            }
            List<ReceivedRecords.Received> read = ReceivedRecords.read(document);
            boolean same = read.size() == 1 && read.getFirst().text().equals(kept) && read.getFirst().record().root().equals(record.root())
                    && CdeRecordWriter.write(read.getFirst().record()).xml().equals(CdeRecordWriter.write(record).xml());
            return same ? List.of() : List.of(name + " from " + format + ": the record read from the document that keeps it is not the record received");
        } catch (RuntimeException e) {
            return List.of(name + " from " + format + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static List<String> faultsOfEveryRecord(Path folder) {
        List<String> faults = new ArrayList<>();
        for (String name : names(folder)) {
            faults.addAll(writerFaults(folder, name));
            for (CdeRecord.Format format : CdeRecord.Format.values()) {
                faults.addAll(roundTripFaults(folder, name, format));
                faults.addAll(grammarFaults(folder, name, format));
                faults.addAll(keptFaults(folder, name, format));
            }
        }
        return faults;
    }

    // ---- the three checks of the plan -----------------------------------------------------------

    @Test
    void theRecordsChosenAreTwelve() {
        assertEquals(List.of("de-9m1o2A3Arc", "de-BSeZ6eUzit", "de-BYI70msLLb", "de-LHWDb7DfVC", "de-OuzUhJWlcv", "de-geIhD70L7Y",
                "de-oW_xo2JYx5", "de-ojlstTmIMj", "de-qqy65PaUlc", "de-uAbv9Qn36", "de-zCnGiiddHE", BUNDLE), names(resources()));
        for (String name : names(resources())) {
            assertEquals(List.of(), CdeRecordReader.read(text(resources(), name, CdeRecord.Format.JSON)).licenceMarks(), name);
        }
    }

    @Test
    void theWriterGivesNlmsOwnText() {
        List<String> faults = new ArrayList<>();
        names(resources()).forEach(name -> faults.addAll(writerFaults(resources(), name)));
        assertEquals(List.of(), faults);
    }

    @Test
    void theRoundTripGivesTheRecordAndTheDocumentBack() {
        List<String> faults = new ArrayList<>();
        for (String name : names(resources())) {
            for (CdeRecord.Format format : CdeRecord.Format.values()) {
                faults.addAll(roundTripFaults(resources(), name, format));
            }
        }
        assertEquals(List.of(), faults);
    }

    @Test
    void theGrammarReadsEveryBlockAnImportWrites() {
        List<String> faults = new ArrayList<>();
        for (String name : names(resources())) {
            for (CdeRecord.Format format : CdeRecord.Format.values()) {
                faults.addAll(grammarFaults(resources(), name, format));
            }
        }
        assertEquals(List.of(), faults);
    }

    @Test
    void theDocumentFromTheXmlIsTheDocumentFromTheJson() {
        for (String name : names(resources())) {
            CdeToQuestionnaire.Result fromJson = read(CdeRecordReader.read(text(resources(), name, CdeRecord.Format.JSON)), elements(resources(), CdeRecord.Format.JSON));
            CdeToQuestionnaire.Result fromXml = read(CdeRecordReader.read(text(resources(), name, CdeRecord.Format.XML)), elements(resources(), CdeRecord.Format.XML));
            assertEquals(fromJson.block(), fromXml.block(), name);
            // NLM's XML of an element has no date of last change
            assertEquals(withoutUpdated(fromJson.document()), withoutUpdated(fromXml.document()), name);
        }
    }

    /**
     * The test bundle with known edits: five texts of the registry in other words, and two lines
     * of the author's beneath one answer. The registry's fields are written as received, and the
     * author's words are in the kept block.
     */
    @Test
    void aDocumentWithKnownEditsKeepsTheRegistrysFieldsAndTheAuthorsWords() {
        CdeRecord received = CdeRecordReader.read(text(resources(), BUNDLE, CdeRecord.Format.JSON));
        Function<String, Optional<CdeRecord>> elements = elements(resources(), CdeRecord.Format.JSON);
        CdeToQuestionnaire.Result document = CdeToQuestionnaire.form(received, elements);
        String asReceived = CdeRecordWriter.write(received).xml();

        String reworded = document.block();
        reworded = replaced(reworded, "has been test for the presence", "has been tested for the presence");
        reworded = replaced(reworded, "choice: \"Positive for SARS\" code=NCIt:C171647", "choice: \"Positive for SARS-CoV-2\" code=NCIt:C171647");
        reworded = replaced(reworded, "choice: \"Indeterminate\" code=NCIt:C48658", "choice: \"Indeterminate\" code=SNOMEDCT:82334004");
        reworded = replaced(reworded, "entry: \"What test was performed?\"", "entry: \"Which test was performed?\"");
        reworded = replaced(reworded, "group: \"SARS-CoV-2 Test\"", "group: \"SARS-CoV-2 testing\"");
        String detected = "      choice: \"Detected\" code=NCIt:C16210\n";
        String full = replaced(reworded, detected, detected
                + "        result = [1,1] k:Presence[presence] @id=705057003\n"
                + "        disposition = k:Performed[Performed] @id=398166005\n");

        String editedId = "sars-cov-2-test-edited";
        QuestionnaireToCde.Result kept = QuestionnaireToCde.export(full, editedId, Optional.of(DOCUMENT), received, elements, Optional.of(document.ofFields()));
        String keptXml = CdeRecordWriter.write(kept.record()).xml();
        CdeRecord without = new CdeRecord(received.kind(), received.format(), kept.record().root().copy(), List.of());
        QuestionnaireToCde.drop(without.root());
        CdeToQuestionnaire.Result readKept = CdeToQuestionnaire.form(CdeRecordReader.read(keptXml), elements);

        assertEquals(5, kept.report().noted("reworded"), "texts reported as in other words");
        assertEquals(2, kept.report().counted("lines that are the author's"), "lines counted as the author's");
        assertTrue(kept.property(), "the block is kept in the record's properties");
        assertEquals(asReceived, CdeRecordWriter.write(without).xml(), "the record as received, the kept block apart");
        assertEquals(full, readKept.block(), "read again: the same block");
        assertEquals(editedId, readKept.blockId(), "read again: under the same id");
        assertEquals(5, readKept.report().noted("reworded"), "read again: the texts reported once more");
        String spoiled = replaced(keptXml, "Which test was performed?", "Which test was done?");
        assertFalse(CdeToQuestionnaire.form(CdeRecordReader.read(spoiled), elements).block().equals(full),
                "a kept block changed by one word is read as another block");
    }

    // ---- the two documents of an import, and the export from them -------------------------------

    @Test
    void anImportGivesTheDocumentAndKeepsEveryRecordAsReceived() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.JSON);
        assertEquals("Project 5 - SARS-CoV-2 Test", imported.title());
        assertEquals("nih-cde:FJKBiPuDC", imported.record());
        assertEquals("project-5-sars-cov-2-test", imported.blockId());
        assertEquals("NIH CDE record as received: Project 5 - SARS-CoV-2 Test", imported.receivedTitle());
        assertTrue(imported.document().startsWith("= Project 5 - SARS-CoV-2 Test\n:cde-record: nih-cde:FJKBiPuDC\n"), imported.document().substring(0, 80));
        assertEquals(8, imported.report().counted("element records read"));
        assertEquals(9, imported.report().counted("records kept as received"));

        List<ReceivedRecords.Received> kept = ReceivedRecords.read(imported.received());
        assertEquals(List.of(BUNDLE, "de-BYI70msLLb", "de-ojlstTmIMj", "de-LHWDb7DfVC", "de-uAbv9Qn36", "de-geIhD70L7Y", "de-qqy65PaUlc",
                "de-oW_xo2JYx5", "de-9m1o2A3Arc"), kept.stream().map(ReceivedRecords.Received::name).toList());
        for (ReceivedRecords.Received each : kept) {
            assertEquals(text(resources(), each.name(), CdeRecord.Format.JSON).strip(), each.text(), each.name());
        }

        String named = imported.documentNaming(RECEIVED);
        assertEquals(Optional.of(RECEIVED), CdeExport.receivedDocumentOf(named));
        assertEquals(Optional.of("nih-cde:FJKBiPuDC"), CdeExport.recordOf(named));
        assertEquals(imported.document(), named.replace(":cde-record-as-received: " + RECEIVED + "\n", ""));
        assertEquals(1, DocumentBlocks.blocks(named).size());
    }

    @Test
    void anExportWithNoEditIsTheRecordAsReceived() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.XML);
        CdeExport.Exported exported = CdeExport.of(imported.documentNaming(RECEIVED), Optional.of(DOCUMENT), imported.received());
        assertEquals("form-FJKBiPuDC.xml", exported.fileName());
        assertFalse(exported.kept());
        assertEquals(text(resources(), BUNDLE, CdeRecord.Format.XML), exported.xml());

        CdeImport.Imported element = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML);
        CdeExport.Exported alone = CdeExport.of(element.documentNaming(RECEIVED), Optional.of(DOCUMENT), element.received());
        assertEquals("de-OuzUhJWlcv.xml", alone.fileName());
        assertEquals(text(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML), alone.xml());
    }

    /**
     * What the first part of stage 3 is to do, on the documents' texts: the bundle is brought in,
     * one line of an author's is added, and the document is exported. The written XML is the
     * record as received with the kept block beside it, and bringing that XML in gives the same
     * block under the same id.
     */
    @Test
    void anExportAfterAnAuthorsLineKeepsTheBlockBesideTheRecordAsReceived() {
        for (CdeRecord.Format format : CdeRecord.Format.values()) {
            CdeImport.Imported imported = imported(resources(), BUNDLE, format);
            String named = imported.documentNaming(RECEIVED);
            String block = DocumentBlocks.blocks(named).getFirst().text();
            String edited = withAuthorLine(block);
            CdeExport.Exported exported = CdeExport.of(DocumentBlocks.withBlock(named, 0, edited), Optional.of(DOCUMENT), imported.received());

            assertTrue(exported.kept(), format + ": the block is kept");
            assertEquals(1, exported.report().counted("lines that are the author's"), format + ": one line is the author's");
            CdeRecord written = CdeRecordReader.read(exported.xml());
            assertEquals(Optional.of(edited), CdeToQuestionnaire.keptBlock(written.root()));
            assertEquals(Optional.of("project-5-sars-cov-2-test"), CdeToQuestionnaire.keptBlockId(written.root()));
            assertEquals(Optional.of(DOCUMENT), CdeToQuestionnaire.keptDocumentId(written.root()));
            CdeRecord without = new CdeRecord(written.kind(), written.format(), written.root().copy(), List.of());
            QuestionnaireToCde.drop(without.root());
            String asReceived = text(resources(), BUNDLE, CdeRecord.Format.XML);
            if (format == CdeRecord.Format.XML) {
                assertEquals(asReceived, CdeRecordWriter.write(without).xml(), "the record as received, the kept block apart");
            } else {
                assertEquals(withoutIds(asReceived), withoutIds(CdeRecordWriter.write(without).xml()), "NLM's XML of the record, the kept block apart");
            }

            CdeImport.Imported again = CdeImport.of(new CdeImport.Source(exported.fileName(), exported.xml()),
                    id -> source(resources(), "de-" + id, format), WHEN);
            DocumentBlocks.Found found = DocumentBlocks.blocks(again.document()).getFirst();
            assertEquals(edited, found.text(), format + ": brought in again, the same block");
            assertEquals("project-5-sars-cov-2-test", found.id());
            assertEquals(1, again.report().counted("the block is the IKE Document's own, kept in the record's properties"));
            CdeExport.Exported second = CdeExport.of(again.documentNaming(RECEIVED), Optional.of(DOCUMENT), again.received());
            assertEquals(exported.xml(), second.xml(), format + ": exported again, the same text");
        }
    }

    // ---- what Komet asks and says ---------------------------------------------------------------

    @Test
    void whatAPersonGivesIsAnIdentifierAFileOrTheAddressOfARecordsPage() throws IOException {
        assertEquals(new CdeExchange.Identifier("FJKBiPuDC"), CdeExchange.asked("  FJKBiPuDC "));
        assertEquals(new CdeExchange.Identifier("oW_xo2JYx5"), CdeExchange.asked("oW_xo2JYx5"));
        assertEquals(new CdeExchange.Identifier("FJKBiPuDC"), CdeExchange.asked("https://cde.nlm.nih.gov/formView?tinyId=FJKBiPuDC"));
        assertEquals(new CdeExchange.Identifier("OuzUhJWlcv"), CdeExchange.asked("cde.nlm.nih.gov/deView?tinyId=OuzUhJWlcv&tab=general"));
        assertEquals(new CdeExchange.Identifier("FJKBiPuDC"), CdeExchange.asked("https://cde.nlm.nih.gov/api/form/FJKBiPuDC?type=xml"));

        Path file = Files.createTempFile("form-FJKBiPuDC", ".xml");
        try {
            assertEquals(new CdeExchange.RecordFile(file), CdeExchange.asked(file.toString()));
        } finally {
            Files.delete(file);
        }
        assertEquals("There is no file at " + file + ".", notDone(file.toString()), "a file that is not there");

        assertEquals("Only a record of the NIH CDE Repository, cde.nlm.nih.gov, is fetched.", notDone("https://example.org/formView?tinyId=FJKBiPuDC"),
                "no other host is asked for anything");
        assertEquals("Only a record of the NIH CDE Repository, cde.nlm.nih.gov, is fetched.", notDone("http://cde.nlm.nih.gov.example.org/api/de/OuzUhJWlcv"));
        assertTrue(notDone("https://cde.nlm.nih.gov/home").startsWith("This address of the NIH CDE Repository names no record"));
        assertTrue(notDone("form.xml").endsWith("nor the full path of a file."), "a bare file name is not taken for an address");
        assertTrue(notDone("two words").endsWith("nor the full path of a file."));
        assertTrue(notDone("  ").startsWith("Give the record's identifier"));
        assertTrue(notDone(null).startsWith("Give the record's identifier"));
    }

    private static String notDone(String given) {
        return assertThrows(CdeExchange.NotDone.class, () -> CdeExchange.asked(given)).getMessage();
    }

    @Test
    void theSentenceAndTheListSayWhatAnImportDid() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.JSON);
        assertEquals("Brought in Project 5 - SARS-CoV-2 Test (nih-cde:FJKBiPuDC): 8 questions, 5 written as entries."
                        + " 5 parts of the record have no line in the questionnaire, 2 texts are written in another way."
                        + " The list is in Warnings and Errors."
                        + " The record as received is kept in a second document, NIH CDE record as received: Project 5 - SARS-CoV-2 Test."
                        + " Both are saved only in this knowledge base.",
                CdeReportText.brought(imported, Optional.empty()));

        String list = CdeReportText.list("The first line.", imported.report()).orElseThrow();
        List<String> lines = list.lines().toList();
        assertEquals("The first line.", lines.getFirst());
        assertEquals(8, lines.size(), "the first line and the seven things an author should know of:\n" + list);
        assertEquals("- No line in the questionnaire: a text answer \u2014 \"SARS-CoV-2 Test Specify Other Type\" nih-cde:LHWDb7DfVC", lines.get(1));
        assertEquals("- Written in another way: the mark (Primary) taken off a code \u2014 \"N/A or not reported\": C48660:C37998:C43234(Primary)", lines.getLast());
        assertTrue(lines.stream().noneMatch(line -> line.contains("\t")), "no row of the report's table as it is");

        // a record whose fields give everything back has nothing to list, and its sentence does not send the person to a list
        CdeImport.Imported element = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON);
        if (CdeReportText.list("The first line.", element.report()).isEmpty()) {
            assertFalse(CdeReportText.brought(element, Optional.empty()).contains("Warnings and Errors"));
        } else {
            assertTrue(CdeReportText.brought(element, Optional.empty()).contains("The list is in Warnings and Errors."));
        }
        assertTrue(CdeReportText.brought(imported, Optional.of("An earlier document")).contains(
                "The record was written from An earlier document, which is in this knowledge base: this is a new document beside it."));
    }

    @Test
    void theSentenceSaysWhatAnExportWrote() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.XML);
        String named = imported.documentNaming(RECEIVED);
        assertTrue(CdeExchange.exportable(named.lines().toList()), "its header names the record and the document that keeps it as received");
        assertFalse(CdeExchange.exportable(imported.document().lines().toList()), "not before it names the second document");
        assertFalse(CdeExchange.exportable(List.of("= A document of another kind", "", "A paragraph.")));

        CdeExport.Exported asReceived = CdeExport.of(named, Optional.of(DOCUMENT), imported.received());
        assertEquals("Wrote /a/folder/form-FJKBiPuDC.xml: the record as received. The questionnaire is as the import wrote it, so nothing is added.",
                CdeReportText.exported(asReceived, "/a/folder/form-FJKBiPuDC.xml"));

        String edited = withAuthorLine(DocumentBlocks.blocks(named).getFirst().text());
        CdeExport.Exported kept = CdeExport.of(DocumentBlocks.withBlock(named, 0, edited), Optional.of(DOCUMENT), imported.received());
        assertEquals("Wrote /a/folder/form-FJKBiPuDC.xml: the record as received, with the questionnaire kept in its properties and named in its ids."
                + " 1 line is the author's.", CdeReportText.exported(kept, "/a/folder/form-FJKBiPuDC.xml"));
    }

    // ---- a record that is not what it should be -------------------------------------------------

    @Test
    void aFormMarkedAsCopyrightedOrNotToBeRenderedIsNotBroughtIn() {
        String json = text(resources(), BUNDLE, CdeRecord.Format.JSON).replaceFirst("^\\{", "{\"isCopyrighted\":true,");
        CdeImport.Refused copyrighted = assertThrows(CdeImport.Refused.class,
                () -> CdeImport.of(new CdeImport.Source("a test", json), id -> Optional.empty(), WHEN));
        assertTrue(copyrighted.getMessage().contains("marks this form as copyrighted (isCopyrighted)"), copyrighted.getMessage());
        assertEquals(1, copyrighted.report().noted("refused"));
        assertTrue(copyrighted.report().rows().getLast().contains("a form marked as copyrighted (isCopyrighted)"), copyrighted.report().rows().getLast());

        String xml = text(resources(), BUNDLE, CdeRecord.Format.XML).replaceFirst("^<element>", "<element><noRenderAllowed>true</noRenderAllowed>");
        CdeImport.Refused notRendered = assertThrows(CdeImport.Refused.class,
                () -> CdeImport.of(new CdeImport.Source("a test", xml), id -> Optional.empty(), WHEN));
        assertTrue(notRendered.getMessage().contains("not to be rendered (noRenderAllowed)"), notRendered.getMessage());
    }

    @Test
    void aRecordWithADocumentTypeDeclarationIsNotRead() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE dataElement [<!ENTITY outside SYSTEM \"file:///etc/hosts\">]>\n"
                + "<dataElement><elementType>cde</elementType><tinyId>&outside;</tinyId></dataElement>";
        assertThrows(IllegalArgumentException.class, () -> CdeRecordReader.read(xml));
        CdeImport.Refused refused = assertThrows(CdeImport.Refused.class,
                () -> CdeImport.of(new CdeImport.Source("a test", xml), id -> Optional.empty(), WHEN));
        assertTrue(refused.getMessage().startsWith("This is not a record of the NIH CDE Repository that can be read"), refused.getMessage());
        assertThrows(CdeImport.Refused.class, () -> CdeImport.of(new CdeImport.Source("a test", "neither"), id -> Optional.empty(), WHEN));
    }

    @Test
    void aCarriageReturnAndALineBreakInAValueAreKeptAndWrittenBack() {
        String received = text(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML);
        Matcher definition = Pattern.compile("<definition>([^<]{20})").matcher(received);
        assertTrue(definition.find());
        String broken = received.substring(0, definition.end()) + "\r\nsecond line\n\tthird line" + received.substring(definition.end());

        CdeImport.Imported imported = CdeImport.of(new CdeImport.Source("a test", broken), id -> Optional.empty(), WHEN);
        ReceivedRecords.Received kept = ReceivedRecords.read(imported.received()).getFirst();
        assertTrue(kept.text().contains("&#13;&#10;second line&#10;\tthird line"), "the breaks are written as character references");
        assertFalse(kept.text().contains("\r"));
        assertTrue(kept.record().definition().contains("\r\nsecond line\n\tthird line"));
        for (String line : imported.received().split("\n", -1)) {
            assertFalse(line.startsWith("second") || line.stripLeading().startsWith("third"), line);
        }
        CdeExport.Exported exported = CdeExport.of(imported.documentNaming(RECEIVED), Optional.of(DOCUMENT), imported.received());
        assertEquals(broken, exported.xml(), "the export writes the breaks as NLM does");
    }

    // ---- the report, kept in the document that keeps the record ---------------------------------

    /**
     * Question 3 of the first part of stage 3, ruled by KEC on 2026-12-23: the whole report of an
     * import is the last section of the document that keeps the record as received. The records
     * are read from that document as before, and an export gives NLM's own text.
     */
    @Test
    void theWholeReportOfAnImportIsTheLastSectionOfTheRecordDocument() {
        for (CdeRecord.Format format : CdeRecord.Format.values()) {
            CdeImport.Imported imported = imported(resources(), BUNDLE, format);
            String received = imported.received();
            List<String> kept = ReceivedRecords.report(received).orElseThrow();
            assertEquals(imported.report().rows(), kept, "every row of the report, as the report gives it, from " + format);
            assertEquals(format == CdeRecord.Format.XML ? 107 : 110, kept.size(), "the names of the parts and a line to a row, from " + format);
            assertEquals(CdeExchangeReport.HEADER, kept.getFirst());
            assertTrue(received.endsWith("\n" + kept.getLast() + "\n----\n"), "nothing stands after the report");
            assertEquals(1, received.lines().filter(ReceivedRecords.REPORT_HEADING::equals).count());
            assertTrue(received.contains("\n* `count`: how many of a thing the import met or wrote.\n"));
            assertTrue(received.contains("\n* `field`: a field of the record, how many values it has, and where they stand in the IKE Document.\n"));
            assertFalse(received.contains("* `differs`"), "a kind that the report has no row of is not explained");

            // the records are read as before: nine, each with the SHA-256 of its text checked
            List<ReceivedRecords.Received> records = ReceivedRecords.read(received);
            assertEquals(9, records.size());
            assertEquals(records, ReceivedRecords.read(received.substring(0, received.indexOf("\n" + ReceivedRecords.REPORT_HEADING + "\n"))));
        }

        // and an export with no edit is NLM's own text, byte for byte, with the report in the document
        CdeImport.Imported fromXml = imported(resources(), BUNDLE, CdeRecord.Format.XML);
        assertTrue(ReceivedRecords.report(fromXml.received()).isPresent());
        assertEquals(text(resources(), BUNDLE, CdeRecord.Format.XML),
                CdeExport.of(fromXml.documentNaming(RECEIVED), Optional.of(DOCUMENT), fromXml.received()).xml());
    }

    @Test
    void whatOnlyTheCallerKnowsIsInTheReportBeforeItIsKept() {
        CdeImport.Imported imported = CdeImport.of(source(resources(), BUNDLE, CdeRecord.Format.XML).orElseThrow(),
                id -> source(resources(), "de-" + id, CdeRecord.Format.XML), CodeConcepts.NONE, WHEN, report -> {
                    report.count("element records fetched from the NIH CDE Repository", 8);
                    report.note("not-read", "the record of an element that could not be fetched", "nih-cde:LHWDb7DfVC: no answer");
                });
        List<String> kept = ReceivedRecords.report(imported.received()).orElseThrow();
        assertEquals(imported.report().rows(), kept);
        assertTrue(kept.contains(BUNDLE + "\tcount\telement records fetched from the NIH CDE Repository\t8\t"), String.join("\n", kept.subList(0, 20)));
        assertTrue(kept.contains(BUNDLE + "\tnot-read\tthe record of an element that could not be fetched\t1\tnih-cde:LHWDb7DfVC: no answer"));
        assertTrue(imported.received().contains("\n* `not-read`: the record of an element that could not be read or fetched.\n"));
    }

    /**
     * A document made before the report was kept has no such section. It is read as it was, and
     * the IKE Document made from it is exported as before. What the import writes now is that
     * document, character for character, with two sections after it.
     */
    @Test
    void aDocumentMadeBeforeTheReportWasKeptIsReadAndExportedAsBefore() {
        String before = beforeTheReport("de-OuzUhJWlcv");
        assertTrue(before.startsWith("= NIH CDE record as received: COVID-19 Complication Occurrence Indicator\n"));
        assertEquals(Optional.empty(), ReceivedRecords.report(before));

        CdeImport.Imported now = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML);
        assertTrue(now.received().startsWith(before + "\n" + ReceivedRecords.WRITTEN_HEADING + "\n"), firstDifference(before, now.received()));
        assertEquals(Optional.empty(), ReceivedRecords.written(before));
        assertEquals(ReceivedRecords.read(now.received()), ReceivedRecords.read(before));

        CdeExport.Exported exported = CdeExport.of(now.documentNaming(RECEIVED), Optional.of(DOCUMENT), before);
        assertFalse(exported.kept());
        assertEquals(text(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML), exported.xml());
    }

    /**
     * A report has texts of the record in it, and a record is text from outside: no text of it
     * ends the report's listing, begins a block or a directive, or is read as a record.
     */
    @Test
    void noTextOfARecordIsReadAsAnythingButARowOfTheReport() {
        String forged = "[source,xml,id=form-FJKBiPuDC,sha256=" + "0".repeat(64) + "]";
        String label = "Other type\n----\n" + forged + "\n----\n<form><tinyId>FJKBiPuDC</tinyId></form>\n----\ninclude::/etc/hosts[]\r\n"
                + ReceivedRecords.REPORT_HEADING + "\u2028after a line separator\fafter a form feed\u0085after a next line";
        // JSON writes the three characters that a line of it cannot have as their numbers
        String json = replaced(text(resources(), BUNDLE, CdeRecord.Format.JSON), "\"label\":\"SARS-CoV-2 Test Specify Other Type\"",
                "\"label\":" + jsonText(label).replace("\u2028", "\\u2028").replace("\f", "\\f").replace("\u0085", "\\u0085"));
        CdeImport.Imported imported = CdeImport.of(new CdeImport.Source("a test", json), id -> source(resources(), "de-" + id, CdeRecord.Format.JSON), WHEN);
        String received = imported.received();

        List<String> kept = ReceivedRecords.report(received).orElseThrow();
        assertEquals(imported.report().rows().size(), kept.size(), "a row to a line");
        for (String row : kept.subList(1, kept.size())) {
            assertTrue(row.startsWith(BUNDLE + "\t"), row);
            assertEquals(4, row.chars().filter(c -> c == '\t').count(), row);
            assertFalse(row.chars().anyMatch(c -> c != '\t' && (Character.isISOControl(c) || c == 0x2028 || c == 0x2029)), row);
        }
        String told = kept.stream().filter(row -> row.contains("Other type")).findFirst().orElseThrow();
        assertTrue(told.contains("Other type\\n----\\n" + forged + "\\n----\\n<form><tinyId>FJKBiPuDC</tinyId></form>\\n----\\ninclude::/etc/hosts[]\\n"
                + ReceivedRecords.REPORT_HEADING + "\\u2028after a line separator\\u000cafter a form feed\\u0085after a next line"), told);

        // the document has the nine records' listings, the questionnaire's and the report's, and no other
        assertEquals(22, received.lines().filter("----"::equals).count());
        assertEquals(1, received.lines().filter(ReceivedRecords.REPORT_HEADING::equals).count());
        for (String line : received.split("\n", -1)) {
            assertFalse(line.startsWith("include::") || line.equals(forged), line);
        }
        List<ReceivedRecords.Received> records = ReceivedRecords.read(received);
        assertEquals(9, records.size());
        assertEquals(json.strip(), records.getFirst().text(), "the record is kept as received");
    }

    @Test
    void aRowOfTheReportIsOneLineOfTheDocument() {
        assertEquals("form-A\tchanged\ta text\t1\tone\\u2028two\\u2029three\\u000cfour\\u0000five\\u0085six\\u007fseven",
                ReceivedRecords.reportLine("form-A\tchanged\ta text\t1\tone\u2028two\u2029three\ffour\u0000five\u0085six\u007fseven"));
        assertEquals("form-A\tcount\tquestions in the record\t8\t", ReceivedRecords.reportLine("form-A\tcount\tquestions in the record\t8\t"));

        // a report that names no record has rows that could begin anything, and is not kept
        CdeRecord record = CdeRecordReader.read(text(resources(), "de-OuzUhJWlcv", CdeRecord.Format.XML));
        CdeExchangeReport named = new CdeExchangeReport("----");
        named.count("questions in the record");
        assertThrows(ReceivedRecords.NotKept.class, () -> ReceivedRecords.document(record, "a test", WHEN, List.of(),
                new CdeToQuestionnaire.Block("form: \"a\"\n", "a"), named));
    }

    @Test
    void noTextOfARecordBeginsALineOfTheDocument() {
        String injected = "include::/etc/hosts[]\n----\n[questionnaire, id=other]\n----\nform: \"another\"\n----\n";
        String json = text(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON);
        CdeRecord record = CdeRecordReader.read(json);
        assertFalse(record.definition().isBlank());
        String withDefinition = Pattern.compile("\"definition\":\"(?:[^\"\\\\]|\\\\.)*\"").matcher(json)
                .replaceFirst(Matcher.quoteReplacement("\"definition\":" + jsonText(injected)));
        assertEquals(injected, CdeRecordReader.read(withDefinition).definition());
        CdeImport.Imported imported = CdeImport.of(new CdeImport.Source("a test", withDefinition), id -> Optional.empty(), WHEN);
        assertEquals(1, DocumentBlocks.blocks(imported.document()).size());
        for (String line : (imported.document() + imported.received()).split("\n", -1)) {
            assertFalse(line.startsWith("include::"), line);
        }
        assertTrue(imported.document().contains("\n{empty}include::/etc/hosts[] ---- [questionnaire, id=other] ---- form: \"another\" ----\n"));

        // a block that the record keeps is taken only when the grammar reads every line of it
        String property = "{\"key\":\"IKE questionnaire\",\"value\":" + jsonText("form: \"another\"\n----\ninclude::/etc/hosts[]\n") + ",\"source\":\"IKE\"}";
        String withBlock = replaced(json, "\"properties\":[", "\"properties\":[" + property + ",");
        assertEquals(Optional.of("form: \"another\"\n----\ninclude::/etc/hosts[]\n"), CdeToQuestionnaire.keptBlock(CdeRecordReader.read(withBlock).root()));
        CdeImport.Imported fromFields = CdeImport.of(new CdeImport.Source("a test", withBlock), id -> Optional.empty(), WHEN);
        assertEquals(DocumentBlocks.blocks(CdeImport.of(new CdeImport.Source("a test", json), id -> Optional.empty(), WHEN).document()),
                DocumentBlocks.blocks(fromFields.document()));
        assertTrue(fromFields.report().rows().stream().anyMatch(row -> row.contains("a block kept in the record's properties that is not read as a questionnaire")));
    }

    @Test
    void anExportRefusesWhatItCannotStartFrom() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.JSON);
        String named = imported.documentNaming(RECEIVED);

        String changed = replaced(imported.received(), "\"tinyId\":\"FJKBiPuDC\"", "\"tinyId\":\"FJKBiPuDD\"");
        CdeExport.Refused wasChanged = assertThrows(CdeExport.Refused.class, () -> CdeExport.of(named, Optional.of(DOCUMENT), changed));
        assertTrue(wasChanged.getMessage().contains("is no longer the text that was received"), wasChanged.getMessage());

        CdeExport.Refused noRecord = assertThrows(CdeExport.Refused.class,
                () -> CdeExport.of("= A document\n\nNo record.\n", Optional.of(DOCUMENT), imported.received()));
        assertTrue(noRecord.getMessage().contains("does not say which NIH CDE record"), noRecord.getMessage());

        String otherSource = named.replace("source=nih-cde:FJKBiPuDC", "source=nih-cde:ENNdnKTGt");
        CdeExport.Refused noBlock = assertThrows(CdeExport.Refused.class, () -> CdeExport.of(otherSource, Optional.of(DOCUMENT), imported.received()));
        assertTrue(noBlock.getMessage().contains("no questionnaire block whose form names nih-cde:FJKBiPuDC"), noBlock.getMessage());

        String unread = DocumentBlocks.withBlock(named, 0, DocumentBlocks.blocks(named).getFirst().text() + "  neither a part nor a value\n");
        CdeExport.Refused problem = assertThrows(CdeExport.Refused.class, () -> CdeExport.of(unread, Optional.of(DOCUMENT), imported.received()));
        assertTrue(problem.getMessage().startsWith("The questionnaire block cannot be exported: the block cannot be read: line "), problem.getMessage());
    }

    // ---- every record of a folder ---------------------------------------------------------------

    /**
     * The checks of one record, on every record of a folder: the folder that the system property
     * {@code cde.exchange.records} names, and the twelve records beside this class when it names
     * none. So the test always runs, and the same checks can be run on a larger set that is not in
     * the repository.
     */
    @Test
    void everyRecordOfAFolderPassesTheChecksOfOneRecord() {
        String given = System.getProperty("cde.exchange.records");
        boolean named = given != null && !given.isBlank();
        Path folder = named ? Path.of(given) : resources();
        List<String> names = names(folder);
        assertFalse(names.isEmpty(), "no record in " + folder);
        List<String> faults = faultsOfEveryRecord(folder);
        if (named) {
            // said only for a folder someone asked for: a line a test prints in a build is a line someone has to read
            System.out.println(names.size() + " records of " + folder + " checked, each from its XML and from its JSON: " + faults.size() + " faults");
        }
        assertEquals(List.of(), faults);
    }

    // ---- codes whose concept a knowledge base has -----------------------------------------------

    /** A knowledge base that has a concept for every code, by whatever terminology: each is named for its code. */
    private static final CodeConcepts EVERY_CODE = (system, code) -> List.of(
            new CodeConcepts.Concept("The \"concept\" of " + system + " " + code, UUID.nameUUIDFromBytes((system + code).getBytes(StandardCharsets.UTF_8)), true));

    private static CdeImport.Imported imported(Path folder, String name, CdeRecord.Format format, CodeConcepts concepts) {
        return CdeImport.of(source(folder, name, format).orElseThrow(), id -> source(folder, "de-" + id, format), concepts, WHEN, report -> { });
    }

    /**
     * Names read from a knowledge base stand in the document, and a document nobody edited still
     * gives the record back as it was received: the export compares it with the questionnaire
     * that the import wrote, and asks no knowledge base.
     */
    private static List<String> namedFaults(Path folder, List<String> named) {
        List<String> faults = new ArrayList<>();
        for (String name : names(folder)) {
            for (CdeRecord.Format format : CdeRecord.Format.values()) {
                String of = name + " from " + format + ": ";
                CdeImport.Imported plain = imported(folder, name, format);
                CdeImport.Imported imported = imported(folder, name, format, EVERY_CODE);
                CdeExport.Exported exported = CdeExport.of(imported.documentNaming(RECEIVED), Optional.of(DOCUMENT), imported.received());
                String asReceived = CdeRecordWriter.write(CdeRecordReader.read(text(folder, name, format))).xml();
                if (exported.kept() || !exported.xml().equals(asReceived)) {
                    faults.add(of + "written with no edit, the record is not the record as received");
                }
                long names = imported.report().entries().stream().filter(row -> row.kind().equals("changed") && row.item().contains("this knowledge base")).count();
                String block = DocumentBlocks.blocks(imported.document()).getFirst().text();
                if (names > 0) {
                    named.add(name);
                }
                if (names == 0 != block.equals(DocumentBlocks.blocks(plain.document()).getFirst().text())) {
                    faults.add(of + names + " names are reported as the knowledge base's, and the block says otherwise");
                }
                if (!ExchangeBlock.read(block).problems().isEmpty()) {
                    faults.add(of + "the grammar does not read the block: " + ExchangeBlock.read(block).problems().getFirst());
                }
                // and the same record with an author's line is the record as received with the block beside it
                String edited = withAuthorLine(block);
                CdeExport.Exported kept = CdeExport.of(DocumentBlocks.withBlock(imported.documentNaming(RECEIVED), 0, edited),
                        Optional.of(DOCUMENT), imported.received());
                if (!kept.kept() || kept.report().of("reworded") > 0 || !CdeToQuestionnaire.keptBlock(CdeRecordReader.read(kept.xml()).root()).equals(Optional.of(edited))) {
                    faults.add(of + "written with an author's line, the record does not keep the block, or a name of the knowledge base is said to be the author's");
                }
            }
        }
        return faults;
    }

    @Test
    void anExportWithNoEditIsTheRecordAsReceivedWhenTheKnowledgeBaseGaveNames() {
        List<String> named = new ArrayList<>();
        assertEquals(List.of(), namedFaults(resources(), named));
        assertFalse(named.isEmpty(), "a record of the twelve has an answer whose name is hidden");
        String more = System.getProperty("cde.exchange.records");
        if (more != null) {
            assertEquals(List.of(), namedFaults(Path.of(more), named));
        }
    }

    @Test
    void aHiddenNameIsTheKnowledgeBasesAndAShownNameStays() {
        for (String name : names(resources())) {
            CdeRecord record = CdeRecordReader.read(text(resources(), name, CdeRecord.Format.JSON));
            for (CdeRecord.Answer answer : record.values()) {
                Optional<String> found = EVERY_CODE.hiddenName(answer);
                assertEquals(CdeRecord.hidden(answer.name()) && !CodeConcepts.codes(answer).isEmpty(), found.isPresent(), name + " " + answer.value());
                assertEquals(Optional.empty(), CodeConcepts.NONE.hiddenName(answer));
            }
        }
    }

    @Test
    void theReportSaysWhichCodesHaveAConceptAndWhichHaveNone() {
        CodeConcepts loinc = (system, code) -> system.equals("LOINC") ? EVERY_CODE.of(system, code) : List.of();
        CdeImport.Imported imported = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON, loinc);
        List<String> rows = imported.report().rows().stream().filter(row -> row.contains("\tconcept\t") || row.contains("\tno-concept\t")).toList();
        assertEquals(10, rows.size(), String.join("\n", rows));
        assertTrue(rows.contains("de-OuzUhJWlcv\tconcept\tLOINC:LA33-6\t1\t\"The \"concept\" of LOINC LA33-6\" "
                + UUID.nameUUIDFromBytes("LOINCLA33-6".getBytes(StandardCharsets.UTF_8))), String.join("\n", rows));
        assertEquals(rows, ReceivedRecords.report(imported.received()).orElseThrow().stream()
                .filter(row -> row.contains("\tconcept\t") || row.contains("\tno-concept\t")).toList(), "each code is a row of the report that is kept");
        String list = CdeReportText.list("The first line.", imported.report()).orElseThrow();
        assertTrue(list.endsWith("\n- Codes: 7 of the record's 10 codes have no concept in this knowledge base (NCIt 7). The report of the import names each."), list);
        assertTrue(imported.received().contains("\n* `concept`: a code that this knowledge base has a concept for, "));
        assertTrue(imported.received().contains("\n* `no-concept`: a code that this knowledge base has no concept for, "));

        // with no knowledge base to ask, nothing is said of concepts
        CdeImport.Imported plain = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON);
        assertEquals(0, plain.report().of("concept") + plain.report().of("no-concept"));
        assertFalse(CdeReportText.list("The first line.", plain.report()).orElse("").contains("Codes: "));

        // none, some, all
        CdeImport.Imported none = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON, (system, code) -> List.of());
        String noneOfThem = CdeReportText.list("The first line.", none.report()).orElseThrow();
        assertTrue(noneOfThem.endsWith("\n- Codes: none of the record's 10 codes has a concept in this knowledge base (LOINC 3, NCIt 7)."
                + " The report of the import names each."), noneOfThem);
        CdeImport.Imported all = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON, EVERY_CODE);
        assertFalse(CdeReportText.list("The first line.", all.report()).orElse("").contains("Codes: "));
    }

    @Test
    void aCodeThatSeveralConceptsHaveIsReportedWithEachAndGivesNoName() {
        UUID one = new UUID(1, 1);
        UUID other = new UUID(1, 2);
        CodeConcepts two = (system, code) -> !system.equals("LOINC") ? List.of()
                : List.of(new CodeConcepts.Concept("Yes", one, true), new CodeConcepts.Concept("Yes, as it was", other, false));
        CdeImport.Imported imported = imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON, two);
        assertTrue(imported.report().rows().contains("de-OuzUhJWlcv\tconcept\tLOINC:LA33-6\t1\t\"Yes\" " + one + "; \"Yes, as it was\" " + other + ", not active"),
                String.join("\n", imported.report().rows()));
        assertTrue(DocumentBlocks.blocks(imported.document()).getFirst().text().contains("choice: \"LA33-6\" code="), "nothing says which of the two is meant");

        CodeConcepts retired = (system, code) -> two.of(system, code).stream().skip(1).toList();
        assertTrue(DocumentBlocks.blocks(imported(resources(), "de-OuzUhJWlcv", CdeRecord.Format.JSON, retired).document()).getFirst().text()
                .contains("choice: \"Yes, as it was\" code="), "the code of a retired concept still means that concept");
    }

    @Test
    void aHiddenNameIsLookedUpByAValueThatIsACodeItself() {
        assertEquals(List.of("UMLS:C1299377", "SNOMEDCT:371908008"), tokens("371908008", CdeRecord.HIDDEN));
        assertEquals(List.of("UMLS:C1299377", "SNOMEDCT:999000011000000103"), tokens("999000011000000103", CdeRecord.HIDDEN), "a concept of an extension");
        assertEquals(List.of("UMLS:C1299377", "LOINC:LA33-6"), tokens(" LA33-6 ", CdeRecord.HIDDEN));
        for (String other : List.of("371908018", "0371908008", "10007", "2026", "D063087", "LA33", "Yes")) {
            assertEquals(List.of("UMLS:C1299377"), tokens(other, CdeRecord.HIDDEN), other);
        }
        assertEquals(List.of("UMLS:C1299377"), tokens("371908008", "Oxygen by mask"), "a name that is shown is not looked for");
    }

    private static List<String> tokens(String value, String name) {
        return CodeConcepts.codes(new CdeRecord.Answer(value, name, CdeRecord.HIDDEN, CdeRecord.HIDDEN, "C1299377", "UMLS", "", Node.NONE)).stream()
                .map(CodeConcepts.Code::token).toList();
    }

    @Test
    void theLineOfTheCodesDoesNotRepeatATerminologysWholeDescription() {
        CdeExchangeReport report = new CdeExchangeReport("de-A");
        report.note("no-concept", "NCIt:C1", "");
        report.note("no-concept", "AdaptedfromcaDSRValueDomainPublicIDVersion10:9", "");
        report.note("no-concept", "AnotherDescriptionInPlaceOfAName:9", "");
        assertEquals("First.\n- Codes: none of the record's 3 codes has a concept in this knowledge base (NCIt 1, others 2). The report of the import names each.",
                CdeReportText.list("First.", report).orElseThrow());
    }

    @Test
    void theQuestionnaireThatAnImportWroteIsCheckedLikeTheRecords() {
        CdeImport.Imported imported = imported(resources(), BUNDLE, CdeRecord.Format.XML);
        CdeToQuestionnaire.Block written = ReceivedRecords.written(imported.received()).orElseThrow();
        assertEquals(DocumentBlocks.blocks(imported.document()).getFirst(), new DocumentBlocks.Found(written.id(), written.text()));
        assertTrue(DocumentBlocks.blocks(imported.received()).isEmpty(), "the document that keeps the record has no questionnaire of its own");

        String at = "[source,text,id=import-questionnaire,";
        int listing = imported.received().indexOf(at);
        String changed = imported.received().substring(0, listing)
                + replaced(imported.received().substring(listing), "\n----\nform: ", "\n----\nform:  ");
        CdeExport.Refused refused = assertThrows(CdeExport.Refused.class,
                () -> CdeExport.of(imported.documentNaming(RECEIVED), Optional.of(DOCUMENT), changed));
        assertTrue(refused.getMessage().startsWith("The questionnaire that the import wrote is no longer the text that was kept"), refused.getMessage());
    }

    @Test
    void aSourceOfIdentifiersIsATerminologyByItsNameAlone() {
        for (String loinc : List.of("LOINC", "LOINC Code", "LOINC code ID", "Loinc Identifier")) {
            assertTrue(KnowledgeBaseCodes.isSource(loinc, "LOINC"), loinc);
        }
        for (String nci : List.of("NCI Thesaurus", "NCI Thesaurus Code", "NCIt", "NCI code")) {
            assertTrue(KnowledgeBaseCodes.isSource(nci, "NCIt"), nci);
            assertTrue(KnowledgeBaseCodes.isSource(nci, "NCIT"), "some records write NCIT: " + nci);
        }
        assertTrue(KnowledgeBaseCodes.isSource("SNOMED CT Identifier Source", "SNOMEDCT"));
        assertTrue(KnowledgeBaseCodes.isSource("UMLS CUI", "UMLS"));
        assertTrue(KnowledgeBaseCodes.isSource("RxCUI", "RxNorm"));
        assertTrue(KnowledgeBaseCodes.isSource("HGNC identifier", "HGNC"), "a terminology with no short name of its own is the source of its name");
        assertFalse(KnowledgeBaseCodes.isSource("LOINC Code", "NCIt"));
        assertFalse(KnowledgeBaseCodes.isSource("LOINC answer list", "LOINC"));
        assertFalse(KnowledgeBaseCodes.isSource("Code", ""), "a source that is only called a code is no terminology");
    }
}
