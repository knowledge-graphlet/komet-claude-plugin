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
package network.ike.komet.claude.questionnaire;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PublicIdentifierRecord;
import dev.ikm.tinkar.entity.RecordListBuilder;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.SemanticRecordBuilder;
import dev.ikm.tinkar.entity.SemanticVersionRecord;
import dev.ikm.tinkar.entity.SemanticVersionRecordBuilder;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import org.eclipse.collections.api.factory.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The statements a questionnaire's answers state, written against the starter set in a store of
 * its own: an answer adds a statement of its entry's identity, a changed answer rewrites the
 * pending version, an answer taken away retires the statement, and what the writer will not
 * write it says. The topics and the scale are concepts of the starter set that stand in for
 * clinical ones, which the starter set does not have.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuestionnaireWritesIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("5b0c9f0e-7a43-4f0b-9d3e-6c2f6f0a8d11");

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** A concept's identifier as a block writes it: every UUID of its public id. */
    private static String id(ConceptFacade concept) {
        return concept.publicId().asUuidList().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    /** A form of two entries that share a list of answers, with the answers given. */
    private static String form(String first, String second) {
        String scale = "k:Scale[scale] @id=" + id(IkeConcept.ANF_MEASURE_RESOLUTION);
        return "form: \"A form\"\n"
                + "  answers: yes-no\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "    choice: \"No\"\n"
                + "      result = [0,0] " + scale + "\n"
                + "    choice: \"Not reported\"\n"
                + "  entry: \"First\" id=first answers=yes-no\n"
                + "    topic = k:First[first] @id=" + id(IkeConcept.STATEMENT_SUPPORTS) + "\n"
                + (first == null ? "" : "    answer = \"" + first + "\"\n")
                + "  entry: \"Second\" id=second answers=yes-no\n"
                + "    topic = k:Second[second] @id=" + id(IkeConcept.STATEMENT_AMENDS) + "\n"
                + (second == null ? "" : "    answer = \"" + second + "\"\n");
    }

    /** A committed document block, referencing a concept that stands for its document. */
    private long block(String name) {
        Transaction transaction = Transaction.make("A block for " + name);
        StampEntity<?> stamp = transaction.getStamp(State.ACTIVE, edit.getAuthorNidForChanges(),
                edit.getDefaultModuleNid(), edit.getDefaultPathNid());
        long nid = EntityService.get().nidForSemantic(IkePattern.DOCUMENT_BLOCK_PATTERN.publicId(), PublicIds.newRandom());
        PublicIdentifierRecord identifier = PublicIdentifierRecord.make(PrimitiveData.publicId(nid));
        RecordListBuilder<SemanticVersionRecord> versions = RecordListBuilder.make();
        SemanticRecord semantic = SemanticRecordBuilder.builder()
                .nid(nid)
                .mostSignificantBits(identifier.mostSignificantBits())
                .leastSignificantBits(identifier.leastSignificantBits())
                .additionalUuidLongs(identifier.additionalUuidLongs())
                .patternNid(IkePattern.DOCUMENT_BLOCK_PATTERN.nid())
                .referencedComponentNid(EntityProxy.Concept.make("A document: " + name,
                        UuidT5Generator.get(NAMESPACE, "document:" + name)).nid())
                .versions(versions)
                .build();
        versions.add(SemanticVersionRecordBuilder.builder().chronology(semantic).stampNid(stamp.nid())
                .fieldValues(Lists.immutable.empty()).build());
        SemanticRecord built = SemanticRecordBuilder.builder(semantic).versions(versions.toImmutable()).build();
        transaction.addComponent(built);
        EntityService.get().putEntity(built);
        transaction.commit();
        return nid;
    }

    private String write(long block, String content) {
        return QuestionnaireWrites.write(content, "trial", block, view, edit);
    }

    /** The statement of an entry, as the store holds it. */
    private static SemanticEntity<SemanticEntityVersion> statement(long block, String entry) {
        PublicId identity = QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), entry);
        assertTrue(PrimitiveData.get().hasPublicId(identity), "the statement of " + entry + " is in the store");
        long nid = EntityService.get().nidForPublicId(identity);
        return EntityService.get().semanticsForComponentOfPattern(block, IkePattern.ANF_STATEMENT_PATTERN.nid()).toList().stream()
                .filter(semantic -> semantic.nid() == nid).findFirst().orElseThrow();
    }

    /** The versions of a statement that count: those not cancelled. */
    private static List<SemanticEntityVersion> standing(SemanticEntity<SemanticEntityVersion> statement) {
        return statement.versions().stream().filter(version -> !version.stamp().canceled()).toList();
    }

    /** The tree an entry's answer states in a form. */
    private DiTreeEntity stated(String content, String entry) {
        Form form = QuestionnaireText.parse(content);
        return QuestionnaireWrites.tree(QuestionnaireText.stated(form.entry(entry).orElseThrow()).orElseThrow(), view);
    }

    /** Commits every pending change of a block's statements. */
    private static void commit(long block) {
        for (SemanticEntity<SemanticEntityVersion> statement : EntityService.get()
                .semanticsForComponentOfPattern(block, IkePattern.ANF_STATEMENT_PATTERN.nid()).toList()) {
            for (SemanticEntityVersion version : statement.versions()) {
                if (version.uncommitted()) {
                    Transaction.forVersion(version).orElseThrow().commit();
                }
            }
        }
    }

    @Test
    void anAnswerAddsAStatementOfItsEntrysOwnIdentityAndASecondSaveWritesNothing() {
        long block = block("added");
        String answered = form("Yes", null);

        String said = write(block, answered);

        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.", said);
        List<SemanticEntity<SemanticEntityVersion>> statements = EntityService.get()
                .semanticsForComponentOfPattern(block, IkePattern.ANF_STATEMENT_PATTERN.nid()).toList();
        assertEquals(1, statements.size(), "one statement references the block: the unanswered entry has none");
        SemanticEntity<SemanticEntityVersion> first = statement(block, "first");
        assertEquals(statements.getFirst().nid(), first.nid(), "its identity is derived from the block and the entry's name");
        assertEquals(1, first.versions().size());
        assertTrue(first.versions().getFirst().uncommitted(), "the statement is uncommitted");
        assertEquals(State.ACTIVE, first.versions().getFirst().stamp().state());
        assertEquals(stated(answered, "first"), first.versions().getFirst().fieldValues().get(0));
        assertEquals(Optional.of(first.publicId()), QuestionnaireWrites.written(block, "first", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "second", view));

        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, answered));
        assertEquals(1, statement(block, "first").versions().size(), "a save that changes no answer writes no version");
    }

    @Test
    void aChangedAnswerRewritesThePendingVersionAndEachEntryKeepsItsOwnStatement() {
        long block = block("changed");
        write(block, form("Yes", null));
        long stamp = statement(block, "first").versions().getFirst().stampNid();

        String said = write(block, form("No", "Yes"));

        assertEquals("The questionnaire trial: 2 statements written in uncommitted versions; commit to keep them.", said);
        SemanticEntity<SemanticEntityVersion> first = statement(block, "first");
        assertEquals(1, first.versions().size(), "the change replaced the pending version rather than stacking on it");
        assertEquals(stamp, first.versions().getFirst().stampNid(), "it joined the pending change");
        assertEquals(stated(form("No", "Yes"), "first"), first.versions().getFirst().fieldValues().get(0));
        assertFalse(stated(form("No", null), "first").equals(stated(form("Yes", null), "first")), "the two answers state different trees");
        assertEquals(stated(form("No", "Yes"), "second"), statement(block, "second").versions().getFirst().fieldValues().get(0));
        assertFalse(first.nid() == statement(block, "second").nid());
    }

    @Test
    void anAnswerTakenAwayBeforeACommitCancelsTheStatementAndANewAnswerWritesItAgain() {
        long block = block("cancelled");
        write(block, form("Yes", null));

        String said = write(block, form(null, null));

        assertEquals("The questionnaire trial: 1 statement retired in uncommitted versions; commit to keep them.", said);
        assertEquals(List.of(), standing(statement(block, "first")), "the pending addition was cancelled: no version stands");
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "first", view));
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, form(null, null)));

        write(block, form("No", null));

        List<SemanticEntityVersion> standing = standing(statement(block, "first"));
        assertEquals(1, standing.size());
        assertEquals(State.ACTIVE, standing.getFirst().stamp().state());
        assertEquals(stated(form("No", null), "first"), standing.getFirst().fieldValues().get(0));
        assertTrue(QuestionnaireWrites.written(block, "first", view).isPresent());
    }

    @Test
    void anAnswerTakenAwayAfterACommitRetiresTheStatementAndPuttingItBackCancelsTheRetirement() {
        long block = block("retired");
        write(block, form("Yes", null));
        commit(block);
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, form("Yes", null)),
                "a committed statement that agrees is left alone");

        String said = write(block, form(null, null));

        assertEquals("The questionnaire trial: 1 statement retired in uncommitted versions; commit to keep them.", said);
        List<SemanticEntityVersion> standing = standing(statement(block, "first"));
        assertEquals(2, standing.size(), "the committed version, and a pending one that retires it");
        SemanticEntityVersion retirement = standing.stream().filter(SemanticEntityVersion::uncommitted).findFirst().orElseThrow();
        assertEquals(State.INACTIVE, retirement.stamp().state());
        assertEquals(stated(form("Yes", null), "first"), retirement.fieldValues().get(0), "a retired statement keeps what it said");
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "first", view));

        // the same answer again: the retirement is cancelled, and the committed statement stands as it was
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.",
                write(block, form("Yes", null)));
        standing = standing(statement(block, "first"));
        assertEquals(1, standing.size());
        assertFalse(standing.getFirst().uncommitted());
        assertTrue(QuestionnaireWrites.written(block, "first", view).isPresent());

        // another answer: a new pending version over the committed one
        write(block, form("No", null));
        standing = standing(statement(block, "first"));
        assertEquals(2, standing.size());
        SemanticEntityVersion pending = standing.stream().filter(SemanticEntityVersion::uncommitted).findFirst().orElseThrow();
        assertEquals(State.ACTIVE, pending.stamp().state());
        assertEquals(stated(form("No", null), "first"), pending.fieldValues().get(0));

        // a retirement that was committed is undone by a new active version
        write(block, form(null, null));
        commit(block);
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "first", view));
        write(block, form("Yes", null));
        assertTrue(QuestionnaireWrites.written(block, "first", view).isPresent());
    }

    @Test
    void anAnswerThatStatesNothingAndAnEntryTheFormNoLongerHasRetireTheirStatements() {
        long block = block("states nothing");
        write(block, form("Yes", "No"));
        commit(block);

        // the first entry's answer now states nothing; the second entry is gone from the form
        String withoutSecond = form("Not reported", null);
        withoutSecond = withoutSecond.substring(0, withoutSecond.indexOf("  entry: \"Second\""));
        String said = write(block, withoutSecond);

        assertEquals("The questionnaire trial: 2 statements retired in uncommitted versions; commit to keep them.", said);
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "first", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "second", view));
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, withoutSecond));
    }

    @Test
    void someoneElsesPendingChangeIsLeftAsItIsAndNamed() {
        long block = block("another author");
        write(block, form("Yes", null));
        EditCoordinateRecord assistant = EditCoordinateRecord.make(IkeConcept.KOMET_ASSISTANT.nid(),
                edit.getDefaultModuleNid(), edit.getDefaultPathNid());

        String said = QuestionnaireWrites.write(form("No", null), "trial", block, view, assistant);

        assertTrue(said.startsWith("The questionnaire trial: its statements already agree with its answers. The statement of first"
                + " was left as it is: an edit of it by "), said);
        assertTrue(said.endsWith(" is pending."), said);
        assertEquals(stated(form("Yes", null), "first"), statement(block, "first").versions().getFirst().fieldValues().get(0),
                "nothing was written over the pending edit");
    }

    @Test
    void whatTheWriterWillNotWriteItSays() {
        long notABlock = EntityProxy.Concept.make("Not a block", UuidT5Generator.get(NAMESPACE, "not a block")).nid();
        assertEquals("The questionnaire trial wrote no statement: it is not a block of a document.",
                write(notABlock, form("Yes", null)));

        long block = block("refusals");
        assertTrue(write(block, "entry: \"No form above it\"\n").startsWith("The questionnaire trial wrote no statement: a questionnaire is one form"));

        String unknown = "3f2c1a7e-9b4d-5e6f-8a1b-2c3d4e5f6a7b";
        String said = write(block, form("Yes", null).replace(id(IkeConcept.STATEMENT_SUPPORTS), unknown));
        assertEquals("The questionnaire trial: its statements already agree with its answers. The answer of first states no statement:"
                + " it names " + unknown + ", which is not in this knowledge base.", said);
        assertEquals(List.of(), EntityService.get().semanticsForComponentOfPattern(block, IkePattern.ANF_STATEMENT_PATTERN.nid()).toList(),
                "no refused answer added a statement");
    }
}
