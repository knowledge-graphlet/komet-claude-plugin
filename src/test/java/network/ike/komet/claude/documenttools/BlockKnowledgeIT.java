/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.documenttools;

import network.ike.komet.document.BlockKnowledge;
import network.ike.komet.document.DocumentEditor;
import network.ike.komet.document.EditDocumentBlock;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.StructuredBlockKind;
import network.ike.komet.document.StructuredBlocks;

import design.knowledge.stamp.adoc.dialect.Block;
import dev.ikm.komet.actions.KometActionResult;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.komet.terms.KometPattern;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.Transaction;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.document.GitDocumentMaterializer.StoredBlock;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Discarding a document's edit takes back the knowledge its structured blocks wrote for it
 * (IKE-Network/ike-issues#1501). A block's text is in the document's pending transaction and the
 * knowledge it states is not, so cancelling the one left the other pending: the next author to
 * edit the block was refused for an edit nobody could see any more. Here each case is a block
 * saved as the card's Save and the assistant's tools save it, through
 * {@link BlockKnowledge#write}, and then the document's edit discarded.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BlockKnowledgeIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    /** A unit the starter set holds, by its UUID, so the statement's result resolves. */
    private static final String UNIT = KometConcept.PERFORMANCE_CIRCUMSTANCE.publicId().asUuidArray()[0].toString();
    private static final String DOCUMENT = """
            :topic-id: discards-%s
            = Discards

            A paragraph before them.

            [complex-concept]
            ----
            concept: k:DiscardDecision[Discard check decision for %s] @id=bk-decision-%s
              expansion: focused k:DiscardInspection[Discard check inspection decision for %s] @id=bk-inspection-%s
                prerequisite: k:DiscardDevice[Discard check device for %s] @id=bk-device-%s
                  value = [1,1] k:DiscardPresence[discard check presence for %s] @id=bk-presence-%s
            ----

            [anf,type=performance,id=bk-problem-found-%s]
            --
            topic::   candidate[material problem in the site's clinical data] disp=PENDING
            result::  [1,1] k:Unit[unit] @id=%s
            method::  candidate[clinical site inspection] disp=PENDING
            --

            A paragraph after them.
            """;

    @TempDir
    Path root;

    private EditCoordinateRecord edit;
    private EditCoordinateRecord assistant;
    private ViewCalculator view;

    @BeforeAll
    void setup() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        try {
            HeadlessFx.select();
            javafx.application.Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit outlives a test class
        }
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        assistant = EditCoordinateRecord.make(KometConcept.KOMET_ASSISTANT.nid(), edit.getDefaultModuleNid(), edit.getDefaultPathNid());
        view = Calculators.View.Default();
    }

    @AfterAll
    void teardown() {
        PrimitiveData.stop();
    }

    /** The case the issue reports: a statement in the knowledge base, edited by hand in its block, and the edit discarded. */
    @Test
    void discardTakesBackTheVersionAnEditWroteAndTheNextAuthorIsNotRefused() throws Exception {
        PublicId anchor = document("version");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        // the statement as the knowledge base has it before the edit: written by an earlier edit, and both published
        assertFalse(saveAndState(anchor, block, "clinical site inspection", "site visit", edit).orElseThrow().blocked());
        long statement = statements(block.nid()).getFirst();
        DocumentEditor.pending(anchor).orElseThrow().commit();
        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().commit();
        Object committed = record(statement).versions().getFirst().fieldValues().get(0);
        Set<Long> before = pendingComponents();

        // the edit by hand writes a second, uncommitted version of the statement, in a transaction of its own
        saveAndState(anchor, block, "site visit", "site inspection visit", edit);
        assertEquals(2, record(statement).versions().size());
        assertTrue(pending(statement).isPresent());

        assertTrue(DocumentEditor.cancel(anchor));
        assertEquals(List.of(), BlockKnowledge.restate(anchor, view, edit), "nothing was pending before the edit, so nothing is stated again");
        assertTrue(pending(statement).isEmpty(), "the version the discarded edit wrote is not left pending");
        assertEquals(1, record(statement).versions().size());
        assertEquals(committed, record(statement).versions().getFirst().fieldValues().get(0), "the statement reads as before the edit");
        assertEquals(before, pendingComponents(), "nothing the discarded edit wrote is left pending");

        // another author edits the block next: no edit of the statement is in the way
        StructuredBlockKind.Written next = saveAndState(anchor, block, "site visit", "on-site inspection", assistant).orElseThrow();
        assertFalse(next.blocked(), next.message());
        assertTrue(next.message().contains("replaced in an uncommitted version"), next.message());
        assertEquals(assistant.getAuthorNidForChanges(), pending(statement).orElseThrow().stamp().authorNid());
        assertTrue(DocumentEditor.cancel(anchor));
        assertEquals(before, pendingComponents());
    }

    /** A statement the discarded edit added, with nothing of it in the knowledge base before. */
    @Test
    void discardTakesBackAStatementTheEditAdded() throws Exception {
        PublicId anchor = document("added");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        Set<Long> before = pendingComponents();

        StructuredBlockKind.Written added = saveAndState(anchor, block, "clinical site inspection", "site visit", edit).orElseThrow();
        assertTrue(added.message().contains("Added ANF statement"), added.message());
        long statement = statements(block.nid()).getFirst();
        // a second save rewrites the pending version where it is: still the edit's own
        saveAndState(anchor, block, "site visit", "site inspection visit", edit);
        assertEquals(1, record(statement).versions().size());

        assertTrue(DocumentEditor.cancel(anchor));
        assertEquals(List.of(), BlockKnowledge.restate(anchor, view, edit));
        assertTrue(pending(statement).isEmpty(), "the statement the discarded edit added is not left pending");
        assertEquals(before, pendingComponents(), "nothing the discarded edit wrote is left pending");
    }

    /**
     * An edit saved and not published leaves its statement pending, and the next edit rewrites
     * that version where it is. Discarding the next edit has nothing of its own to cancel: the
     * pending version is put back to what the saved text states.
     */
    @Test
    void discardPutsBackWhatAnEarlierSavedEditLeftPending() throws Exception {
        PublicId anchor = document("earlier");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        saveAndState(anchor, block, "clinical site inspection", "site visit", edit);
        long statement = statements(block.nid()).getFirst();
        DocumentEditor.pending(anchor).orElseThrow().commit();             // Save: the document's edit is kept, the statement is not published
        Object saved = pending(statement).orElseThrow().fieldValues().get(0);

        saveAndState(anchor, block, "site visit", "site inspection visit", edit);
        assertEquals(1, record(statement).versions().size(), "the pending version is rewritten where it is");
        assertFalse(saved.equals(pending(statement).orElseThrow().fieldValues().get(0)));

        assertTrue(DocumentEditor.cancel(anchor));
        assertTrue(pending(statement).isPresent(), "what the saved edit wrote is not the discarded edit's to cancel");
        List<StructuredBlockKind.Written> restated = BlockKnowledge.restate(anchor, view, edit);
        assertEquals(1, restated.size(), restated.toString());
        assertFalse(restated.getFirst().blocked(), restated.getFirst().message());
        assertEquals(saved, pending(statement).orElseThrow().fieldValues().get(0), "the pending version states the saved text again");
        assertEquals(1, record(statement).versions().size());
        assertEquals(List.of(), BlockKnowledge.restate(anchor, view, edit), "stated once");
        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().cancel();
    }

    /** Restore as pending brings a discarded edit's text back, and its knowledge with it. */
    @Test
    void restoringADiscardedEditStatesItsKnowledgeAgain() throws Exception {
        PublicId anchor = document("restored");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        saveAndState(anchor, block, "clinical site inspection", "site visit", edit);
        long statement = statements(block.nid()).getFirst();
        DocumentEditor.pending(anchor).orElseThrow().commit();
        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().commit();
        Set<Long> before = pendingComponents();

        saveAndState(anchor, block, "site visit", "site inspection visit", edit);
        Object edited = pending(statement).orElseThrow().fieldValues().get(0);
        assertTrue(DocumentEditor.cancel(anchor));
        assertTrue(pending(statement).isEmpty());

        assertEquals(1, DocumentEditor.restore(anchor), "the block's edit is restored as pending");
        List<StructuredBlockKind.Written> stated = BlockKnowledge.stateEdited(anchor, view, edit);
        assertEquals(1, stated.size(), stated.toString());
        assertEquals(edited, pending(statement).orElseThrow().fieldValues().get(0), "the restored text's statement is pending again");

        // and it is the restored edit's own: a second discard takes it back
        assertTrue(DocumentEditor.cancel(anchor));
        assertTrue(pending(statement).isEmpty());
        assertEquals(before, pendingComponents());
    }

    /**
     * A complex concept block writes its concepts on the JavaFX thread, through a composer whose
     * transaction is not the block's to name. Each component it adds is heard there all the same,
     * and discarded with the edit.
     */
    @Test
    void discardTakesBackTheConceptsABlockProposed() throws Exception {
        PublicId anchor = document("proposed");
        StoredBlock block = block(anchor, Block.Kind.LISTING, "[complex-concept");
        Set<Long> before = pendingComponents();

        StructuredBlockKind.Written proposed = saveAndState(anchor, block, "Discard check device for proposed]",
                "Discard check first device for proposed]", edit).orElseThrow();
        assertTrue(proposed.message().startsWith("Proposed the complex concept Discard check decision for proposed"), proposed.message());
        assertTrue(proposed.message().contains("with 3 concepts the knowledge base lacked"), proposed.message());
        long concept = PrimitiveData.nid(PublicIds.of(LocalConcepts.uuid("Discard check decision for proposed")));
        assertEquals(1, specifications(concept).size());
        Set<Long> written = pendingComponents();
        written.removeAll(before);
        assertTrue(written.contains(concept) && written.size() > 4, "the concept, its specification and the concepts it lacked: " + written.size());

        assertTrue(DocumentEditor.cancel(anchor));
        assertEquals(List.of(), BlockKnowledge.restate(anchor, view, edit));
        assertEquals(before, pendingComponents(), "nothing the discarded edit proposed is left pending");
    }

    /**
     * A block's text is saved even when someone else's pending change keeps what it states out of
     * the knowledge base. The write says so, for the card to tell the person, and discarding the
     * edit leaves the other author's change as it is.
     */
    @Test
    void aWriteSomeoneElsesPendingChangeKeepsOutIsToldAsBlocked() throws Exception {
        PublicId anchor = document("blocked");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        saveAndState(anchor, block, "clinical site inspection", "site visit", edit);
        long statement = statements(block.nid()).getFirst();
        DocumentEditor.pending(anchor).orElseThrow().commit();             // saved, and the statement not published
        Object theirs = pending(statement).orElseThrow().fieldValues().get(0);

        StructuredBlockKind.Written refused = saveAndState(anchor, block, "site visit", "on-site inspection", assistant).orElseThrow();
        assertTrue(refused.blocked(), refused.message());
        assertTrue(refused.message().contains("was not written") && refused.message().contains("is pending"), refused.message());
        assertEquals(theirs, pending(statement).orElseThrow().fieldValues().get(0), "nothing is written over the pending edit");

        assertTrue(DocumentEditor.cancel(anchor));
        BlockKnowledge.restate(anchor, view, assistant);
        assertEquals(1, record(statement).versions().size());
        assertEquals(theirs, pending(statement).orElseThrow().fieldValues().get(0), "the other author's change is as it was");
        assertEquals(edit.getAuthorNidForChanges(), pending(statement).orElseThrow().stamp().authorNid());
        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().cancel();
    }

    /**
     * What Warnings and Errors tells the person to do after a write was kept out: once the change
     * in the way is published, Edit block and Save, with the block's text as it is, writes what
     * the block states. The action finds the text unchanged and writes nothing of the document.
     */
    @Test
    void savingTheBlockAgainWritesWhatAKeptOutWriteLeftUnwritten() throws Exception {
        PublicId anchor = document("again");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        saveAndState(anchor, block, "clinical site inspection", "site visit", edit);
        long statement = statements(block.nid()).getFirst();
        DocumentEditor.pending(anchor).orElseThrow().commit();             // saved, and the statement not published
        Object theirs = pending(statement).orElseThrow().fieldValues().get(0);

        assertTrue(saveAndState(anchor, block, "site visit", "on-site inspection", assistant).orElseThrow().blocked());
        DocumentEditor.pending(anchor).orElseThrow().commit();             // the text is saved: the document says what the statement does not
        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().commit();    // the change in the way is published
        assertTrue(pending(statement).isEmpty());

        StoredDocument saved = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        StructuredBlockKind.Source source = StructuredBlocks.source(saved, saved.blocks().get(block.nid()));
        String text = String.join("\n", source.lines());
        assertTrue(text.contains("on-site inspection"), text);
        KometActionResult unchanged = KometActions.expect(KometConcept.EDIT_DOCUMENT_BLOCK)
                .perform(EditDocumentBlock.input(block.nid(), text), view, assistant);
        assertTrue(unchanged.completed(), unchanged.message());
        assertEquals("The text is unchanged; nothing was written.", unchanged.message());
        StructuredBlockKind.Written again = BlockKnowledge.write(anchor, StructuredBlocks.kindOf(block).orElseThrow(),
                StructuredBlockKind.Source.of(text), block.nid(), Optional.of(text), view, assistant).orElseThrow();

        assertFalse(again.blocked(), again.message());
        SemanticEntityVersion written = pending(statement).orElseThrow();
        assertEquals(assistant.getAuthorNidForChanges(), written.stamp().authorNid(), "the statement is written as the block's author");
        assertNotEquals(theirs, written.fieldValues().get(0), "and states the block's text now");
        Transaction.forVersion(written).orElseThrow().cancel();
        DocumentEditor.pending(anchor).ifPresent(Transaction::cancel);
    }

    /**
     * A block's text at each commit is read back, the latest first, and what its write left
     * unpublished is known to be its own, also after the document's edit was saved: by these a
     * kind tells whether a repair revises what the block stated before a mistake.
     */
    @Test
    void theTextsABlockHadAndTheVersionsItWroteAreKnown() throws Exception {
        PublicId anchor = document("texts");
        StoredBlock block = block(anchor, Block.Kind.OPEN, "[anf");
        assertEquals(1, StructuredBlocks.committedTexts(block.nid()).count());

        saveAndState(anchor, block, "clinical site inspection", "site visit", edit);
        long statement = statements(block.nid()).getFirst();
        PublicId written = PrimitiveData.publicId(statement);
        assertEquals(1, StructuredBlocks.committedTexts(block.nid()).count(), "an edit that is not saved is no commit");
        assertTrue(BlockKnowledge.wrote(block.nid(), written));
        DocumentEditor.pending(anchor).orElseThrow().commit();
        Thread.sleep(5);                                                   // the next commit is at a later time
        saveAndState(anchor, block, "site visit", "site inspection visit", edit);
        DocumentEditor.pending(anchor).orElseThrow().commit();

        List<String> texts = StructuredBlocks.committedTexts(block.nid()).toList();
        assertEquals(3, texts.size(), texts.toString());
        assertTrue(texts.get(0).contains("candidate[site inspection visit]"), texts.get(0));
        assertTrue(texts.get(1).contains("candidate[site visit]"), texts.get(1));
        assertTrue(texts.get(2).contains("candidate[clinical site inspection]"), texts.get(2));
        assertTrue(BlockKnowledge.wrote(block.nid(), written), "saved, and the statement not published");
        assertFalse(BlockKnowledge.wrote(block(anchor, Block.Kind.LISTING, "[complex-concept").nid(), written), "another block did not write it");

        Transaction.forVersion(pending(statement).orElseThrow()).orElseThrow().commit();
        assertFalse(BlockKnowledge.wrote(block.nid(), written), "a published version is nobody's edit");
    }

    /** Saves the block with one phrase changed and writes what it states, as the card's Save does. */
    private Optional<StructuredBlockKind.Written> saveAndState(PublicId anchor, StoredBlock stale, String from, String to,
                                                               EditCoordinateRecord as) {
        StoredDocument document = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        StoredBlock block = document.blocks().get(stale.nid());
        StructuredBlockKind.Source source = StructuredBlocks.source(document, block);
        assertTrue(source.content().contains(from), source.content());
        String text = source.withContent(source.content().replace(from, to));
        Optional<String> previous = Optional.of(String.join("\n", source.lines()));
        DocumentEditor.editBlock(anchor, block.nid(), text, as);
        return BlockKnowledge.write(anchor, StructuredBlocks.kindOf(block).orElseThrow(), StructuredBlockKind.Source.of(text), block.nid(),
                previous, view, as);
    }

    /** The components with a version pending in an open transaction: what Unpublished changes would list. */
    private static Set<Long> pendingComponents() {
        Set<Long> pending = new TreeSet<>();
        for (Transaction transaction : Transaction.openTransactions()) {
            transaction.forEachComponentInTransaction(nid -> {
                if (EntityHandle.get(nid).orNull() instanceof Entity<?> entity && !(entity instanceof StampEntity<?>)) {
                    for (EntityVersion version : entity.versions()) {
                        if (version.uncommitted() && !version.canceled()) {
                            pending.add(nid);
                        }
                    }
                }
            });
        }
        return pending;
    }

    /** The semantic's uncommitted version, when it has one. */
    private static Optional<SemanticEntityVersion> pending(long nid) {
        for (SemanticEntityVersion version : record(nid).versions()) {
            if (version.uncommitted() && !version.canceled()) {
                return Optional.of(version);
            }
        }
        return Optional.empty();
    }

    private PublicId document(String name) throws Exception {
        Path dir = repository(name);
        return GitDocumentMaterializer.materialize(dir, dir.resolve("discards.adoc")).anchor();
    }

    private static StoredBlock block(PublicId anchor, Block.Kind kind, String style) {
        return GitDocumentMaterializer.load(anchor, true).orElseThrow().blocks().values().stream()
                .filter(b -> b.kind() == kind && b.parameters().startsWith(style)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + style + " block"));
    }

    private static List<Long> statements(long block) {
        return EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid())
                .toList().stream().map(s -> s.nid()).toList();
    }

    private static List<Long> specifications(long concept) {
        return EntityService.get().semanticsForComponentOfPattern(concept, KometPattern.COMPLEX_CONCEPT_PATTERN.nid())
                .toList().stream().map(s -> s.nid()).toList();
    }

    private static SemanticRecord record(long nid) {
        return (SemanticRecord) EntityHandle.get(nid).expectEntity();
    }

    private Path repository(String name) throws Exception {
        Path dir = Files.createDirectories(root.resolve(name));
        git(dir, "init", "-q", "-b", "main");
        git(dir, "config", "user.name", "author");
        git(dir, "config", "user.email", "author@example.test");
        git(dir, "config", "commit.gpgsign", "false");
        Files.writeString(dir.resolve("discards.adoc"), DOCUMENT.formatted(name, name, name, name, name, name, name, name, name, name, UNIT));
        git(dir, "add", "discards.adoc");
        git(dir, "commit", "-q", "--no-gpg-sign", "--date=2026-03-01T12:00:00", "-m", "Add the document");
        return dir;
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + out);
        }
    }
}
