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
package network.ike.komet.claude.documenttools;

import dev.ikm.komet.framework.view.ObservableViewNoOverride;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.layout.context.KlContext;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.MemoryPreferences;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.terms.KernelConcept;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import javafx.stage.Window;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.DocumentEditor;
import network.ike.komet.document.DocumentOutline;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import network.ike.komet.document.StampedDocumentCard;
import network.ike.komet.document.VertexMaterializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The assistant edits the documents that are open in its journal, and says Save where the card
 * says Save (KEC 2026-12-22, after a demonstration in which the assistant changed a document that
 * was on no card, so nobody saw the change: "The ike editor should default to only editing
 * documents that are open in the journal, and the changes should be commit/cancel capable.").
 *
 * <p>Each test puts real IKE Document cards on shown windows, as a journal does, and runs the
 * assistant's document tools against them from the test's thread, as the assistant's worker thread
 * does. What a test reads back is the store's document, the card's own pending bar, and the words
 * the tool gave the assistant. No journal window is here, so where a tool asks the journal to open
 * a card, the test opens it the way a journal would and says so.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OpenDocumentsIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    private static final String TEXT = """
            = %s

            The study enrolled forty sites.

            Each site reported monthly.

            A closing paragraph.
            """;

    @TempDir
    static Path root;

    private String home;
    private ViewProperties viewProperties;
    private ViewCalculator view;
    private KometPreferences windows;
    private final List<StampedDocumentCard> cards = new CopyOnWriteArrayList<>();
    private final List<PublicId> pendingHere = new CopyOnWriteArrayList<>();
    private int day;

    @BeforeAll
    void setup() throws Exception {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit outlives a test class
        } catch (RuntimeException | Error noToolkit) {
            Assumptions.abort("no JavaFX toolkit here: " + noToolkit.getMessage());
        }
        Platform.setImplicitExit(false);                            // a test's windows close before the next one's open
        home = System.getProperty("user.home");
        System.setProperty("user.home", Files.createDirectories(root.resolve("home")).toString());   // no document library, no file of authors
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        assertTrue(new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute().getTotalCount() > 0);
        System.setProperty(VertexMaterializer.MODEL_PROPERTY, "vertex");
        viewProperties = onFx(() -> new ObservableViewNoOverride(Coordinates.View.DefaultView()).makeOverridableViewProperties());
        view = Calculators.View.Default();
        windows = MemoryPreferences.root().node("open-documents");
    }

    @AfterEach
    void closeTheCardsAndWithdrawTheEdits() throws Exception {
        settle();
        for (PublicId anchor : pendingHere) {
            DocumentEditor.cancel(anchor);
        }
        pendingHere.clear();
        settle();
        onFx(() -> {
            for (StampedDocumentCard card : cards) {
                card.knowledgeLayoutUnbind();
                card.fxObject().getScene().getWindow().hide();
            }
            return null;
        });
        cards.clear();
    }

    @AfterAll
    void teardown() {
        System.clearProperty(VertexMaterializer.MODEL_PROPERTY);
        HeadlessFx.hideWindows();                                  // no window may lay itself out against a stopped store
        PrimitiveData.stop();
        System.setProperty("user.home", home);
    }

    // ── an edit goes to a document open in the journal ───────────────────────

    @Test
    void anEditOfADocumentThatIsOnNoCardIsRefusedAndTheOpenOnesAreNamed() throws Exception {
        UUID journal = UUID.randomUUID();
        StampedDocumentCard open = open(repository("consent", "Consent form"), journal);
        Path elsewhere = repository("protocol", "Study protocol");
        GitDocumentMaterializer.Result stored = GitDocumentMaterializer.materialize(elsewhere, elsewhere.resolve("protocol.adoc"));
        Tools tools = tools(journal);
        String before = text(stored.anchor());

        String said = tools.run("propose_block_edit", "document", stored.name(),
                "block", pathOf(stored.anchor(), "The study enrolled forty sites."), "text", "The study enrolled sixty sites.");

        System.out.println("[open documents] an edit of a document on no card is answered: " + said);
        assertTrue(said.startsWith("Not proposed: " + stored.name() + " is not open on a card in this journal."), said);
        assertTrue(said.contains("Open in this journal:\n- `" + nameOn(open) + "`: \"Consent form\"; in git, so its card has Save, Commit and Discard…"),
                "the refusal names what is open, with each card's buttons: " + said);
        assertTrue(said.contains("Change nothing.") && said.contains("ask whether to open " + stored.name())
                && said.contains("open_document"), "and says what the assistant does next: " + said);
        assertTrue(DocumentEditor.pending(stored.anchor()).isEmpty(), "nothing was written into the document that is on no card");
        assertEquals(before, text(stored.anchor()));
        assertTrue(DocumentEditor.pending(shown(open).anchor()).isEmpty(), "nor into the one that is open");

        // every way of changing a document answers the same way
        String path = pathOf(stored.anchor(), "Each site reported monthly.");
        for (String refused : List.of(
                tools.run("propose_block_edits", "document", stored.name(), "edits", List.of(Map.of("block", path, "text", "Each site reported weekly."))),
                tools.run("propose_block_insert", "document", stored.name(), "after", path, "kind", "paragraph", "text", "A new paragraph."),
                tools.run("propose_block_delete", "document", stored.name(), "block", path))) {
            assertTrue(refused.startsWith("Not proposed: " + stored.name() + " is not open on a card in this journal."), refused);
        }
        assertTrue(DocumentEditor.pending(stored.anchor()).isEmpty());

        // reading is not limited: any document the knowledge base contains is read by name
        String read = tools.run("read_document", "document", stored.name());
        assertTrue(read.startsWith("Document " + stored.name()) && read.contains("The study enrolled forty sites."), read);
    }

    @Test
    void aCardInAnotherJournalDoesNotMakeItsDocumentOpenHere() throws Exception {
        UUID here = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        StampedDocumentCard mine = open(repository("ledger", "Site ledger"), here);
        StampedDocumentCard theirs = open(repository("roster", "Site roster"), other);

        DocumentGraphTools.Journal journal = DocumentGraphTools.Journal.of(() -> here, anchor -> { });
        assertEquals(List.of(mine), journal.cards(), "the journal's cards are those of its own topic");
        assertEquals(List.of(theirs), DocumentGraphTools.Journal.of(() -> other, anchor -> { }).cards());
        assertEquals(List.of(), DocumentGraphTools.Journal.of(() -> null, anchor -> { }).cards(), "an assistant in no journal yet has none");

        String said = tools(here).run("propose_block_edit", "document", nameOn(theirs),
                "block", pathOf(shown(theirs).anchor(), "Each site reported monthly."), "text", "Each site reported weekly.");
        assertTrue(said.startsWith("Not proposed: ") && said.contains("is not open on a card in this journal"), said);
        assertTrue(said.contains("- `" + nameOn(mine) + "`") && !said.contains("- `" + nameOn(theirs) + "`"),
                "what is open here is this journal's card alone: " + said);
        assertTrue(DocumentEditor.pending(shown(theirs).anchor()).isEmpty());

        // a card whose window is closed shows nobody its document
        onFx(() -> {
            mine.fxObject().getScene().getWindow().hide();
            return null;
        });
        assertEquals(List.of(), journal.cards(), "a card in a closed window is not open");
        assertEquals("No document is open on a card in this journal.", DocumentGraphTools.openHere(journal));
    }

    @Test
    void theOneOpenDocumentIsTheOneMeantAndItsEditIsPendingOnItsCard() throws Exception {
        UUID journal = UUID.randomUUID();
        StampedDocumentCard card = open(repository("enrollment", "Enrollment report"), journal);
        PublicId anchor = shown(card).anchor();
        Tools tools = tools(journal);

        String said = tools.run("propose_block_edit", "block", pathOf(anchor, "The study enrolled forty sites."),
                "text", "The study enrolled sixty sites.");
        pendingHere.add(anchor);

        System.out.println("[open documents] an edit of the open document, which is in git, is answered: " + said);
        assertTrue(said.startsWith("Proposed for " + pathOf(anchor, "The study enrolled sixty sites.") + " of " + nameOn(card)
                + ": 1 line changed. It is pending under "), "what was done, once: " + said);
        assertTrue(said.contains("the card shows it with the edited badge"), said);
        assertTrue(said.contains("Nothing is in git until the person commits it (Commit); Save writes it to the document's file "
                + "without a commit; Discard… withdraws it."), "a document in git is kept with Commit or Save: " + said);
        assertTrue(DocumentEditor.pending(anchor).isPresent(), "the edit is pending, not committed");
        assertTrue(text(anchor).contains("The study enrolled sixty sites."));
        await("the card's bar offers Save, Commit and Discard…", () -> visible(card, "#stampedDocumentSave")
                && visible(card, "#stampedDocumentCommit") && visible(card, "#stampedDocumentDiscard"));

        // Discard… is the card's: withdrawing the edit leaves the document as it was
        assertTrue(DocumentEditor.cancel(anchor));
        pendingHere.remove(anchor);
        assertTrue(text(anchor).contains("The study enrolled forty sites.") && !text(anchor).contains("sixty"));
    }

    // ── Save where the card says Save ────────────────────────────────────────

    @Test
    void aDocumentWithNoGitHistoryIsKeptWithSaveAndCommitIsNeverSaid() throws Exception {
        UUID journal = UUID.randomUUID();
        Path folder = Files.createDirectories(root.resolve("no-git"));
        Path file = folder.resolve("teaching-case.adoc");
        Files.writeString(file, ":topic-id: open-documents-teaching-case\n" + TEXT.formatted("Teaching case"));
        StampedDocumentCard card = card(journal);
        onFx(() -> {
            card.open(file);
            return null;
        });
        await("the file is read as one version", () -> card.shown().isPresent() && status(card).startsWith("Read "));
        settle();
        PublicId anchor = shown(card).anchor();
        assertFalse(DocumentEditor.committable(shown(card)), "a file in a folder without git has no commit to make");
        DocumentGraphTools.Journal here = DocumentGraphTools.Journal.of(() -> journal, a -> { });
        assertEquals("- `" + nameOn(card) + "`: \"Teaching case\"; not in git, so its card has Save and Discard…, and no Commit\n",
                DocumentGraphTools.openHere(here), "the assistant is told the card's buttons with each request");

        String said = tools(journal).run("propose_block_edit", "block", pathOf(anchor, "Each site reported monthly."),
                "text", "Each site reported weekly.");
        pendingHere.add(anchor);

        System.out.println("[open documents] an edit of a document with no git history is answered: " + said);
        String keptWithSave = "This document has no git history here, so its card has Save and no Commit: the person keeps the edit "
                + "with Save, in the bar at the bottom of the card, and Discard… withdraws it. Say Save to them, never commit.";
        assertTrue(said.startsWith("Proposed for " + pathOf(anchor, "Each site reported weekly.") + " of " + nameOn(card)
                + ": 1 line changed. It is pending under "), "what was done, with no word on committing: " + said);
        assertTrue(said.contains("the card shows it with the edited badge. " + keptWithSave), said);
        assertFalse(said.replace(keptWithSave, "").toLowerCase(java.util.Locale.ROOT).contains("commit"),
                "the one sentence that says Save and never commit is the only place the word stands: " + said);
        await("the card's bar offers Save and Discard…, and no Commit", () -> visible(card, "#stampedDocumentSave")
                && visible(card, "#stampedDocumentDiscard") && !visible(card, "#stampedDocumentCommit"));

        // the same words when several blocks change, and when a block is added
        assertTrue(DocumentEditor.cancel(anchor));
        String several = tools(journal).run("propose_block_edits", "edits", List.of(
                Map.of("block", pathOf(anchor, "Each site reported monthly."), "text", "Each site reported weekly.")));
        String allKeptWithSave = keptWithSave.replace("withdraws it", "withdraws them all");
        assertTrue(several.contains(allKeptWithSave), several);
        assertFalse(several.replace(allKeptWithSave, "").toLowerCase(java.util.Locale.ROOT).contains("commit"), several);
        // a block added and a block removed answer in the same words
        String inserted = tools(journal).run("propose_block_insert", "after", pathOf(anchor, "A closing paragraph."),
                "kind", "paragraph", "text", "A paragraph added by the assistant.");
        assertTrue(inserted.startsWith("Proposed after ") && inserted.contains(": a paragraph of 1 line added. It is pending under "), inserted);
        assertFalse(inserted.replace(keptWithSave, "").toLowerCase(java.util.Locale.ROOT).contains("commit"), inserted);
        String removed = tools(journal).run("propose_block_delete", "block", pathOf(anchor, "The study enrolled forty sites."));
        assertTrue(removed.startsWith("Proposed for ") && removed.contains(": a block of 1 line removed. It is pending under "), removed);
        assertFalse(removed.replace(keptWithSave.replace("withdraws it", "brings the block back"), "").toLowerCase(java.util.Locale.ROOT)
                .contains("commit"), removed);
    }

    // ── which document a name means ──────────────────────────────────────────

    @Test
    void aNameMeansTheDocumentOpenHereByItsTitleItsFileOrItsChooserName() throws Exception {
        UUID journal = UUID.randomUUID();
        StampedDocumentCard form = open(repository("intake-form", "Intake form for new sites"), journal);
        StampedDocumentCard plan = open(repository("monitoring-plan", "Monitoring plan"), journal);
        Tools tools = tools(journal);

        for (String name : List.of("Monitoring plan", "monitoring plan", "monitoring-plan.adoc", "monitoring-plan", nameOn(plan), "Monitoring")) {
            String read = tools.run("read_document", "document", name, "outline_only", true);
            assertTrue(read.startsWith("Document " + nameOn(plan)), "'" + name + "' means the open Monitoring plan: " + read);
        }
        assertTrue(tools.run("read_document", "document", "Intake form for new sites", "outline_only", true).startsWith("Document " + nameOn(form)));

        String which = tools.run("read_document", "outline_only", true);
        assertTrue(which.startsWith("Error: 2 documents are open in this journal; pass document, one of: ")
                && which.contains("Monitoring plan") && which.contains("Intake form for new sites"),
                "with two documents open, a call says which it means: " + which);
        String both = tools.run("read_document", "document", ".adoc");
        assertTrue(both.startsWith("Error: '.adoc' names 2 documents open in this journal: "), both);
        String unknown = tools.run("read_document", "document", "Statistical analysis plan");
        assertTrue(unknown.startsWith("Error: the store holds no document named 'Statistical analysis plan'")
                && unknown.contains("Open in this journal:\n- `" + nameOn(form) + "`") && unknown.contains("- `" + nameOn(plan) + "`"),
                "a name that fits no document is answered with the ones in front of the person: " + unknown);

        String said = tools.run("propose_block_edit", "document", "Monitoring plan",
                "block", pathOf(shown(plan).anchor(), "A closing paragraph."), "text", "A closing paragraph, revised.");
        pendingHere.add(shown(plan).anchor());
        assertTrue(said.startsWith("Proposed for §") && said.contains(" of " + nameOn(plan) + ": "), said);
        assertTrue(DocumentEditor.pending(shown(form).anchor()).isEmpty(), "the other open document is untouched");
    }

    // ── several blocks in one call ───────────────────────────────────────────

    @Test
    void severalBlocksChangeInOneCallAndNothingIsWrittenWhenOneOfThemCannot() throws Exception {
        UUID journal = UUID.randomUUID();
        StampedDocumentCard card = open(repository("schedule", "Visit schedule"), journal);
        PublicId anchor = shown(card).anchor();
        Tools tools = tools(journal);
        String first = pathOf(anchor, "The study enrolled forty sites.");
        String second = pathOf(anchor, "Each site reported monthly.");
        String third = pathOf(anchor, "A closing paragraph.");

        String missing = tools.run("propose_block_edits", "edits", List.of(
                Map.of("block", first, "text", "The study enrolled sixty sites."), Map.of("block", "§99", "text", "No such block.")));
        assertTrue(missing.startsWith("Error: no block §99 in "), missing);
        String twice = tools.run("propose_block_edits", "edits", List.of(
                Map.of("block", first, "text", "The study enrolled sixty sites."), Map.of("block", first, "text", "The study enrolled seventy sites.")));
        assertTrue(twice.startsWith("Error: ") && twice.contains("is named twice"), twice);
        String empty = tools.run("propose_block_edits", "edits", List.of(
                Map.of("block", first, "text", "The study enrolled sixty sites."), Map.of("block", second, "text", " ")));
        assertTrue(empty.startsWith("Error: ") && empty.contains("is empty"), empty);
        assertTrue(tools.run("propose_block_edits", "edits", List.of()).startsWith("Error: edits is empty"));
        assertTrue(DocumentEditor.pending(anchor).isEmpty(), "a call with one block that cannot take its text writes none of them");
        assertTrue(text(anchor).contains("The study enrolled forty sites."));

        String said = tools.run("propose_block_edits", "edits", List.of(
                Map.of("block", first, "text", "The study enrolled sixty sites."),
                Map.of("block", third, "text", "A closing paragraph, revised."),
                Map.of("block", second, "text", "Each site reported weekly.")));
        pendingHere.add(anchor);

        System.out.println("[open documents] three blocks in one call are answered: " + said);
        assertTrue(said.startsWith("Proposed for 3 of 3 block(s) of " + nameOn(card) + ": " + first + ", " + third + ", " + second + ". "), said);
        assertTrue(said.contains("They are one pending edit under ") && said.contains("the card shows them with the edited badge")
                && said.contains("Discard… withdraws them all"), said);
        String now = text(anchor);
        assertTrue(now.contains("The study enrolled sixty sites.") && now.contains("Each site reported weekly.")
                && now.contains("A closing paragraph, revised."), now);
        assertFalse(now.contains("forty") || now.contains("monthly"), now);
        assertTrue(now.indexOf("sixty") < now.indexOf("weekly") && now.indexOf("weekly") < now.indexOf("revised"),
                "each text went to its own block, in the document's order whatever the call's: " + now);

        assertTrue(DocumentEditor.cancel(anchor), "one Discard… withdraws all three");
        pendingHere.remove(anchor);
        assertTrue(text(anchor).contains("forty") && text(anchor).contains("monthly") && !text(anchor).contains("revised"));
    }

    // ── opening a document on a card, on the person's yes ────────────────────

    @Test
    void aDocumentIsOpenedOnACardOfTheJournalAndItsEditIsThenProposed() throws Exception {
        UUID journal = UUID.randomUUID();
        open(repository("charter", "Committee charter"), journal);
        Path dir = repository("minutes", "Committee minutes");
        GitDocumentMaterializer.Result stored = GitDocumentMaterializer.materialize(dir, dir.resolve("minutes.adoc"));
        List<PublicId> asked = new CopyOnWriteArrayList<>();
        // what the journal does when the assistant asks it for a card: a new card of this journal, reading the document
        Tools tools = tools(journal, anchor -> {
            asked.add(anchor);
            Platform.runLater(() -> {
                try {
                    StampedDocumentCard made = card(journal);
                    made.openReading(anchor);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        });
        String path = pathOf(stored.anchor(), "A closing paragraph.");
        assertTrue(tools.run("propose_block_edit", "document", stored.name(), "block", path, "text", "Closed at noon.")
                .startsWith("Not proposed: "), "not open yet");
        assertEquals(List.of(), asked, "a refused edit opens nothing: the person is asked first");

        String opened = tools.run("open_document", "document", stored.name());
        System.out.println("[open documents] opening a document on the person's yes is answered: " + opened);
        assertEquals(List.of(stored.anchor()), asked, "the journal was asked for a card on the document");
        assertEquals("Opened " + stored.name() + " on a card in this journal. Nothing was written. Its card has Save, Commit and "
                + "Discard… for a pending edit. An edit of it can be proposed now.", opened);
        assertTrue(DocumentEditor.pending(stored.anchor()).isEmpty(), "opening writes nothing");

        String said = tools.run("propose_block_edit", "document", "Committee minutes", "block", path, "text", "Closed at noon.");
        pendingHere.add(stored.anchor());
        assertTrue(said.startsWith("Proposed for §") && said.contains("the card shows it with the edited badge"), said);
        assertTrue(text(stored.anchor()).contains("Closed at noon."));

        String again = tools.run("open_document", "document", "Committee minutes");
        assertTrue(again.startsWith(nameOf(stored.anchor(), journal) + " is already open in this journal; its window was brought to the "
                + "front, and nothing new was opened."), again);
        assertEquals(2, asked.size(), "the journal is asked to bring the card forward");

        assertEquals("Error: the assistant is not in a journal, so there is no place to open a card",
                toolsWithNoJournal().run("open_document", "document", stored.name()));
    }

    // ── identifiers written as text ──────────────────────────────────────────

    @Test
    void theIdentifiersADocumentWritesAsTextAreResolvedInTheOneReading() throws Exception {
        UUID journal = UUID.randomUUID();
        long english = KernelConcept.ENGLISH_LANGUAGE.nid();
        long language = KernelConcept.LANGUAGE.nid();
        String englishId = ComponentText.identifier(english);
        String languageId = ComponentText.identifier(language);
        String token = ComponentText.badge(view, language).orElseThrow();
        Path dir = started("codes");
        Files.writeString(dir.resolve("codes.adoc"), """
                :topic-id: open-documents-codes
                = Codes written as text

                The form is written in %s and in %s.

                It was last checked against 999999999999 on 2026-12-22, and %s is named a second time.

                A concept that is already named, %s, is not text.
                """.formatted(englishId, languageId, englishId, token));
        git(dir, "add", "codes.adoc");
        commit(dir, "Add the codes document");
        StampedDocumentCard card = open(dir, journal);

        String read = tools(journal).run("read_document", "resolve_identifiers", true);

        System.out.println("[open documents] a reading that resolves identifiers ends: " + read.substring(read.indexOf("Identifiers written as text")));
        assertTrue(read.startsWith("Document " + nameOn(card)), read);
        String list = read.substring(read.indexOf("Identifiers written as text"));
        assertTrue(list.startsWith("Identifiers written as text, resolved in this knowledge base"), list);
        String englishLine = lineStarting(list, "- " + englishId + " (");
        assertTrue(englishLine.endsWith("): " + ComponentText.badge(view, english).orElseThrow() + " — " + ComponentText.fullyQualifiedName(view, english)),
                "an identifier is listed with the token to write in its place and the concept's name: " + englishLine);
        assertEquals(2, englishLine.substring(0, englishLine.indexOf("): ")).split(", ").length,
                "with each line it is on, once however often it is written: " + englishLine);
        String languageLine = lineStarting(list, "- " + languageId + " (");
        assertTrue(languageLine.contains(token), languageLine);
        assertEquals(1, languageLine.substring(0, languageLine.indexOf("): ")).split(", ").length,
                "the identifier inside a token that already names its concept is not text, so its line is not counted: " + languageLine);
        assertEquals(1, count(list, "- " + languageId + " ("), list);
        assertTrue(lineStarting(list, "Not an active concept of this knowledge base, so left as text: ").contains("999999999999 (L"),
                "a number that names no concept here is said to be left as text: " + list);
        assertFalse(list.contains("2026"), "a date is not an identifier: " + list);

        String plain = tools(journal).run("read_document");
        assertFalse(plain.contains("Identifiers written as text"), "a reading that does not ask for them has none");
    }

    // ── helpers: the tools ───────────────────────────────────────────────────

    /** The assistant's document tools as its card makes them, by name. */
    private record Tools(Map<String, AnthropicTool> byName) {

        String run(String tool, Object... keysAndValues) {
            Map<String, Object> input = new HashMap<>();
            for (int i = 0; i < keysAndValues.length; i += 2) {
                input.put((String) keysAndValues[i], keysAndValues[i + 1]);
            }
            return byName.get(tool).execute(input);
        }
    }

    private Tools tools(UUID journalTopic) {
        return tools(journalTopic, anchor -> {
            throw new AssertionError("nothing here asks the journal for a card");
        });
    }

    private Tools tools(UUID journalTopic, java.util.function.Consumer<PublicId> show) {
        DocumentGraphTools.Journal journal = DocumentGraphTools.Journal.of(() -> journalTopic, show);
        return tools(journal);
    }

    private Tools toolsWithNoJournal() {
        return tools(DocumentGraphTools.Journal.NONE);
    }

    private Tools tools(DocumentGraphTools.Journal journal) {
        DocumentGraphTools.Pairing unpaired = new DocumentGraphTools.Pairing() {
            @Override
            public Optional<PublicId> document() {
                return Optional.empty();
            }

            @Override
            public void pair(PublicId anchor) {
                throw new AssertionError("nothing here pairs a conversation with a document");
            }
        };
        Map<String, AnthropicTool> byName = new HashMap<>();
        // the card the tools fall back on is the journal's latest, as the assistant's card gives it
        for (AnthropicTool tool : DocumentGraphTools.tools(() -> journal.cards().isEmpty() ? null : journal.cards().getLast(), () -> view, unpaired, journal)) {
            byName.put(tool.name(), tool);
        }
        return new Tools(byName);
    }

    // ── helpers: documents ───────────────────────────────────────────────────

    private static StoredDocument shown(StampedDocumentCard card) {
        return card.shown().orElseThrow();
    }

    /** The name a card's document goes by in the tools' answers: the one its chooser shows. */
    private static String nameOn(StampedDocumentCard card) {
        return card.currentDocument().orElseThrow();
    }

    private static String nameOf(PublicId anchor, UUID journalTopic) {
        for (StampedDocumentCard card : DocumentGraphTools.Journal.of(() -> journalTopic, a -> { }).cards()) {
            if (PublicId.equals(shown(card).anchor(), anchor)) {
                return nameOn(card);
            }
        }
        throw new AssertionError("no card of the journal shows the document");
    }

    private static String text(PublicId anchor) {
        return String.join("\n", GitDocumentMaterializer.load(anchor, true).orElseThrow().lines().stream()
                .map(GitDocumentMaterializer.StoredLine::text).toList());
    }

    /** The path of the block a person can edit that has a phrase on one of its lines. */
    private static String pathOf(PublicId anchor, String phrase) {
        return new DocumentOutline(GitDocumentMaterializer.load(anchor, true).orElseThrow()).nodes().stream()
                .filter(n -> n.editable() && n.lines().stream().anyMatch(l -> l.text().contains(phrase))).findFirst()
                .map(n -> "§" + n.path()).orElseThrow(() -> new AssertionError("no block has " + phrase));
    }

    private static String lineStarting(String text, String start) {
        return text.lines().filter(line -> line.startsWith(start)).findFirst()
                .orElseThrow(() -> new AssertionError("no line starts with '" + start + "' in: " + text));
    }

    private static int count(String text, String part) {
        int found = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            found++;
        }
        return found;
    }

    // ── helpers: cards ───────────────────────────────────────────────────────

    /** A card of a journal, on a window that is showing. */
    private StampedDocumentCard card(UUID journalTopic) throws Exception {
        StampedDocumentCard card = onFx(() -> {
            StampedDocumentCard made = (StampedDocumentCard) new StampedDocumentCard.Factory()
                    .createCard(windows.node("card-" + UUID.randomUUID()), journalTopic);
            made.preferences().put("network.ike.komet.document.view", "READING");
            Stage stage = new Stage();
            stage.setScene(new Scene((Parent) made.fxObject(), 1100, 800));
            stage.show();
            made.setSeedParentContext(KlContext.overView(made, viewProperties.nodeView(), "Test journal"));
            made.realize();
            return made;
        });
        cards.add(card);
        return card;
    }

    /** A card of a journal on the repository's document, which has the repository's name. */
    private StampedDocumentCard open(Path dir, UUID journalTopic) throws Exception {
        StampedDocumentCard card = card(journalTopic);
        onFx(() -> {
            card.open(dir.resolve(dir.getFileName() + ".adoc"));
            return null;
        });
        await("the document is shown", () -> card.shown().isPresent() && status(card).startsWith("Materialized "));
        settle();
        return card;
    }

    private static String status(StampedDocumentCard card) {
        return ((Label) card.fxObject().lookup("#stampedDocumentStatus")).getText();
    }

    private static boolean visible(StampedDocumentCard card, String selector) {
        Node node = card.fxObject().lookup(selector);
        if (node == null || !node.isVisible()) {
            return false;
        }
        for (Node up = node.getParent(); up != null; up = up.getParent()) {
            if (!up.isVisible()) {
                return false;
            }
        }
        return true;
    }

    // ── helpers: git ─────────────────────────────────────────────────────────

    /** A repository with one document, named for the repository, with a title of its own. */
    private Path repository(String name, String title) throws Exception {
        Path dir = started(name);
        Files.writeString(dir.resolve(name + ".adoc"), ":topic-id: open-documents-" + name + "\n" + TEXT.formatted(title));
        git(dir, "add", name + ".adoc");
        commit(dir, "Add the " + name + " document");
        return dir;
    }

    private static Path started(String name) throws Exception {
        Path dir = Files.createDirectories(root.resolve(name));
        git(dir, "init", "-q", "-b", "main");
        git(dir, "config", "user.name", "reader");
        git(dir, "config", "user.email", "reader@example.test");
        git(dir, "config", "commit.gpgsign", "false");
        git(dir, "config", "core.hooksPath", "/dev/null");
        return dir;
    }

    private void commit(Path dir, String message) throws Exception {
        git(dir, "commit", "-q", "--no-gpg-sign", "--date=2026-06-" + String.format("%02d", ++day) + "T12:00:00", "-m", message);
    }

    private static String git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        Process p = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes()).strip();
        if (p.waitFor() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + out);
        }
        return out;
    }

    // ── helpers: JavaFX ──────────────────────────────────────────────────────

    private static void await(String what, Callable<Boolean> condition) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!onFx(condition)) {
            if (System.nanoTime() > until) {
                throw new AssertionError("not so after 30 seconds: " + what + openSaying());
            }
            Thread.sleep(20);
        }
    }

    /** Lets what a card reads off the FX thread, and what it then shows and reads in turn, come to an end. */
    private static void settle() throws Exception {
        for (int i = 0; i < 6; i++) {
            assertTrue(ForkJoinPool.commonPool().awaitQuiescence(30, TimeUnit.SECONDS), "the card is still reading");
            onFx(() -> null);
        }
    }

    private static String openSaying() throws Exception {
        return onFx(() -> {
            StringBuilder said = new StringBuilder();
            for (Window window : Window.getWindows()) {
                if (window.getScene() != null && window.getScene().getRoot().lookup("#stampedDocumentStatus") instanceof Label status) {
                    said.append("; the card says: ").append(status.getText());
                }
            }
            return said.toString();
        });
    }

    static <T> T onFx(Callable<T> work) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return work.call();
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(work.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.get(30, TimeUnit.SECONDS);
    }
}
