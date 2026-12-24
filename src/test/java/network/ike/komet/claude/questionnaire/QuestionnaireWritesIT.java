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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.komet.terms.KometPattern;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityCodec3;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.transform.EntityToTinkarSchemaTransformer;
import dev.ikm.tinkar.entity.transform.TinkarSchemaToEntityTransformer;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.SemanticFacade;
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
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anf.model.AnfExpression;
import network.ike.komet.claude.anf.model.AnfExpressionBuilder;
import network.ike.komet.claude.anf.model.AnfStatement;
import network.ike.komet.claude.complexconcept.ComplexConceptWrites;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The statements a questionnaire's answers state, written against the starter set in a store of
 * its own: an answer adds a statement of its entry's identity, a changed answer rewrites the
 * pending version, an answer taken away retires the statement, and what the writer will not
 * write it says. An entry that adds to another entry's statement writes none of its own: its
 * field is in that statement, a place of service of a performance among them. An answer that
 * states several statements has each written under its own identity, and each retired when the
 * answer no longer states it. A question about a Complex Concept writes what that concept's
 * specification in the store says: the focus and each prerequisite, a precondition of the focus,
 * or each member. A Complex Concept that asserts a relation of its own, as a complication is due
 * to a disease, is written itself whatever the answer, and an answer that affirms it writes its
 * focus and its cause as well, the first with the second as an associated statement under that
 * relation. The topics, the scale, the
 * device and the places are concepts of the starter set that stand in for clinical ones, which
 * the starter set does not have.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuestionnaireWritesIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("5b0c9f0e-7a43-4f0b-9d3e-6c2f6f0a8d11");
    /** Two concepts of the starter set that stand in for places of care. */
    private static final ConceptFacade HERE = KometConcept.STATEMENT_FOLLOWS_IN_TIME;
    private static final ConceptFacade THERE = KometConcept.KOMET_ASSISTANT;

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        // a Complex Concept is written as Propose writes a concept, on the JavaFX application thread
        try {
            HeadlessFx.select();
            javafx.application.Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit outlives a test class
        }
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
        String scale = "k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        return "form: \"A form\"\n"
                + "  answers: yes-no\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "    choice: \"No\"\n"
                + "      result = [0,0] " + scale + "\n"
                + "    choice: \"Not reported\"\n"
                + "  entry: \"First\" id=first answers=yes-no\n"
                + "    topic = k:First[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + (first == null ? "" : "    answer = \"" + first + "\"\n")
                + "  entry: \"Second\" id=second answers=yes-no\n"
                + "    topic = k:Second[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n"
                + (second == null ? "" : "    answer = \"" + second + "\"\n");
    }

    /** A committed document block, referencing a concept that stands for its document. */
    private long block(String name) {
        Transaction transaction = Transaction.make("A block for " + name);
        StampEntity<?> stamp = transaction.getStamp(State.ACTIVE, edit.getAuthorNidForChanges(),
                edit.getDefaultModuleNid(), edit.getDefaultPathNid());
        long nid = EntityService.get().nidForSemantic(KometPattern.DOCUMENT_BLOCK_PATTERN.publicId(), PublicIds.newRandom());
        PublicIdentifierRecord identifier = PublicIdentifierRecord.make(PrimitiveData.publicId(nid));
        RecordListBuilder<SemanticVersionRecord> versions = RecordListBuilder.make();
        SemanticRecord semantic = SemanticRecordBuilder.builder()
                .nid(nid)
                .mostSignificantBits(identifier.mostSignificantBits())
                .leastSignificantBits(identifier.leastSignificantBits())
                .additionalUuidLongs(identifier.additionalUuidLongs())
                .patternNid(KometPattern.DOCUMENT_BLOCK_PATTERN.nid())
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
        return QuestionnaireWrites.write(content, "trial", block, view, edit).message();
    }

    /** The statement of an entry, as the store has it. */
    private static SemanticEntity<SemanticEntityVersion> statement(long block, String entry) {
        PublicId identity = QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), entry);
        assertTrue(PrimitiveData.get().hasPublicId(identity), "the statement of " + entry + " is in the store");
        long nid = EntityService.get().nidForPublicId(identity);
        return EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().stream()
                .filter(semantic -> semantic.nid() == nid).findFirst().orElseThrow();
    }

    /** The versions of a statement that count: those not cancelled. */
    private static List<SemanticEntityVersion> standing(SemanticEntity<SemanticEntityVersion> statement) {
        return statement.versions().stream().filter(version -> !version.stamp().canceled()).toList();
    }

    /** The tree an entry's answer states in a form. */
    private DiTreeEntity stated(String content, String entry) {
        Form form = QuestionnaireText.parse(content);
        return QuestionnaireWrites.tree(QuestionnaireText.stated(form, form.entry(entry).orElseThrow()).orElseThrow(), view);
    }

    /** Commits every pending change of a block's statements. */
    private static void commit(long block) {
        for (SemanticEntity<SemanticEntityVersion> statement : EntityService.get()
                .semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList()) {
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
                .semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList();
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

    /**
     * A form of one entry that states a statement and entries that add a field to it: the device,
     * the place, and the place asked a second time.
     */
    private static String oneStatement(String first, String device, String place, String placeAgain) {
        String scale = "k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        return "form: \"One statement\"\n"
                + "  entry: \"First\" id=first\n"
                + "    topic = k:First[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "    choice: \"Not reported\"\n"
                + (first == null ? "" : "    answer = \"" + first + "\"\n")
                + "  entry: \"With which device?\" id=device adds=first\n"
                + "    choice: \"The device\"\n"
                + "      device = k:Device[device] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n"
                + (device == null ? "" : "    answer = \"" + device + "\"\n")
                + "  entry: \"Where?\" id=place adds=first\n"
                + "    choice: \"Here\"\n"
                + "      place_of_service = k:Here[here] @id=" + id(HERE) + "\n"
                + "    choice: \"There\"\n"
                + "      place_of_service = k:There[there] @id=" + id(THERE) + "\n"
                + (place == null ? "" : "    answer = \"" + place + "\"\n")
                + "  entry: \"Where, asked again?\" id=place-again adds=first\n"
                + "    choice: \"Here\"\n"
                + "      place_of_service = k:Here[here] @id=" + id(HERE) + "\n"
                + "    choice: \"There\"\n"
                + "      place_of_service = k:There[there] @id=" + id(THERE) + "\n"
                + (placeAgain == null ? "" : "    answer = \"" + placeAgain + "\"\n");
    }

    /** The performance the statement of the entry first has in its latest version. */
    private static AnfStatement.Circumstance.Performance performance(long block) {
        SemanticEntity<SemanticEntityVersion> statement = statement(block, "first");
        DiTreeEntity tree = (DiTreeEntity) standing(statement).getLast().fieldValues().get(0);
        return (AnfStatement.Circumstance.Performance) AnfExpression.from(tree).root().circumstance().orElseThrow();
    }

    @Test
    void anAnswerThatAddsToAnotherEntrysStatementIsAFieldOfThatStatementAndWritesNoneOfItsOwn() {
        long block = block("one statement");

        String said = write(block, oneStatement("Yes", "The device", "Here", null));

        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.", said);
        assertEquals(1, EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().size(),
                "three answers, one statement");
        for (String adding : List.of("device", "place", "place-again")) {
            assertFalse(PrimitiveData.get().hasPublicId(QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), adding)),
                    "no statement has the identity of the adding entry " + adding);
            assertEquals(Optional.empty(), QuestionnaireWrites.written(block, adding, view));
        }
        assertEquals(stated(oneStatement("Yes", "The device", "Here", null), "first"),
                statement(block, "first").versions().getFirst().fieldValues().get(0));
        AnfStatement.Circumstance.Performance performance = performance(block);
        assertEquals(HERE.nid(), performance.placeOfService().orElseThrow().concept().orElseThrow().nid(),
                "the place is the place of service of the performance");
        assertEquals(KometConcept.STATEMENT_AMENDS.nid(), performance.device().orElseThrow().concept().orElseThrow().nid());
        assertEquals("The questionnaire trial: its statements already agree with its answers.",
                write(block, oneStatement("Yes", "The device", "Here", null)));

        // another place: the one statement is written again, and it is still the only one
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.",
                write(block, oneStatement("Yes", "The device", "There", null)));
        assertEquals(THERE.nid(), performance(block).placeOfService().orElseThrow().concept().orElseThrow().nid());

        // the place's answer taken away: the statement stands without a place of service, with its device
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.",
                write(block, oneStatement("Yes", "The device", null, null)));
        assertTrue(performance(block).placeOfService().isEmpty());
        assertTrue(performance(block).device().isPresent());
        assertEquals(1, standing(statement(block, "first")).size(), "each change replaced the pending version");
    }

    @Test
    void anAddingAnswerStatesNothingWhileTheEntryItNamesStatesNoStatement() {
        long block = block("nothing to add to");

        assertEquals("The questionnaire trial: its statements already agree with its answers.",
                write(block, oneStatement(null, "The device", "Here", null)));
        assertEquals("The questionnaire trial: its statements already agree with its answers.",
                write(block, oneStatement("Not reported", "The device", "Here", null)));
        assertEquals(List.of(), EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList());

        write(block, oneStatement("Yes", "The device", "Here", null));
        commit(block);
        // the named entry's answer taken away: its statement is retired, and the adding answers write nothing
        assertEquals("The questionnaire trial: 1 statement retired in uncommitted versions; commit to keep them.",
                write(block, oneStatement(null, "The device", "Here", null)));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "first", view));
        assertEquals(1, EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().size());
    }

    @Test
    void twoAddingAnswersThatDisagreeAreLeftOutOfTheStatementAndNamed() {
        long block = block("two places");

        String said = write(block, oneStatement("Yes", "The device", "Here", "There"));

        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them."
                + " The answer of place is not in the statement of first: it writes place of service, which the answer of place-again"
                + " also writes, with another value."
                + " The answer of place-again is not in the statement of first: it writes place of service, which the answer of place"
                + " also writes, with another value.", said);
        assertTrue(performance(block).placeOfService().isEmpty(), "neither place was written over the other: the statement has no place of service");
        assertTrue(performance(block).device().isPresent(), "the device, which nothing disagrees with, is in the statement");

        // the two answers made to agree: the place of service is written once
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.",
                write(block, oneStatement("Yes", "The device", "There", "There")));
        assertEquals(THERE.nid(), performance(block).placeOfService().orElseThrow().concept().orElseThrow().nid());
    }

    @Test
    void someoneElsesPendingChangeIsLeftAsItIsAndNamed() {
        long block = block("another author");
        write(block, form("Yes", null));
        EditCoordinateRecord assistant = EditCoordinateRecord.make(KometConcept.KOMET_ASSISTANT.nid(),
                edit.getDefaultModuleNid(), edit.getDefaultPathNid());

        network.ike.komet.document.StructuredBlockKind.Written written = QuestionnaireWrites.write(form("No", null), "trial", block, view, assistant);
        String said = written.message();
        assertTrue(written.blocked(), "left as it is for someone else's pending edit: the person is told, not only the status line");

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
        String said = write(block, form("Yes", null).replace(id(KometConcept.STATEMENT_SUPPORTS), unknown));
        assertEquals("The questionnaire trial: its statements already agree with its answers. The answer of first states no statement:"
                + " it names " + unknown + ", which is not in this knowledge base.", said);
        assertEquals(List.of(), EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList(),
                "no refused answer added a statement");
    }

    // ── One answer, several statements ────────────────────────────────────────

    /**
     * A form of one entry whose choices state more than its own statement: one states a further
     * performance, one states two further statements and none of the entry's own, and one states
     * the entry's own alone.
     */
    private static String several(String answer) {
        String scale = "k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        String first = "k:First[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS);
        String second = "k:Second[second] @id=" + id(KometConcept.STATEMENT_AMENDS);
        return "form: \"A form\"\n"
                + "  entry: \"How was it classified?\" id=classified\n"
                + "    topic = " + first + "\n"
                + "    choice: \"Confirmed\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "      statement: test\n"
                + "        topic = " + second + "\n"
                + "        result = [1,1] " + scale + "\n"
                + "    choice: \"Probable\"\n"
                + "      statement: illness\n"
                + "        topic = " + first + "\n"
                + "        result = [0,1] " + scale + "\n"
                + "      statement: retest type=request\n"
                + "        topic = " + second + "\n"
                + "    choice: \"Not a case\"\n"
                + "      result = [0,0] " + scale + "\n"
                + (answer == null ? "" : "    answer = \"" + answer + "\"\n");
    }

    /** A further statement of the entry classified, as the store has it. */
    private static SemanticEntity<SemanticEntityVersion> further(long block, String name) {
        PublicId identity = QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), "classified", name);
        assertTrue(PrimitiveData.get().hasPublicId(identity), "the statement " + name + " is in the store");
        long nid = EntityService.get().nidForPublicId(identity);
        return EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().stream()
                .filter(semantic -> semantic.nid() == nid).findFirst().orElseThrow();
    }

    /** The tree a further statement of the entry classified states in a form. */
    private DiTreeEntity furtherStated(String content, String name) {
        Form form = QuestionnaireText.parse(content);
        return QuestionnaireWrites.tree(QuestionnaireText.further(form.entry("classified").orElseThrow()).stream()
                .filter(stated -> stated.name().equals(name)).findFirst().orElseThrow(), view);
    }

    @Test
    void oneAnswerWritesEachStatementItStatesUnderAnIdentityOfItsOwn() {
        long block = block("several");
        String confirmed = several("Confirmed");
        assertEquals(List.of(), QuestionnaireText.parse(confirmed).problems());
        assertEquals(List.of(), QuestionnaireText.statementProblems(QuestionnaireText.parse(confirmed)));

        String said = write(block, confirmed);

        assertEquals("The questionnaire trial: 2 statements written in uncommitted versions; commit to keep them.", said);
        assertEquals(2, EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().size(),
                "the entry's own statement and the further one");
        SemanticEntity<SemanticEntityVersion> own = statement(block, "classified");
        SemanticEntity<SemanticEntityVersion> test = further(block, "test");
        assertFalse(own.nid() == test.nid(), "each statement has an identity of its own");
        assertEquals(QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), "classified"),
                QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), "classified", ""),
                "the entry's own statement keeps the identity it always had");
        assertEquals(stated(confirmed, "classified"), own.versions().getFirst().fieldValues().get(0));
        assertEquals(furtherStated(confirmed, "test"), test.versions().getFirst().fieldValues().get(0));
        assertFalse(stated(confirmed, "classified").equals(furtherStated(confirmed, "test")), "the two say different things");
        assertEquals(Optional.of(own.publicId()), QuestionnaireWrites.written(block, "classified", view));
        assertEquals(Optional.of(test.publicId()), QuestionnaireWrites.written(block, "classified", "test", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", "retest", view));
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, confirmed));
    }

    @Test
    void aChangedAnswerRetiresTheStatementsItNoLongerStatesAndWritesThoseItNowStates() {
        long block = block("several, changed");
        write(block, several("Confirmed"));
        commit(block);

        // the choice now chosen states two further statements, and neither the entry's own nor the test
        String probable = several("Probable");
        String said = write(block, probable);

        assertEquals("The questionnaire trial: 2 statements written, 2 statements retired in uncommitted versions; commit to keep them.",
                said);
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", "test", view));
        assertEquals(State.INACTIVE, standing(further(block, "test")).getLast().stamp().state(),
                "a committed statement the answer no longer states is retired, not removed");
        assertTrue(QuestionnaireWrites.written(block, "classified", "illness", view).isPresent());
        assertTrue(QuestionnaireWrites.written(block, "classified", "retest", view).isPresent());
        DiTreeEntity retest = (DiTreeEntity) further(block, "retest").versions().getFirst().fieldValues().get(0);
        assertInstanceOf(AnfStatement.Circumstance.Request.class, AnfExpression.from(retest).root().circumstance().orElseThrow(),
                "a further statement is of the type it names");
        assertEquals(furtherStated(probable, "illness"), further(block, "illness").versions().getFirst().fieldValues().get(0));

        // a third choice: the entry's own statement stands again, and the two not yet committed are cancelled
        assertEquals("The questionnaire trial: 1 statement written, 2 statements retired in uncommitted versions; commit to keep them.",
                write(block, several("Not a case")));
        assertTrue(QuestionnaireWrites.written(block, "classified", view).isPresent());
        assertEquals(List.of(), standing(further(block, "illness")), "an addition not yet committed is cancelled: no version stands");
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", "retest", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", "test", view), "the test stays retired");

        // the first choice again: the test's retirement is cancelled, and it stands as it was committed
        write(block, several("Confirmed"));
        assertTrue(QuestionnaireWrites.written(block, "classified", "test", view).isPresent());
        assertEquals(1, standing(further(block, "test")).size());
    }

    @Test
    void anAnswerTakenAwayRetiresEveryStatementItStated() {
        long block = block("several, cleared");
        write(block, several("Confirmed"));
        commit(block);

        String said = write(block, several(null));

        assertEquals("The questionnaire trial: 2 statements retired in uncommitted versions; commit to keep them.", said);
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "classified", "test", view));
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, several(null)));
    }

    // ── A question about a Complex Concept ────────────────────────────────────

    private static final String SCALE = "k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);

    /** Writes the specification a complex-concept block states, as saving the block does. */
    private void specify(String body) {
        ComplexConceptWrites.Written written = ComplexConceptWrites.write(body, view, edit, LocalConcepts.Context.ALONE);
        assertTrue(written.wrote(), written.message());
    }

    /** A form with one question about a Complex Concept the store has under a name, answered Yes or No. */
    private static String about(String concept, String answer) {
        return "form: \"A form\"\n"
                + "  entry: \"Asked\" id=asked\n"
                + "    topic = k:Asked[" + concept + "] @id=asked-concept\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + SCALE + "\n"
                + "    choice: \"No\"\n"
                + "      result = [0,0] " + SCALE + "\n"
                + (answer == null ? "" : "    answer = \"" + answer + "\"\n");
    }

    /** The statements of a block, each read as a statement. */
    private static List<AnfStatement.Root> statements(long block) {
        return EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().stream()
                .filter(statement -> !standing(statement).isEmpty())
                .map(statement -> AnfExpression.from((DiTreeEntity) standing(statement).getLast().fieldValues().get(0)).root())
                .toList();
    }

    /** The nid of the concept a statement is about. */
    private static long topic(AnfStatement.Root statement) {
        return statement.context().orElseThrow().topic().orElseThrow().singleConcept().orElseThrow().nid();
    }

    /** The statement of a block about a concept. */
    private static AnfStatement.Root about(long block, ConceptFacade concept) {
        return statements(block).stream().filter(statement -> topic(statement) == concept.nid()).findFirst().orElseThrow();
    }

    /** A statement's result. */
    private static AnfStatement.Attribute.Measure result(AnfStatement.Root statement) {
        return ((AnfStatement.Circumstance.Performance) statement.circumstance().orElseThrow()).result().orElseThrow();
    }

    @Test
    void aQuestionAboutAFocusedComplexConceptWritesTheFocusAndEachPrerequisiteAsAPreconditionOfIt() {
        specify("concept: k:Reading[Sitting reading of the trial] @id=trial-reading\n"
                + "  expansion: focused k:Focus[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    prerequisite: k:Sitting[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + " association=precondition\n"
                + "      value = [1,1] " + SCALE + "\n"
                + "    prerequisite: k:Rested[third] @id=" + id(KometConcept.STATEMENT_REPLICATES) + " association=precondition\n"
                + "      value = [5,inf) " + SCALE + "\n");
        long block = block("focused");
        String answered = about("Sitting reading of the trial", "Yes");
        assertEquals(List.of(), QuestionnaireText.statementProblems(QuestionnaireExpansions.expand(QuestionnaireText.parse(answered), view)));

        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, answered));

        // the answer is the result of the focus, in the entry's own statement; the Complex Concept is no statement's topic
        SemanticEntity<SemanticEntityVersion> own = statement(block, "asked");
        assertEquals(3, statements(block).size());
        AnfStatement.Root focus = about(block, KometConcept.STATEMENT_SUPPORTS);
        assertEquals(1, result(focus).lowerBound().orElseThrow().intValue());
        assertTrue(focus.associatedStatements().isEmpty(), "the focus names no other statement");
        assertEquals(KometConcept.STATEMENT_SUPPORTS.nid(),
                topic(AnfExpression.from((DiTreeEntity) own.versions().getFirst().fieldValues().get(0)).root()));

        // each prerequisite has its fixed value, and the focus statement as its associated statement, a precondition of it
        AnfStatement.Root sitting = about(block, KometConcept.STATEMENT_AMENDS);
        assertEquals(1, result(sitting).lowerBound().orElseThrow().intValue());
        AnfStatement.Root rested = about(block, KometConcept.STATEMENT_REPLICATES);
        assertEquals(5, result(rested).lowerBound().orElseThrow().intValue());
        assertTrue(result(rested).upperBound().isEmpty(), "five or more");
        for (AnfStatement.Root prerequisite : List.of(sitting, rested)) {
            assertEquals(1, prerequisite.associatedStatements().size());
            AnfStatement.Attribute.AssociatedStatement association = prerequisite.associatedStatements().getFirst();
            assertEquals(own.nid(), association.statement().orElseThrow().nid());
            assertEquals(KometConcept.PRECONDITION_ASSOCIATION.nid(), association.associationType().orElseThrow().nid());
        }
        // a prerequisite's statement keeps its identity by the concept it is about, whatever that concept is called
        assertEquals(Optional.of(QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), "asked",
                        KometConcept.STATEMENT_AMENDS.publicId().leastUuid().toString())),
                QuestionnaireWrites.written(block, "asked", KometConcept.STATEMENT_AMENDS.publicId().leastUuid().toString(), view));

        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, answered));

        commit(block);

        // a prerequisite's statement comes back from a change set as it went in: its reference to the focus statement
        // is one to a semantic, which the store's record format writes. Read back as one to a concept it was refused,
        // and the change set a published form wrote would not load when its knowledge base was next opened
        long sittingNid = EntityService.get().nidForPublicId(QuestionnaireWrites.written(block, "asked",
                KometConcept.STATEMENT_AMENDS.publicId().leastUuid().toString(), view).orElseThrow());
        List<Entity<? extends EntityVersion>> read = new ArrayList<>();
        TinkarSchemaToEntityTransformer.getInstance().transform(
                EntityToTinkarSchemaTransformer.getInstance().transform(EntityHandle.get(sittingNid).expectEntity()), read::add, stamp -> { });
        SemanticEntity<?> again = (SemanticEntity<?>) read.getFirst();
        assertEquals(sittingNid, again.nid());
        EntityFacade named = AnfExpression.from((DiTreeEntity) again.versions().getLast().fieldValues().get(0)).root()
                .associatedStatements().getFirst().statement().orElseThrow();
        assertEquals(own.nid(), named.nid());
        assertInstanceOf(SemanticFacade.class, named, "a reference to a statement is one to a semantic");
        assertTrue(EntityCodec3.write(again).length > 0, "the record format writes it");

        // the answer taken away retires the focus and both prerequisites
        assertEquals("The questionnaire trial: 3 statements retired in uncommitted versions; commit to keep them.",
                write(block, about("Sitting reading of the trial", null)));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", view));
    }

    @Test
    void aQuestionAboutAUniformComplexConceptWritesAStatementForEachMemberAndNoneWhenTheAnswerDoesNotSayWhich() {
        specify("concept: k:Symptoms[Either symptom of the trial] @id=trial-symptoms\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or " + SCALE + " unsafe=refuse\n"
                + "    member: k:One[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    member: k:Two[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n");
        long block = block("uniform");

        // No: neither member is present, and that is said of each
        assertEquals("The questionnaire trial: 2 statements written in uncommitted versions; commit to keep them.",
                write(block, about("Either symptom of the trial", "No")));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", view), "there is no statement about the whole");
        assertEquals(2, statements(block).size());
        for (ConceptFacade member : List.of(KometConcept.STATEMENT_SUPPORTS, KometConcept.STATEMENT_AMENDS)) {
            AnfStatement.Root stated = about(block, member);
            assertEquals(0, result(stated).upperBound().orElseThrow().intValue());
            assertTrue(stated.associatedStatements().isEmpty());
        }
        assertEquals("The questionnaire trial: its statements already agree with its answers.",
                write(block, about("Either symptom of the trial", "No")));
        commit(block);

        // Yes: at least one is present, and the answer does not say which. This scale is not the Presence scale, so it
        // has no value for not determined: nothing is stated, and the writer says so
        String said = write(block, about("Either symptom of the trial", "Yes"));
        assertTrue(said.startsWith("The questionnaire trial: 2 statements retired in uncommitted versions; commit to keep them."
                + " The answer of asked is not stated of each member: this answer says that at least one of "), said);
        assertTrue(said.endsWith("has this value, and not which one. Nothing is stated for it; answer a question about each."), said);
        assertEquals(List.of(), statements(block).stream().filter(statement -> result(statement).lowerBound()
                .map(bound -> bound.intValue() == 1).orElse(false)).toList(), "no member is said to be present");
    }

    @Test
    void anAnswerThatDoesNotSayWhichMemberWritesEachAsNotDeterminedAndAFollowUpAnswerMakesTheSameStatementKnown() {
        String presence = "k:Presence[presence] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        specify("concept: k:Signs[Either sign of the trial] @id=trial-signs\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or " + presence + " unsafe=refuse\n"
                + "    member: k:One[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    member: k:Two[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n");
        long block = block("unknown");

        // Yes: at least one is present, and the answer does not say which. Known: the Complex Concept itself is
        // present. Explicitly unknown: each member, written as not determined
        String yes = about("Either sign of the trial", "Yes").replace(SCALE, presence);
        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, yes));
        assertTrue(QuestionnaireWrites.written(block, "asked", view).isPresent(), "the statement about the whole");
        assertEquals(3, statements(block).size());
        for (ConceptFacade member : List.of(KometConcept.STATEMENT_SUPPORTS, KometConcept.STATEMENT_AMENDS)) {
            AnfStatement.Attribute.Measure result = result(about(block, member));
            assertEquals(0, result.lowerBound().orElseThrow().intValue());
            assertEquals(1, result.upperBound().orElseThrow().intValue());
        }
        commit(block);

        // each one is a follow-up question; its answer makes that same statement known, and leaves the other as it is
        Form read = QuestionnaireExpansions.expand(QuestionnaireText.parse(yes), view);
        List<QuestionnaireText.FollowUp> questions = QuestionnaireText.followUps(read, read.entry("asked").orElseThrow());
        assertEquals(2, questions.size());
        String first = questions.getFirst().name();
        PublicId before = QuestionnaireWrites.written(block, "asked", first, view).orElseThrow();
        String one = QuestionnaireText.withFollowUp(yes, read.entry("asked").orElseThrow(), first, Optional.of(QuestionnaireText.Settled.YES));
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.", write(block, one));
        assertEquals(before, QuestionnaireWrites.written(block, "asked", first, view).orElseThrow(), "the same statement");
        assertEquals(3, statements(block).size());
        AnfStatement.Attribute.Measure known = result(about(block, KometConcept.STATEMENT_SUPPORTS));
        assertEquals(1, known.lowerBound().orElseThrow().intValue());
        assertEquals(1, known.upperBound().orElseThrow().intValue());
        AnfStatement.Attribute.Measure other = result(about(block, KometConcept.STATEMENT_AMENDS));
        assertEquals(0, other.lowerBound().orElseThrow().intValue());
        assertEquals(1, other.upperBound().orElseThrow().intValue());
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, one));
        commit(block);

        // No says it of each member: the statement about the whole goes, and nothing is left to ask
        String no = about("Either sign of the trial", "No").replace(SCALE, presence);
        assertEquals("The questionnaire trial: 2 statements written, 1 statement retired in uncommitted versions; commit to keep them.",
                write(block, no));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", view));
        for (ConceptFacade member : List.of(KometConcept.STATEMENT_SUPPORTS, KometConcept.STATEMENT_AMENDS)) {
            assertEquals(0, result(about(block, member)).upperBound().orElseThrow().intValue());
        }
        Form denied = QuestionnaireExpansions.expand(QuestionnaireText.parse(no), view);
        assertEquals(List.of(), QuestionnaireText.followUps(denied, denied.entry("asked").orElseThrow()));
    }

    @Test
    void anAnswerToAnAdditionalQuestionAboutAComplexConceptWritesAStatementForEachOfItsMembersUnderANameWithinIt() {
        String presence = "k:Presence[presence] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        specify("concept: k:Signs[Either sign of the nested trial] @id=nested-signs\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or " + presence + " unsafe=refuse\n"
                + "    member: k:One[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    member: k:Two[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n");
        // a second Complex Concept, one of whose members is the first
        PublicId signs = LocalConcepts.identity("Either sign of the nested trial", view);
        specify("concept: k:Findings[Any finding of the nested trial] @id=nested-findings\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or " + presence + " unsafe=refuse\n"
                + "    member: k:Signs[Either sign of the nested trial] @id="
                + signs.asUuidList().stream().map(UUID::toString).collect(Collectors.joining(",")) + "\n"
                + "    member: k:Three[third] @id=" + id(KometConcept.STATEMENT_REPLICATES) + "\n");
        long block = block("nested");

        // Yes: the whole is known, and each member is not determined. The member that is a Complex Concept is not
        // expanded while it is not determined
        String yes = about("Any finding of the nested trial", "Yes").replace(SCALE, presence);
        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, yes));
        Form read = QuestionnaireExpansions.expand(QuestionnaireText.parse(yes), view);
        assertEquals(List.of(), QuestionnaireText.statementProblems(read));
        List<QuestionnaireText.FollowUp> questions = QuestionnaireText.followUps(read, read.entry("asked").orElseThrow());
        // each question is asked by the name the knowledge base has for what it is about
        assertEquals(2, questions.size());
        assertEquals("Either sign of the nested trial", questions.getFirst().words());
        String other = questions.getLast().words();
        String inner = questions.getFirst().name();

        // Yes to the question about that member: it is known, and each of its own members is written as not
        // determined, under a name within it
        String one = QuestionnaireText.withFollowUp(yes, read.entry("asked").orElseThrow(), inner, Optional.of(QuestionnaireText.Settled.YES));
        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, one));
        assertEquals(5, statements(block).size());
        Form again = QuestionnaireExpansions.expand(QuestionnaireText.parse(one), view);
        List<QuestionnaireText.FollowUp> deeper = QuestionnaireText.followUps(again, again.entry("asked").orElseThrow());
        assertEquals(4, deeper.size(), "the member's own two members, beneath it");
        assertEquals(List.of("Either sign of the nested trial", other), List.of(deeper.getFirst().words(), deeper.getLast().words()));
        assertEquals(List.of(inner, inner), List.of(QuestionnaireExplication.above(deeper.get(1).name()),
                QuestionnaireExplication.above(deeper.get(2).name())));
        String first = deeper.get(1).name();
        assertEquals(inner, QuestionnaireExplication.above(first), "named within the statement it was raised for");
        PublicId before = QuestionnaireWrites.written(block, "asked", first, view).orElseThrow();
        AnfStatement.Attribute.Measure unknown = result(about(block, KometConcept.STATEMENT_SUPPORTS));
        assertEquals(0, unknown.lowerBound().orElseThrow().intValue());
        assertEquals(1, unknown.upperBound().orElseThrow().intValue());

        // an answer at that depth makes that same statement known
        String two = QuestionnaireText.withFollowUp(one, again.entry("asked").orElseThrow(), first, Optional.of(QuestionnaireText.Settled.YES));
        assertEquals("The questionnaire trial: 1 statement written in uncommitted versions; commit to keep them.", write(block, two));
        assertEquals(before, QuestionnaireWrites.written(block, "asked", first, view).orElseThrow(), "the same statement");
        assertEquals(1, result(about(block, KometConcept.STATEMENT_SUPPORTS)).lowerBound().orElseThrow().intValue());
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, two));
        commit(block);

        // No to the question about the member says it of each of its members: its own statement goes, each of theirs
        // is absent, and the answer kept beneath it goes with it
        Form third = QuestionnaireExpansions.expand(QuestionnaireText.parse(two), view);
        String no = QuestionnaireText.withFollowUp(two, third.entry("asked").orElseThrow(), inner, Optional.of(QuestionnaireText.Settled.NO));
        assertFalse(no.contains(first), no);
        assertEquals("The questionnaire trial: 2 statements written, 1 statement retired in uncommitted versions; commit to keep them.",
                write(block, no));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", inner, view));
        for (ConceptFacade member : List.of(KometConcept.STATEMENT_SUPPORTS, KometConcept.STATEMENT_AMENDS)) {
            assertEquals(0, result(about(block, member)).upperBound().orElseThrow().intValue());
        }
        Form denied = QuestionnaireExpansions.expand(QuestionnaireText.parse(no), view);
        assertEquals(2, QuestionnaireText.followUps(denied, denied.entry("asked").orElseThrow()).size(),
                "the question about the member, answered No, and the one about the other member");
    }

    // ── A Complex Concept that asserts a relation of its own, as its cause ─────

    /** The nid of the statement an entry's answer states under a name. */
    private long named(long block, String name) {
        return EntityService.get().nidForPublicId(QuestionnaireWrites.written(block, "asked", name, view).orElseThrow());
    }

    /** A statement of a block, by its nid. */
    private static SemanticEntity<SemanticEntityVersion> semantic(long block, long statement) {
        return EntityService.get().semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList().stream()
                .filter(semantic -> semantic.nid() == statement).findFirst().orElseThrow();
    }

    /** A statement's tree as the store has it, read as a statement. */
    private static AnfStatement.Root root(long block, long statement) {
        return AnfExpression.from((DiTreeEntity) standing(semantic(block, statement)).getLast().fieldValues().get(0)).root();
    }

    private static String least(ConceptFacade concept) {
        return concept.publicId().leastUuid().toString();
    }

    @Test
    void aQuestionAboutAComplexConceptThatAssertsItsCauseWritesTheConceptAndWhenAffirmedItsFocusDueToItsCause() {
        // a finding due to a cause: the cause is no precondition of the question, it is part of what the concept says.
        // A place stands in for the relation, which is a concept of the knowledge base and no statement association
        specify("concept: k:Caused[Finding of the trial due to its cause] @id=trial-caused\n"
                + "  expansion: focused k:Focus[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    prerequisite: k:Cause[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n"
                + "      association = k:DueTo[due to] @id=" + id(THERE) + "\n"
                + "      value = [1,1] " + SCALE + "\n");
        long caused = EntityService.get().nidForPublicId(LocalConcepts.identity("Finding of the trial due to its cause", view));
        long block = block("caused");
        String yes = about("Finding of the trial due to its cause", "Yes");
        assertEquals(List.of(), QuestionnaireText.statementProblems(QuestionnaireExpansions.expand(QuestionnaireText.parse(yes), view)));

        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, yes));

        // the answer is about the Complex Concept, and the entry's own statement says so
        AnfStatement.Root whole = root(block, statement(block, "asked").nid());
        assertEquals(caused, topic(whole));
        assertEquals(1, result(whole).lowerBound().orElseThrow().intValue());
        assertTrue(whole.associatedStatements().isEmpty(), "the relation is one of the finding, not of the concept that names both");
        // what the answer entails: the focus, and the cause with its fixed value
        long focusNid = named(block, least(KometConcept.STATEMENT_SUPPORTS));
        long causeNid = named(block, least(KometConcept.STATEMENT_AMENDS));
        AnfStatement.Root focus = root(block, focusNid);
        AnfStatement.Root cause = root(block, causeNid);
        assertEquals(KometConcept.STATEMENT_SUPPORTS.nid(), topic(focus));
        assertEquals(1, result(focus).lowerBound().orElseThrow().intValue());
        assertEquals(KometConcept.STATEMENT_AMENDS.nid(), topic(cause));
        assertEquals(1, result(cause).lowerBound().orElseThrow().intValue());
        // the statement about the focus has the statement about the cause as an associated statement, under the
        // relation the specification names
        assertEquals(1, focus.associatedStatements().size());
        AnfStatement.Attribute.AssociatedStatement dueTo = focus.associatedStatements().getFirst();
        assertEquals(causeNid, dueTo.statement().orElseThrow().nid());
        assertEquals(THERE.nid(), dueTo.associationType().orElseThrow().nid());
        assertTrue(cause.associatedStatements().isEmpty(), "the cause names no other statement");
        assertEquals(List.of(), AnfExpressionBuilder.wellFormedness(
                (DiTreeEntity) standing(semantic(block, focusNid)).getLast().fieldValues().get(0)));

        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, yes));
        commit(block);

        // No: a finding due to the cause is absent. That says neither that the finding is absent nor that the cause is
        String no = about("Finding of the trial due to its cause", "No");
        assertEquals("The questionnaire trial: 1 statement written, 2 statements retired in uncommitted versions; commit to keep them.",
                write(block, no));
        assertEquals(1, statements(block).stream().filter(statement -> topic(statement) == caused).count());
        assertEquals(0, result(root(block, statement(block, "asked").nid())).upperBound().orElseThrow().intValue());
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", least(KometConcept.STATEMENT_SUPPORTS), view));
        assertEquals(Optional.empty(), QuestionnaireWrites.written(block, "asked", least(KometConcept.STATEMENT_AMENDS), view));
        commit(block);

        // Yes again: the same three statements
        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, yes));
        assertEquals(focusNid, named(block, least(KometConcept.STATEMENT_SUPPORTS)), "the same statement");
        assertEquals(causeNid, root(block, focusNid).associatedStatements().getFirst().statement().orElseThrow().nid());
    }

    @Test
    void aQuestionAboutAnyOfSeveralFindingsOfOneCauseWritesTheWholeDueToTheCauseAndEachAffirmedMemberWithItsOwn() {
        String presence = "k:Presence[presence] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        String cause = "    prerequisite: k:Cause[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n"
                + "      association = k:DueTo[due to] @id=" + id(THERE) + "\n"
                + "      value = [1,1] " + presence + "\n";
        specify("concept: k:One[Finding one of the trial due to its cause] @id=trial-caused-one\n"
                + "  expansion: focused k:Focus[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n" + cause);
        specify("concept: k:Two[Finding two of the trial due to its cause] @id=trial-caused-two\n"
                + "  expansion: focused k:Focus[third] @id=" + id(KometConcept.STATEMENT_REPLICATES) + "\n" + cause);
        PublicId one = LocalConcepts.identity("Finding one of the trial due to its cause", view);
        PublicId two = LocalConcepts.identity("Finding two of the trial due to its cause", view);
        specify("concept: k:Any[Any finding of the trial due to its cause] @id=trial-caused-any\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or " + presence + " unsafe=retain\n"
                + "    member: k:One[Finding one of the trial due to its cause] @id="
                + one.asUuidList().stream().map(UUID::toString).collect(Collectors.joining(",")) + "\n"
                + "    member: k:Two[Finding two of the trial due to its cause] @id="
                + two.asUuidList().stream().map(UUID::toString).collect(Collectors.joining(",")) + "\n");
        long any = EntityService.get().nidForPublicId(LocalConcepts.identity("Any finding of the trial due to its cause", view));
        long block = block("caused any");

        // Yes: the whole is present and due to the cause every member has, which is present; each member is not determined
        String yes = about("Any finding of the trial due to its cause", "Yes").replace(SCALE, presence);
        Form read = QuestionnaireExpansions.expand(QuestionnaireText.parse(yes), view);
        assertEquals(List.of(), QuestionnaireText.statementProblems(read));
        assertEquals("The questionnaire trial: 4 statements written in uncommitted versions; commit to keep them.", write(block, yes));
        AnfStatement.Root whole = root(block, statement(block, "asked").nid());
        assertEquals(any, topic(whole));
        assertEquals(1, result(whole).lowerBound().orElseThrow().intValue());
        long wholeCause = named(block, least(KometConcept.STATEMENT_AMENDS));
        assertEquals(1, whole.associatedStatements().size());
        assertEquals(wholeCause, whole.associatedStatements().getFirst().statement().orElseThrow().nid());
        assertEquals(THERE.nid(), whole.associatedStatements().getFirst().associationType().orElseThrow().nid());
        assertEquals(1, result(root(block, wholeCause)).lowerBound().orElseThrow().intValue());
        List<QuestionnaireText.FollowUp> questions = QuestionnaireText.followUps(read, read.entry("asked").orElseThrow());
        assertEquals(List.of("Finding one of the trial due to its cause", "Finding two of the trial due to its cause"),
                questions.stream().map(QuestionnaireText.FollowUp::words).toList());
        String first = questions.getFirst().name();
        AnfStatement.Attribute.Measure unknown = result(root(block, named(block, first)));
        assertEquals(0, unknown.lowerBound().orElseThrow().intValue());
        assertEquals(1, unknown.upperBound().orElseThrow().intValue());
        assertEquals("The questionnaire trial: its statements already agree with its answers.", write(block, yes));
        commit(block);

        // Yes to the first member: that member is present, and so are its focus and, for it, the cause
        String known = QuestionnaireText.withFollowUp(yes, read.entry("asked").orElseThrow(), first, Optional.of(QuestionnaireText.Settled.YES));
        assertEquals("The questionnaire trial: 3 statements written in uncommitted versions; commit to keep them.", write(block, known));
        AnfStatement.Root member = root(block, named(block, first));
        assertEquals(EntityService.get().nidForPublicId(one), topic(member));
        assertEquals(1, result(member).lowerBound().orElseThrow().intValue());
        long focusNid = named(block, first + "/" + least(KometConcept.STATEMENT_SUPPORTS));
        long memberCause = named(block, first + "/" + least(KometConcept.STATEMENT_AMENDS));
        assertEquals(KometConcept.STATEMENT_SUPPORTS.nid(), topic(root(block, focusNid)));
        assertEquals(memberCause, root(block, focusNid).associatedStatements().getFirst().statement().orElseThrow().nid());
        assertEquals(THERE.nid(), root(block, focusNid).associatedStatements().getFirst().associationType().orElseThrow().nid());
        assertEquals(6, statements(block).size());
        commit(block);

        // No to the whole: no finding due to the cause. Only that is stated, and nothing of any member, focus or cause
        String no = about("Any finding of the trial due to its cause", "No").replace(SCALE, presence);
        assertEquals("The questionnaire trial: 1 statement written, 5 statements retired in uncommitted versions; commit to keep them.",
                write(block, no));
        assertEquals(1, statements(block).stream().filter(statement -> topic(statement) == any).count());
        assertEquals(0, result(root(block, statement(block, "asked").nid())).upperBound().orElseThrow().intValue());
        assertTrue(root(block, statement(block, "asked").nid()).associatedStatements().isEmpty(), "an absent whole is due to nothing");
        Form denied = QuestionnaireExpansions.expand(QuestionnaireText.parse(no), view);
        assertEquals(List.of(), QuestionnaireText.followUps(denied, denied.entry("asked").orElseThrow()));
    }
}
