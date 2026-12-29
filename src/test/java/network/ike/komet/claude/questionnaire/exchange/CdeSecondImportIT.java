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

import design.knowledge.stamp.adoc.dialect.Block;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.ServiceKeys;
import dev.ikm.tinkar.common.service.ServiceProperties;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import javafx.application.Platform;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.document.DocumentEditor;
import network.ike.komet.document.DocumentTrash;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.KeptHereDocuments;
import network.ike.komet.document.SharedDocuments;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static network.ike.komet.claude.questionnaire.exchange.CdeExchange.Outcome.DIFFERS;
import static network.ike.komet.claude.questionnaire.exchange.CdeExchange.Outcome.NEW;
import static network.ike.komet.claude.questionnaire.exchange.CdeExchange.Outcome.NOTHING_DIFFERS;
import static network.ike.komet.claude.questionnaire.exchange.CdeExchange.Outcome.NOT_COMPARED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A second import of a record, in a knowledge base on disk of its own (ruled by KEC on 2026-12-29):
 * a record in which nothing differs opens the document that is here, one that differs makes a second
 * pair beside it, and one that was not fetched makes nothing and is never said not to differ.
 *
 * <p>Each test has a record of its own: the test form under another identifier, so that no test
 * finds a document of another. The repository of a test answers from the test records, and counts
 * how often each is asked for. No test asks NLM's site for anything.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CdeSecondImportIT {

    private static final File STARTER_SET = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final String FORM = "FJKBiPuDC";
    /** An element that the form asks, and a text of its record that a change of a test replaces. */
    private static final String ELEMENT = "BYI70msLLb";
    private static final String LABEL = "\"label\":\"SARS-CoV-2 Tested Occurrence Indicator\"";

    private Path folder;
    private Path records;
    private EditCoordinate edit;

    @BeforeAll
    void startStore(@TempDir Path ofThisTest) throws Exception {
        folder = ofThisTest;
        assertTrue(STARTER_SET.exists(), "The starter set must be at " + STARTER_SET.getAbsolutePath());
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the store's own tasks need the toolkit, and one that runs already serves
        }
        ServiceProperties.set(ServiceKeys.DATA_STORE_ROOT, Files.createDirectory(folder.resolve("store")).toFile());
        PrimitiveData.selectControllerByName("Open 64-bit SpinedArrayStore");
        PrimitiveData.start();
        assertTrue(new LoadEntitiesFromProtobufFile(STARTER_SET).compute().getTotalCount() > 0);
        try {
            records = Path.of(CdeImport.class.getResource("records/SOURCES.tsv").toURI()).getParent();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
        edit = Coordinates.Edit.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    // ---- the repository of a test ----------------------------------------------------------------

    /** The repository of a test: the test form under the identifier of the test, and the test elements, each as it is or changed. */
    private final class Repository {
        private final String form;
        private final Map<String, UnaryOperator<String>> changes = new HashMap<>();
        private final Set<String> gone = new HashSet<>();
        private final Set<String> silent = new HashSet<>();
        private final Map<String, Integer> asked = new HashMap<>();

        private Repository(String form) {
            this.form = form;
        }

        private Optional<CdeImport.Source> record(CdeRecord.Kind kind, String id) {
            String name = (kind == CdeRecord.Kind.FORM ? "form-" : "de-") + id;
            asked.merge(name, 1, Integer::sum);
            if (silent.contains(name)) {
                throw new CdeFetch.NotFetched("The NIH CDE Repository did not answer for " + name + ".");
            }
            Path file = records.resolve(id.equals(form) ? "form-" + FORM + ".json" : name + ".json");
            if (gone.contains(name) || kind == CdeRecord.Kind.FORM != id.equals(form) || !Files.exists(file)) {
                return Optional.empty();
            }
            String text = read(file).replace("\"" + FORM + "\"", "\"" + form + "\"");
            return Optional.of(new CdeImport.Source(CdeFetch.address(kind, id), changes.getOrDefault(name, UnaryOperator.identity()).apply(text)));
        }

        /** The import of the form, with what each record was asked for counted anew. */
        private CdeExchange.Brought bring() {
            asked.clear();
            return CdeExchange.bring(new CdeExchange.Identifier(form), this::record, edit);
        }

        private Repository changed(String name, String from, String to) {
            changes.merge(name, text -> {
                assertTrue(text.contains(from), name + " has no " + from);
                return text.replace(from, to);
            }, (first, then) -> text -> then.apply(first.apply(text)));
            return this;
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> lines(PublicId document) {
        return KeptHereDocuments.lines(document).orElseThrow();
    }

    private static int documents() {
        return KeptHereDocuments.list().size();
    }

    /** That an import made nothing and gave the document that was here. */
    private static void assertOpened(CdeExchange.Brought first, CdeExchange.Brought again, int before) {
        assertEquals(before, documents(), "no document is made: " + again.sentence());
        assertTrue(PublicId.equals(first.document(), again.document()), again.sentence());
        assertTrue(PublicId.equals(first.received(), again.received()), again.sentence());
        assertEquals(Optional.empty(), again.list(), "the import's own list is of an import that made something");
        assertTrue(again.sentence().startsWith("This record was here already, so no document was made, and " + again.title() + " is opened as it is. "), again.sentence());
    }

    /** Writes an author's text in place of the document's, and saves it. */
    private void write(PublicId document, UnaryOperator<String> change) {
        String now = String.join("\n", lines(document));
        String then = change.apply(now);
        assertNotEquals(now, then);
        DocumentEditor.restructure(document, List.of(then.split("\n", -1)), edit);
        DocumentEditor.pending(document).orElseThrow().commit();
        assertEquals(then, String.join("\n", lines(document)));
    }

    // ---- nothing differs --------------------------------------------------------------------------

    /** (a) of the ruling: the document that is here is opened with what its author did in it, saved or not, and nothing is written. */
    @Test
    void aRecordInWhichNothingDiffersOpensTheDocumentThatIsHereWithItsAuthorsEdits() {
        Repository repository = new Repository("SameRecord1");
        CdeExchange.Brought first = repository.bring();
        assertEquals(NEW, first.outcome());
        assertFalse(first.sentence().contains("already"), first.sentence());
        assertEquals(Optional.empty(), first.differences());

        write(first.document(), text -> text.replace("= Project 5 - SARS-CoV-2 Test", "= Our own test form") + "\n\nA paragraph of the author's.");
        long root = GitDocumentMaterializer.load(first.document(), true).orElseThrow().root().nid();
        DocumentEditor.addBlock(first.document(), root, Block.Kind.PARAGRAPH, "Not saved yet.", edit);
        List<String> document = lines(first.document());
        List<String> received = lines(first.received());
        int before = documents();

        CdeExchange.Brought again = repository.bring();
        assertEquals(NOTHING_DIFFERS, again.outcome());
        assertOpened(first, again, before);
        assertEquals("Our own test form", again.title(), "the title it has now");
        assertTrue(again.sentence().contains(" Nothing differs: Project 5 - SARS-CoV-2 Test (nih-cde:SameRecord1) at the NIH CDE Repository is as it was received on ")
                && again.sentence().endsWith(", and so are the records of its 8 data elements."), again.sentence());
        assertEquals(Optional.empty(), again.differences());
        assertEquals(document, lines(first.document()));
        assertEquals(received, lines(first.received()));
        assertTrue(DocumentEditor.pending(first.document()).isPresent(), "an edit that is not saved stays as it is");
        assertTrue(DocumentEditor.cancel(first.document()));
        assertEquals(9, repository.asked.size());
        assertTrue(repository.asked.values().stream().allMatch(times -> times == 1), "each record is asked for once: " + repository.asked);
    }

    /** What the repository keeps for itself, as how often a record was viewed, is no difference and makes no document. */
    @Test
    void aCounterOfTheRepositoryIsNoDifference() {
        Repository repository = new Repository("OwnCounter1");
        CdeExchange.Brought first = repository.bring();
        int before = documents();
        repository.changed("form-OwnCounter1", "\"__v\":1", "\"__v\":7");
        CdeExchange.Brought again = repository.bring();
        assertEquals(NOTHING_DIFFERS, again.outcome());
        assertOpened(first, again, before);
    }

    // ---- something differs ------------------------------------------------------------------------

    /** (b) of the ruling: a second pair is made as an import makes one, the differences are listed, and the first pair is not touched. */
    @Test
    void aRecordThatDiffersMakesASecondPairAndLeavesTheFirstAsItWas() {
        Repository repository = new Repository("Changed1");
        CdeExchange.Brought first = repository.bring();
        write(first.document(), text -> text + "\n\nA paragraph of the author's.");
        List<String> document = lines(first.document());
        List<String> received = lines(first.received());
        int before = documents();

        repository.changed("form-Changed1", LABEL, "\"label\":\"Was a test done?\"");
        CdeExchange.Brought second = repository.bring();
        assertEquals(DIFFERS, second.outcome());
        assertEquals(before + 2, documents());
        assertFalse(PublicId.equals(first.document(), second.document()));
        assertFalse(PublicId.equals(first.received(), second.received()));
        assertEquals(document, lines(first.document()));
        assertEquals(received, lines(first.received()));
        assertTrue(String.join("\n", lines(second.document())).contains("Was a test done?"));
        assertTrue(second.sentence().startsWith("This record was here already, and differs from what was received then, so two new documents were made beside "
                + first.title() + ", which is as it was. "), second.sentence());
        assertTrue(second.sentence().contains(": 1 difference, in 1 of the 9 records compared. The record now gives another questionnaire."), second.sentence());
        String differences = second.differences().orElseThrow();
        assertTrue(differences.contains("SARS-CoV-2 Tested Occurrence Indicator") && differences.contains("Was a test done?"), differences);
        assertTrue(repository.asked.values().stream().allMatch(times -> times == 1), "what was compared is what was brought in: " + repository.asked);
        assertFalse(CdeExchange.prepare(second.document()).exported().kept(), "an export with no edit is the record as received");
        assertFalse(CdeExchange.prepare(first.document()).exported().kept(), "and so it is of the first document, whose author wrote beside the questionnaire");
    }

    /** With several pairs the one received last is compared, and a record that went back to what it was opens the pair that has it. */
    @Test
    void theRecordIsComparedWithThePairReceivedLastAndThenWithThoseBefore() {
        Repository repository = new Repository("Several1");
        CdeExchange.Brought first = repository.bring();
        repository.changed("form-Several1", LABEL, "\"label\":\"Was a test done?\"");
        CdeExchange.Brought second = repository.bring();
        assertEquals(DIFFERS, second.outcome());
        // the second pair is received within the second of the first here, and a day later in a person's use
        write(first.received(), text -> text.replaceFirst("\n:cde-received: \\S+", "\n:cde-received: 2026-12-01T10:00:00Z"));
        int before = documents();

        CdeExchange.Brought still = repository.bring();
        assertEquals(NOTHING_DIFFERS, still.outcome(), still.sentence());
        assertOpened(second, still, before);

        repository.changes.clear();
        CdeExchange.Brought back = repository.bring();
        assertEquals(NOTHING_DIFFERS, back.outcome(), back.sentence());
        assertOpened(first, back, before);

        repository.changed("form-Several1", LABEL, "\"label\":\"Was any test done?\"");
        CdeExchange.Brought third = repository.bring();
        assertEquals(DIFFERS, third.outcome());
        assertEquals(before + 2, documents());
        assertTrue(third.differences().orElseThrow().contains("received \"Was a test done?\""), "from the pair received last: " + third.differences());
    }

    /** A change that the questionnaire does not show is a difference too. */
    @Test
    void aDifferenceThatGivesTheSameQuestionnaireMakesASecondPairToo() {
        Repository repository = new Repository("SameBlock1");
        repository.bring();
        int before = documents();
        repository.changed("form-SameBlock1", "\"changeNote\":\"changed to bundle, Qualified status \"", "\"changeNote\":\"another note\"");
        CdeExchange.Brought second = repository.bring();
        assertEquals(DIFFERS, second.outcome(), second.sentence());
        assertEquals(before + 2, documents());
        assertTrue(second.sentence().contains("The record now gives the same questionnaire."), second.sentence());
    }

    // ---- not fetched ------------------------------------------------------------------------------

    private static void assertNeverSaidNotToDiffer(CdeExchange.Brought brought) {
        assertEquals(NOT_COMPARED, brought.outcome(), brought.sentence());
        assertFalse(brought.sentence().toLowerCase(Locale.ROOT).contains("nothing differs"), brought.sentence());
        assertFalse(brought.sentence().contains("is as it was"), brought.sentence());
    }

    /** (c) of the ruling, for the record itself. */
    @Test
    void aRecordThatWasNotFetchedOpensTheDocumentAndIsNotSaidNotToDiffer() {
        Repository repository = new Repository("NoAnswer1");
        CdeExchange.Brought first = repository.bring();
        int before = documents();
        repository.silent.add("form-NoAnswer1");
        CdeExchange.Brought again = repository.bring();
        assertNeverSaidNotToDiffer(again);
        assertOpened(first, again, before);
        assertTrue(again.sentence().endsWith(" It was not compared, so whether the record has changed is not known. The NIH CDE Repository did not answer for form-NoAnswer1."),
                again.sentence());
        assertEquals(Optional.empty(), again.differences());
        assertEquals(Map.of("form-NoAnswer1", 1), repository.asked, "one that does not answer is asked once, and not as an element after");
    }

    /** (c) for a part of the record: no second pair of a record that is not had whole, whether or not the rest of it differs. */
    @Test
    void aRecordThatWasFetchedInPartMakesNothingAndIsNotSaidNotToDiffer() {
        Repository repository = new Repository("InPart1");
        CdeExchange.Brought first = repository.bring();
        int before = documents();
        repository.silent.add("de-" + ELEMENT);
        CdeExchange.Brought same = repository.bring();
        assertNeverSaidNotToDiffer(same);
        assertOpened(first, same, before);
        assertTrue(same.sentence().contains(" It was not compared in full. "), same.sentence());
        assertTrue(same.sentence().contains("no difference in the 8 records that could be compared."), same.sentence());

        repository.changed("form-InPart1", LABEL, "\"label\":\"Was a test done?\"");
        CdeExchange.Brought differs = repository.bring();
        assertNeverSaidNotToDiffer(differs);
        assertOpened(first, differs, before);
        assertTrue(differs.sentence().contains("New documents are made of it only when every record of it can be fetched."), differs.sentence());
        assertTrue(differs.differences().orElseThrow().contains("Was a test done?"), "what is known is listed");

        repository.silent.clear();
        assertEquals(DIFFERS, repository.bring().outcome(), "and once it is had whole, it is brought in");
    }

    /** A record, or an element of one, that the repository has no more is no change of it that a second pair would show. */
    @Test
    void aRecordThatTheRepositoryNoLongerHasMakesNothingAndSaysSo() {
        Repository repository = new Repository("Gone1");
        CdeExchange.Brought first = repository.bring();
        int before = documents();
        repository.gone.add("de-" + ELEMENT);
        CdeExchange.Brought element = repository.bring();
        assertNeverSaidNotToDiffer(element);
        assertOpened(first, element, before);
        assertTrue(element.sentence().contains("no longer"), element.sentence());

        repository.gone.add("form-Gone1");
        CdeExchange.Brought all = repository.bring();
        assertNeverSaidNotToDiffer(all);
        assertOpened(first, all, before);
        assertTrue(all.sentence().contains("no longer"), all.sentence());
    }

    /** A changed form that asks an element its first import did not have: with that element's record not to be had, no pair is made that lacks it. */
    @Test
    void aChangedRecordWithANewElementThatIsNotFetchedMakesNothing() {
        Repository repository = new Repository("NewElement1");
        repository.changed("form-NewElement1", "\"" + ELEMENT + "\"", "\"NotYetAsked1\"");
        repository.changes.put("de-NotYetAsked1", UnaryOperator.identity());
        // the first import has the form without the element, whose record is not had then
        Repository without = new Repository("NewElement1");
        CdeExchange.Brought first = without.bring();
        int before = documents();
        repository.silent.add("de-NotYetAsked1");
        CdeExchange.Brought again = repository.bring();
        assertNeverSaidNotToDiffer(again);
        assertOpened(first, again, before);
        assertTrue(again.sentence().contains("New documents were not made of it, for 1 element's record could not be fetched."
                + " The NIH CDE Repository did not answer for de-NotYetAsked1."), again.sentence());
    }

    /** Elements whose records were not had at the first import are no difference, and the sentence says that they are not here. */
    @Test
    void elementsThatTheFirstImportDidNotHaveAreSaidNotToBeHere() {
        Repository repository = new Repository("Lacking1");
        repository.silent.add("de-" + ELEMENT);
        CdeExchange.Brought first = repository.bring();
        assertEquals(NEW, first.outcome());
        int before = documents();
        repository.silent.clear();
        CdeExchange.Brought again = repository.bring();
        assertEquals(NOTHING_DIFFERS, again.outcome());
        assertOpened(first, again, before);
        assertTrue(again.sentence().endsWith(" 1 element's record could not be read when it was brought in, and is not here. To have it, move this document to the Trash"
                + " and bring the record in again."), again.sentence());
    }

    /** Decision 5 of the plan holds for a second import too, and the document that is here stays. */
    @Test
    void aChangedRecordThatMayNotBeBroughtInIsRefusedAndTheDocumentHereStays() {
        Repository repository = new Repository("Copyright1");
        CdeExchange.Brought first = repository.bring();
        List<String> document = lines(first.document());
        int before = documents();
        repository.changed("form-Copyright1", "\"elementType\":\"form\"", "\"elementType\":\"form\", \"isCopyrighted\":true");
        CdeExchange.NotDone refused = assertThrows(CdeExchange.NotDone.class, repository::bring);
        assertTrue(refused.getMessage().contains("marks this form as copyrighted")
                && refused.getMessage().endsWith(first.title() + ", which was made from this record before, is as it was."), refused.getMessage());
        assertEquals(before, documents());
        assertEquals(document, lines(first.document()));
    }

    // ---- what counts as here ----------------------------------------------------------------------

    @Test
    void aDocumentInTheTrashIsNotHereAndTheSentenceSaysSo() {
        Repository repository = new Repository("Trashed1");
        CdeExchange.Brought first = repository.bring();
        DocumentTrash.move(List.of(first.document()));
        int before = documents();
        CdeExchange.Brought again = repository.bring();
        assertEquals(NEW, again.outcome());
        assertEquals(before + 2, documents());
        assertTrue(again.sentence().endsWith(" 1 document made from this record before is in the Trash."), again.sentence());

        CdeExchange.Brought third = repository.bring();
        assertEquals(NOTHING_DIFFERS, third.outcome());
        assertOpened(again, third, before + 2);
    }

    /** The record as received is what a comparison reads: without it, or with another text in it, there is nothing to compare with. */
    @Test
    void aDocumentWithoutItsRecordAsReceivedIsNotComparedAndTheSentenceSaysSo() {
        Repository repository = new Repository("NotKept1");
        CdeExchange.Brought first = repository.bring();
        DocumentTrash.move(List.of(first.received()));
        CdeExchange.Brought second = repository.bring();
        assertEquals(NEW, second.outcome());
        assertTrue(second.sentence().endsWith(" " + first.title() + ", made from this record before, was not compared: the document that keeps its record as received"
                + " is not here, or was changed."), second.sentence());

        write(second.received(), text -> text.replace("SARS-CoV-2 Test", "Another test"));
        CdeExchange.Brought third = repository.bring();
        assertEquals(NEW, third.outcome());
        assertTrue(third.sentence().endsWith(" 2 documents made from this record before were not compared: the documents that keep their record as"
                + " received are not here, or were changed."), third.sentence());
    }

    /** Move to File… writes the document into a file with its identity and removes it here; read from the file, it is still the one made from the record. */
    @Test
    void aDocumentThatWasMovedToAFileIsStillTheOneThatIsHere() throws Exception {
        Repository repository = new Repository("InAFile1");
        CdeExchange.Brought first = repository.bring();
        UUID identity = KeptHereDocuments.identity(first.document()).orElseThrow();
        List<String> inFile = new ArrayList<>(lines(first.document()));
        inFile.add(1, ":document-id: " + identity);
        SharedDocuments.delete(List.of(first.document()), "Ada");
        assertEquals(Optional.empty(), KeptHereDocuments.find(identity), "its copy here is removed");
        Path tree = Files.createDirectory(folder.resolve("tree"));
        Path file = Files.writeString(tree.resolve("form.adoc"), String.join("\n", inFile) + "\n");
        for (List<String> command : List.of(List.of("init", "-q", "-b", "main"), List.of("add", "form.adoc"),
                List.of("-c", "user.name=Ada", "-c", "user.email=ada@example.test", "-c", "commit.gpgsign=false", "commit", "-q", "-m", "Move it"))) {
            List<String> git = new ArrayList<>(List.of("git"));
            git.addAll(command);
            Process process = new ProcessBuilder(git).directory(tree.toFile()).inheritIO().start();
            assertEquals(0, process.waitFor(), String.join(" ", git));
        }
        PublicId ofFile = GitDocumentMaterializer.materialize(tree, file).anchor();
        assertFalse(SharedDocuments.keptHereOnly(ofFile));

        CdeExchange.Brought again = repository.bring();
        assertEquals(NOTHING_DIFFERS, again.outcome(), again.sentence());
        assertTrue(PublicId.equals(ofFile, again.document()), again.sentence());
        assertEquals(inFile, lines(ofFile));
    }

    /** The two documents of an import made before the report and the questionnaire were kept with the record. */
    @Test
    void aDocumentMadeByEarlierCodeIsFoundAndCompared() throws IOException {
        String kept;
        try (var stream = CdeImport.class.getResourceAsStream("before-report/received-de-OuzUhJWlcv.txt")) {
            kept = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        PublicId received = KeptHereDocuments.newDocument("NIH CDE record as received: COVID-19 Complication Occurrence Indicator",
                List.of(kept.stripTrailing().split("\n", -1)), edit).anchor();
        PublicId document = KeptHereDocuments.newDocument("COVID-19 Complication Occurrence Indicator", List.of("= COVID-19 Complication Occurrence Indicator",
                ":cde-record: nih-cde:OuzUhJWlcv", ":cde-record-as-received: " + KeptHereDocuments.identity(received).orElseThrow(), "", "A paragraph."), edit).anchor();
        int before = documents();
        Repository repository = new Repository("OfEarlierCode1");
        CdeExchange.Brought again = CdeExchange.bring(new CdeExchange.Identifier("OuzUhJWlcv"), repository::record, edit);
        assertEquals(NOTHING_DIFFERS, again.outcome(), again.sentence());
        assertEquals(before, documents());
        assertTrue(PublicId.equals(document, again.document()));

        repository.silent.add("form-OuzUhJWlcv");
        repository.silent.add("de-OuzUhJWlcv");
        CdeExchange.Brought silent = CdeExchange.bring(new CdeExchange.Identifier("OuzUhJWlcv"), repository::record, edit);
        assertNeverSaidNotToDiffer(silent);
        assertEquals(before, documents());
    }

    // ---- files ------------------------------------------------------------------------------------

    /** Writes the text of a form's record to a folder of its own, with the test elements beside it, which name the form they are asked in. */
    private Path file(String form, String folderName, String name, String text) throws IOException {
        Path own = Files.createDirectory(folder.resolve(folderName));
        try (var files = Files.list(records)) {
            for (Path file : files.filter(each -> each.getFileName().toString().startsWith("de-")).toList()) {
                Files.writeString(own.resolve(file.getFileName()), read(file).replace(FORM, form));
            }
        }
        return Files.writeString(own.resolve(name), text);
    }

    private CdeExchange.Brought bring(Path file) {
        return CdeExchange.bring(new CdeExchange.RecordFile(file), (kind, id) -> {
            throw new CdeFetch.NotFetched("A test of files asks the repository for nothing: " + kind + " " + id);
        }, edit);
    }

    /** A file is compared as the record in it, whether it is NLM's XML or its JSON. */
    @Test
    void aFileIsComparedByTheRecordInIt() throws IOException {
        String xml = read(records.resolve("form-" + FORM + ".xml")).replace(">" + FORM + "<", ">OfAFile1<");
        String json = read(records.resolve("form-" + FORM + ".json")).replace("\"" + FORM + "\"", "\"OfAFile1\"");
        CdeExchange.Brought first = bring(file("OfAFile1", "first", "a-form.xml", xml));
        assertEquals(NEW, first.outcome());
        int before = documents();

        CdeExchange.Brought again = bring(file("OfAFile1", "again", "the-same-form.json", json));
        assertEquals(NOTHING_DIFFERS, again.outcome(), again.sentence());
        assertOpened(first, again, before);
        assertTrue(again.sentence().contains(" in the file the-same-form.json is as it was received on "), again.sentence());

        CdeExchange.Brought second = bring(file("OfAFile1", "other", "changed.json", json.replace(LABEL, "\"label\":\"Was a test done?\"")));
        assertEquals(DIFFERS, second.outcome(), second.sentence());
        assertEquals(before + 2, documents());
        assertTrue(second.sentence().contains(" differs in the file changed.json from the record received on "), second.sentence());
        assertTrue(second.differences().orElseThrow().contains("the file changed.json has it"), second.differences().toString());
    }

    /**
     * An export of a document that was edited keeps its questionnaire in the record. Brought in where the document
     * is, it opens it; with a questionnaire that is not the one here, as one from another person, it is brought in.
     */
    @Test
    void aFileThatKeepsAQuestionnaireIsHereWhenItsQuestionnaireIs() throws IOException {
        Repository repository = new Repository("Exported1");
        CdeExchange.Brought first = repository.bring();
        CdeExchange.Brought noEdit = bring(file("Exported1", "no-edit", "record.xml", CdeExchange.prepare(first.document()).exported().xml()));
        assertEquals(NOTHING_DIFFERS, noEdit.outcome(), "an export with no edit is the record: " + noEdit.differences());

        write(first.document(), text -> text.replace("SARS-CoV-2 Tested Occurrence Indicator", "Was a test done?"));
        CdeExport.Exported exported = CdeExchange.prepare(first.document()).exported();
        assertTrue(exported.kept());
        int before = documents();
        CdeExchange.Brought own = bring(file("Exported1", "own", "record.xml", exported.xml()));
        assertEquals(NOTHING_DIFFERS, own.outcome(), own.sentence());
        assertOpened(first, own, before);

        CdeExchange.Brought another = bring(file("Exported1", "another", "record.xml", exported.xml().replace("Was a test done?", "Did you have a test?")));
        assertEquals(DIFFERS, another.outcome(), another.sentence());
        assertEquals(before + 2, documents());
        assertTrue(another.differences().orElseThrow().contains("the questionnaire of an IKE Document that the record keeps"), another.differences().toString());
        assertTrue(String.join("\n", lines(another.document())).contains("Did you have a test?"));

        CdeExchange.Brought onceMore = bring(folder.resolve("another").resolve("record.xml"));
        assertEquals(NOTHING_DIFFERS, onceMore.outcome(), "it is the questionnaire of the record as received there: " + onceMore.sentence());
        assertOpened(another, onceMore, before + 2);
    }

    /** What is not a record is refused as before, with nothing written. */
    @Test
    void aFileThatIsNoRecordIsRefusedAsBefore() throws IOException {
        int before = documents();
        for (String text : new ArrayList<>(List.of("not a record", "{\"tinyId\": 5}", "<!DOCTYPE form [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><form><tinyId>&x;</tinyId></form>"))) {
            Path file = Files.writeString(folder.resolve("no-record.xml"), text);
            assertThrows(CdeExchange.NotDone.class, () -> bring(file), text);
        }
        assertEquals(before, documents());
    }
}
