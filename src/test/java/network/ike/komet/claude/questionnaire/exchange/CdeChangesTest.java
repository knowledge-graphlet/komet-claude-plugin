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

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The comparison of a record as received with the record as the NIH CDE Repository gives it later:
 * that two forms of one record do not differ, that every text that is compared is found when it
 * changes, and that a record that differs, one that is gone, one that was not fetched and one in
 * which nothing differs are said as four different things.
 *
 * <p>The records are the twelve of {@link CdeExchangeTest}, each as XML and as JSON. The
 * repository of a test gives those records, or a copy of them with a change made in it.
 */
class CdeChangesTest {

    private static final String BUNDLE = "form-FJKBiPuDC";
    /** Noon in the middle of the Atlantic, so that the day is the same wherever the test runs but in the far Pacific. */
    private static final Instant WHEN = Instant.parse("2026-12-23T12:00:00Z");

    private static Path folder() {
        try {
            return Path.of(CdeExchangeTest.class.getResource("records/SOURCES.tsv").toURI()).getParent();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> names(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - 5)).filter(name -> Files.exists(folder.resolve(name + ".xml"))).sorted().toList();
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

    private static CdeRecord record(String name, CdeRecord.Format format) {
        return CdeRecordReader.read(text(folder(), name, format));
    }

    /** A record with a change made in a copy of it. */
    private static CdeRecord changed(CdeRecord record, Consumer<Node> change) {
        CdeRecord copy = new CdeRecord(record.kind(), record.format(), record.root().copy(), record.unknownLists());
        change.accept(copy.root());
        return copy;
    }

    private static List<String> lines(CdeRecord received, CdeRecord now) {
        return CdeComparison.between(received, now).differences().stream().map(each -> each.what() + " \u2014 " + each.detail()).toList();
    }

    private static Map<String, Node> fields(Node node) {
        return ((Node.Obj) node).fields();
    }

    private static List<Node> items(Node node, String... path) {
        return ((Node.Arr) node.at(path)).items();
    }

    private static void set(Node object, String field, String text) {
        fields(object).put(field, new Node.Val(text, Node.Kind.TEXT));
    }

    // ---- two records ----------------------------------------------------------------------------

    /** NLM's XML and its JSON of one record are one record, in either order; so for every record of a folder a property names. */
    @Test
    void theXmlAndTheJsonOfARecordDoNotDiffer() {
        List<Path> folders = new ArrayList<>(List.of(folder()));
        Optional.ofNullable(System.getProperty("cde.exchange.records")).map(Path::of).ifPresent(folders::add);
        List<String> faults = new ArrayList<>();
        int compared = 0;
        for (Path folder : folders) {
            for (String name : names(folder)) {
                CdeRecord xml = CdeRecordReader.read(text(folder, name, CdeRecord.Format.XML));
                CdeRecord json = CdeRecordReader.read(text(folder, name, CdeRecord.Format.JSON));
                lines(xml, json).forEach(line -> faults.add(name + ", received as XML: " + line));
                lines(json, xml).forEach(line -> faults.add(name + ", received as JSON: " + line));
                lines(json, json).forEach(line -> faults.add(name + ", with itself: " + line));
                compared++;
            }
        }
        assertEquals(List.of(), faults);
        assertTrue(compared >= 12, "records compared: " + compared);
    }

    /** What the repository keeps for itself, as the comparison's own documentation lists it. */
    private static final Set<String> ITS_OWN = Set.of("_id", "__v", "views", "history", "updated", "updatedBy", "imported");

    /** Every text of a record that says something, each with what puts another text in its place, and whether it is the repository's own. */
    private static void everyText(Node node, boolean own, BiConsumer<Boolean, Consumer<Node>> each) {
        switch (node) {
            case Node.Val value -> { }
            case Node.Obj(Map<String, Node> fields) -> fields.forEach((name, value) -> {
                boolean itsOwn = own || ITS_OWN.contains(name);
                if (value instanceof Node.Val && !value.isEmpty() && !CdeRecord.hidden(value.text())) {
                    each.accept(itsOwn, with -> fields.put(name, with));
                } else {
                    everyText(value, itsOwn, each);
                }
            });
            case Node.Arr(List<Node> items) -> {
                for (int i = 0; i < items.size(); i++) {
                    int at = i;
                    if (items.get(i) instanceof Node.Val) {
                        each.accept(own, with -> items.set(at, with));
                    } else {
                        everyText(items.get(i), own, each);
                    }
                }
            }
        }
    }

    @Test
    void everyTextThatIsComparedIsFoundWhenItChangesAndNoneOfTheRepositorysOwnIs() {
        List<String> faults = new ArrayList<>();
        int[] texts = new int[2];
        for (String name : names(folder())) {
            CdeRecord received = record(name, CdeRecord.Format.JSON);
            CdeRecord now = changed(received, root -> { });
            Node other = new Node.Val("a text no record has", Node.Kind.TEXT);
            everyText(now.root(), false, (own, put) -> {
                // the text as it was comes back before the next one is changed
                Node before = now.root().copy();
                put.accept(other);
                List<String> found = lines(received, now);
                if (own != found.isEmpty()) {
                    faults.add(name + ": " + (own ? "the repository's own account read as a change: " + found : "a changed text not found, in " + differing(before, now.root())));
                }
                put.accept(original(before, now.root(), other));
                texts[own ? 1 : 0]++;
            });
            assertEquals(received.root(), now.root(), "every change was taken back");
        }
        assertEquals(List.of(), faults);
        assertTrue(texts[0] > 800, "texts changed one at a time: " + texts[0]);
        assertTrue(texts[1] > 40, "texts of the repository's own changed one at a time: " + texts[1]);
    }

    /** The value that stands in one tree where another tree has the marked one. */
    private static Node original(Node before, Node marked, Node mark) {
        if (marked == mark) {
            return before;
        }
        return switch (marked) {
            case Node.Val value -> null;
            case Node.Obj(Map<String, Node> fields) -> fields.entrySet().stream().map(field -> original(before.at(field.getKey()), field.getValue(), mark))
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
            case Node.Arr(List<Node> items) -> {
                Node found = null;
                for (int i = 0; i < items.size() && found == null; i++) {
                    found = original(((Node.Arr) before).items().get(i), items.get(i), mark);
                }
                yield found;
            }
        };
    }

    private static String differing(Node one, Node other) {
        if (one instanceof Node.Obj(Map<String, Node> fields) && other instanceof Node.Obj(Map<String, Node> others)) {
            for (String name : fields.keySet()) {
                if (!fields.get(name).equals(others.get(name))) {
                    return name + "." + differing(fields.get(name), others.get(name));
                }
            }
        }
        return String.valueOf(one).substring(0, Math.min(80, String.valueOf(one).length()));
    }

    /** A copy of a value with the fields of every object, and the items of every list whose order no person sees, in the opposite order. */
    private static Node reversed(Node node, String list) {
        return switch (node) {
            case Node.Val value -> value;
            case Node.Obj(Map<String, Node> fields) -> {
                Map<String, Node> turned = new LinkedHashMap<>();
                new ArrayList<>(fields.keySet()).reversed().forEach(name -> turned.put(name, reversed(fields.get(name), name)));
                yield new Node.Obj(turned);
            }
            case Node.Arr(List<Node> items) -> {
                List<Node> turned = new ArrayList<>(items.stream().map(item -> reversed(item, "")).toList());
                yield new Node.Arr(Set.of("formElements", "answers", "permissibleValues").contains(list) ? turned : new ArrayList<>(turned.reversed()));
            }
        };
    }

    @Test
    void theOrderOfFieldsAndOfListsThatNoPersonSeesIsNoDifference() {
        for (String name : names(folder())) {
            CdeRecord received = record(name, CdeRecord.Format.JSON);
            CdeRecord now = new CdeRecord(received.kind(), received.format(), reversed(received.root(), ""), received.unknownLists());
            assertFalse(new ArrayList<>(fields(received.root()).keySet()).equals(new ArrayList<>(fields(now.root()).keySet())));
            assertEquals(List.of(), lines(received, now), name);
        }
    }

    @Test
    void theOrderOfQuestionsAndOfAnswersIsOneDifferenceEach() {
        CdeRecord received = record(BUNDLE, CdeRecord.Format.JSON);
        CdeRecord moved = changed(received, root -> items(items(root, "formElements").getFirst(), "formElements").addFirst(
                items(items(root, "formElements").getFirst(), "formElements").removeLast()));
        assertEquals(List.of("the order of the questions and sections \u2014 section \"SARS-CoV-2 Test\""), lines(received, moved));

        CdeRecord element = record("de-OuzUhJWlcv", CdeRecord.Format.JSON);
        CdeRecord turned = changed(element, root -> items(root, "valueDomain", "permissibleValues").addFirst(
                items(root, "valueDomain", "permissibleValues").removeLast()));
        assertEquals(List.of("the order of the answers \u2014 in the record"), lines(element, turned));
    }

    @Test
    void aDifferenceSaysWhatChangedWhereAndFromWhichTextToWhich() {
        CdeRecord received = record(BUNDLE, CdeRecord.Format.XML);
        CdeRecord now = changed(record(BUNDLE, CdeRecord.Format.JSON), root -> {
            set(root.at("registrationState"), "registrationStatus", "Retired");
            fields(root).put("nihEndorsed", new Node.Val("false", Node.Kind.BOOLEAN));
            List<Node> questions = items(items(root, "formElements").getFirst(), "formElements");
            set(questions.getFirst(), "label", "Which test was performed?");
            items(questions.getFirst(), "question", "answers").removeLast();
            questions.removeLast();
            Node added = questions.get(1).copy();
            set(added, "label", "Was the test repeated?");
            set(added.at("question", "cde"), "tinyId", "NewElement");
            questions.add(added);
        });
        List<String> lines = lines(received, now);
        String status = received.root().text("registrationState", "registrationStatus");
        assertTrue(lines.contains("the status \u2014 received \"" + status + "\", now \"Retired\""), String.join("\n", lines));
        List<Node> questions = items(items(received.root(), "formElements").getFirst(), "formElements");
        String first = "section \"SARS-CoV-2 Test\", question \"" + questions.getFirst().text("label") + "\" nih-cde:" + questions.getFirst().text("question", "cde", "tinyId");
        assertTrue(lines.contains("the text of a question or a section \u2014 " + first + ": received \"" + questions.getFirst().text("label")
                + "\", now \"Which test was performed?\""), String.join("\n", lines));
        String answer = CdeRecord.Answer.of(items(questions.getFirst(), "question", "answers").getLast()).label();
        assertTrue(lines.contains("an answer taken out \u2014 " + first + ": received \"" + answer + "\""), String.join("\n", lines));
        String last = questions.getLast().text("label");
        assertTrue(lines.contains("a question taken out \u2014 section \"SARS-CoV-2 Test\", question \"" + last + "\" nih-cde:"
                + questions.getLast().text("question", "cde", "tinyId")), String.join("\n", lines));
        assertTrue(lines.contains("a question added \u2014 section \"SARS-CoV-2 Test\", question \"Was the test repeated?\" nih-cde:NewElement"),
                String.join("\n", lines));
        assertEquals(received.endorsed() ? 6 : 5, lines.size(), String.join("\n", lines));
    }

    /**
     * What the repository did to OuzUhJWlcv on 2026-11-03: the permissible values became answer
     * codes of LOINC. Each is the answer it was, found by its concept, with another permissible value.
     */
    @Test
    void anAnswerWithAnotherPermissibleValueIsTheSameAnswerChanged() {
        CdeRecord now = record("de-OuzUhJWlcv", CdeRecord.Format.JSON);
        Map<String, String> before = Map.of("LA33-6", "Yes", "LA32-8", "No", "LA4489-6", "Unknown");
        CdeRecord received = changed(now, root -> items(root, "valueDomain", "permissibleValues")
                .forEach(value -> set(value, "permissibleValue", before.getOrDefault(value.text("permissibleValue"), value.text("permissibleValue")))));
        assertEquals(List.of("the permissible value of an answer \u2014 Yes: received \"Yes\", now \"LA33-6\"",
                "the permissible value of an answer \u2014 No: received \"No\", now \"LA32-8\"",
                "the permissible value of an answer \u2014 Unknown: received \"Unknown\", now \"LA4489-6\""), lines(received, now));
    }

    @Test
    void aTextTheRepositoryHidesIsNotComparedAndIsCounted() {
        CdeRecord hidden = record("de-OuzUhJWlcv", CdeRecord.Format.JSON);
        CdeRecord signedIn = changed(hidden, root -> set(items(root, "valueDomain", "permissibleValues").getFirst(), "valueMeaningName", "Yes"));
        CdeComparison.Found found = CdeComparison.between(signedIn, hidden);
        assertEquals(List.of(), found.differences(), "a name hidden now says nothing about the name received");
        assertEquals(16, found.hidden());
        assertEquals(16, CdeComparison.between(hidden, hidden).hidden());
    }

    // ---- the records of a document --------------------------------------------------------------

    /** The repository of a test: the records as they are, with a change made in some, and with some that it answers for in another way. */
    private static final class Repository {
        private final Map<String, Consumer<Node>> changes = new HashMap<>();
        private final Map<String, Optional<String>> answers = new HashMap<>();
        private final List<String> asked = new ArrayList<>();

        Optional<CdeImport.Source> record(CdeRecord.Kind kind, String id) {
            String name = (kind == CdeRecord.Kind.FORM ? "form-" : "de-") + id;
            asked.add(name);
            if (answers.containsKey(name)) {
                return Optional.of(new CdeImport.Source(CdeFetch.address(kind, id), answers.get(name).orElseThrow(() -> new CdeFetch.NotFetched("No answer."))));
            }
            if (changes.containsKey(name) && changes.get(name) == null) {
                return Optional.empty();
            }
            CdeRecord now = CdeChangesTest.record(name, CdeRecord.Format.JSON);
            // a record changed here is given out as XML, for which there is a writer
            return Optional.of(new CdeImport.Source(CdeFetch.address(kind, id), changes.containsKey(name)
                    ? CdeRecordWriter.write(changed(now, changes.get(name))).xml() : text(folder(), name, CdeRecord.Format.JSON)));
        }
    }

    private static CdeImport.Imported imported(String name, CdeRecord.Format format) {
        Function<String, Optional<CdeImport.Source>> elements = id -> Optional.of(new CdeImport.Source("a test", text(folder(), "de-" + id, format)));
        return CdeImport.of(new CdeImport.Source("a test", text(folder(), name, format)), elements, WHEN);
    }

    private static CdeChanges since(CdeImport.Imported imported, Repository repository) {
        return CdeChanges.since(imported.record(), imported.received(), repository::record);
    }

    @Test
    void thatNothingDiffersIsSaidOfEveryRecordComparedAndNothingIsListed() {
        for (CdeRecord.Format format : CdeRecord.Format.values()) {
            Repository repository = new Repository();
            CdeChanges changes = since(imported(BUNDLE, format), repository);
            assertEquals(9, changes.in(CdeChanges.State.SAME).size());
            assertEquals(Optional.of(true), changes.sameBlock());
            assertEquals(9, repository.asked.size(), "each record is asked for once");
            assertEquals(BUNDLE, repository.asked.getFirst());
            assertEquals("Nothing differs: Project 5 - SARS-CoV-2 Test (nih-cde:FJKBiPuDC) at the NIH CDE Repository is as it was received on 23 December 2026,"
                    + " and so are the records of its 8 data elements.", CdeReportText.compared(changes));
            assertEquals(Optional.empty(), CdeReportText.differences(changes));
        }
        assertEquals("Nothing differs: COVID-19 Complication Occurrence Indicator (nih-cde:OuzUhJWlcv) at the NIH CDE Repository is as it was received on"
                + " 23 December 2026. 16 texts are not compared: the repository shows them only to a reader who is signed in.",
                CdeReportText.compared(since(imported("de-OuzUhJWlcv", CdeRecord.Format.XML), new Repository())));
    }

    @Test
    void whatDiffersIsCountedInTheSentenceAndListed() {
        Repository repository = new Repository();
        repository.changes.put(BUNDLE, root -> {
            set(root.at("registrationState"), "registrationStatus", "Retired");
            fields(root).put("updated", new Node.Val("2027-01-05T12:00:00.000Z", Node.Kind.TEXT));
        });
        repository.changes.put("de-LHWDb7DfVC", root -> set(items(root, "definitions").getFirst(), "definition", "Another definition."));
        CdeChanges changes = since(imported(BUNDLE, CdeRecord.Format.XML), repository);
        assertEquals("Project 5 - SARS-CoV-2 Test (nih-cde:FJKBiPuDC) differs at the NIH CDE Repository from the record received on 23 December 2026:"
                + " 2 differences, in 2 of the 9 records compared. An import now would write " + (changes.sameBlock().orElseThrow() ? "the same" : "another")
                + " questionnaire. The list is in Warnings and Errors.", CdeReportText.compared(changes));
        List<String> list = CdeReportText.differences(changes).orElseThrow().lines().toList();
        assertEquals("Project 5 - SARS-CoV-2 Test (nih-cde:FJKBiPuDC), as received on 23 December 2026 and as the NIH CDE Repository has it now."
                + " Neither document was changed.", list.getFirst());
        assertEquals("- Form FJKBiPuDC: the status \u2014 received \"" + record(BUNDLE, CdeRecord.Format.JSON).root().text("registrationState", "registrationStatus")
                + "\", now \"Retired\"", list.get(1));
        assertEquals("- Form FJKBiPuDC: last changed on 5 January 2027, as the repository says", list.get(2));
        assertTrue(list.get(3).startsWith("- Data element LHWDb7DfVC: a definition \u2014 received \"")
                && list.get(3).endsWith(", now \"Another definition.\""), list.get(3));
        assertEquals(4, list.size());

        // a change that the questionnaire shows is said to give another questionnaire
        Repository asksInOtherWords = new Repository();
        asksInOtherWords.changes.put(BUNDLE, root -> set(items(items(root, "formElements").getFirst(), "formElements").getFirst(), "label", "Which test was performed?"));
        assertEquals(Optional.of(false), since(imported(BUNDLE, CdeRecord.Format.JSON), asksInOtherWords).sameBlock());
    }

    @Test
    void aRecordThatWasNotFetchedIsNeverSaidNotToDiffer() {
        CdeImport.Imported bundle = imported(BUNDLE, CdeRecord.Format.JSON);
        Repository silent = new Repository();
        silent.answers.put(BUNDLE, Optional.empty());
        assertEquals("No answer.", assertThrows(CdeFetch.NotFetched.class, () -> since(bundle, silent)).getMessage());
        assertEquals(1, silent.asked.size(), "a repository that does not answer for the form is not asked for its elements");

        Repository partly = new Repository();
        partly.answers.put("de-LHWDb7DfVC", Optional.empty());
        partly.changes.put("de-uAbv9Qn36", null);
        CdeChanges changes = since(bundle, partly);
        assertEquals(Optional.empty(), changes.sameBlock());
        assertEquals("Project 5 - SARS-CoV-2 Test (nih-cde:FJKBiPuDC): no difference in the 7 records that could be compared."
                + " The repository no longer has 1 element's record. 1 element's record could not be fetched, so whether it has changed is not known."
                + " The list is in Warnings and Errors.", CdeReportText.compared(changes));
        assertEquals(List.of("- Data element LHWDb7DfVC: not fetched, so whether it has changed is not known. No answer.",
                "- Data element uAbv9Qn36: the repository no longer has it"), CdeReportText.differences(changes).orElseThrow().lines().skip(1).toList());
    }

    @Test
    void aRecordThatTheRepositoryNoLongerHasIsNotOneThatWasNotFetched() {
        Repository repository = new Repository();
        repository.changes.put("de-OuzUhJWlcv", null);
        CdeChanges changes = since(imported("de-OuzUhJWlcv", CdeRecord.Format.JSON), repository);
        assertEquals("The NIH CDE Repository no longer has COVID-19 Complication Occurrence Indicator (nih-cde:OuzUhJWlcv),"
                + " which was received on 23 December 2026. The list is in Warnings and Errors.", CdeReportText.compared(changes));
    }

    @Test
    void aTextThatIsNotTheRecordAskedForSaysNothingAboutTheRecord() {
        CdeImport.Imported element = imported("de-OuzUhJWlcv", CdeRecord.Format.JSON);
        Repository repository = new Repository();
        repository.answers.put("de-OuzUhJWlcv", Optional.of("<!DOCTYPE html><html><body>Down for maintenance</body></html>"));
        assertEquals("What the NIH CDE Repository gave at https://cde.nlm.nih.gov/api/de/OuzUhJWlcv is not a record that can be read.",
                assertThrows(CdeFetch.NotFetched.class, () -> since(element, repository)).getMessage());
        repository.answers.put("de-OuzUhJWlcv", Optional.of(text(folder(), "de-BSeZ6eUzit", CdeRecord.Format.JSON)));
        assertEquals("What the NIH CDE Repository gave at https://cde.nlm.nih.gov/api/de/OuzUhJWlcv is another record.",
                assertThrows(CdeFetch.NotFetched.class, () -> since(element, repository)).getMessage());
    }

    /** A record brought in from a file that Komet exported has the questionnaire kept in it, which the repository never had. */
    @Test
    void theQuestionnaireThatAnExportKeptInARecordIsNoDifference() {
        CdeImport.Imported first = imported(BUNDLE, CdeRecord.Format.XML);
        String named = first.documentNaming(java.util.UUID.fromString("0b9d6a52-3c1f-4d7e-9a44-5e2f8c7b1a90"));
        String block = DocumentBlocks.blocks(named).getFirst().text();
        String edited = DocumentBlocks.withBlock(named, 0, block.replace("form: \"", "form: \"My "));
        CdeExport.Exported exported = CdeExport.of(edited, Optional.of(java.util.UUID.fromString("6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10")), first.received());
        assertTrue(exported.kept());
        CdeImport.Imported again = CdeImport.of(new CdeImport.Source(exported.fileName(), exported.xml()),
                id -> Optional.of(new CdeImport.Source("a test", text(folder(), "de-" + id, CdeRecord.Format.XML))), WHEN);
        CdeChanges changes = since(again, new Repository());
        assertEquals(List.of(), changes.records().stream().flatMap(one -> one.differences().stream()).toList());
        assertEquals(Optional.of(true), changes.sameBlock());
    }
}
