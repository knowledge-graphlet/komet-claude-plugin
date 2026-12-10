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
package network.ike.komet.claude.conceptset;

import dev.ikm.komet.actions.KometAction;
import dev.ikm.komet.actions.KometActionInput;
import dev.ikm.komet.actions.KometActionResult;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.eclipse.collections.api.factory.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The starter set's {@code Add concept set specification} and {@code Edit concept set specification}
 * actions against the starter set itself (IKE-Network/ike-issues#1445): a specification is added to
 * the concept that names a set as a semantic of the Concept set specification pattern, edited as new
 * versions of that semantic, and refused, with nothing written, whenever the subject, the input or
 * the tree is not what the action takes.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationActionsIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("9a4e2c17-6b3d-5f80-a1c9-7e5d3b2f4a60");

    private EditCoordinateRecord edit;
    private EditCoordinateRecord assistant;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        assistant = EditCoordinateRecord.make(IkeConcept.KOMET_ASSISTANT.nid(), edit.getDefaultModuleNid(),
                edit.getDefaultPathNid());
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** A committed concept that names a set. */
    private long namedSet(String name) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name,
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-actions:" + name));
        StampedWriter writer = StampedWriter.open("A concept that names a set: " + name, State.ACTIVE,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        writer.concept(concept.publicId());
        writer.commit();
        return concept.nid();
    }

    /** {@code << concept}: a complete specification over one concept of the starter set. */
    private static DiTreeEntity descendantsOrSelfOf(ConceptFacade concept) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.concept(builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), concept);
        return builder.asDiTree();
    }

    /** The specifications of the Concept set specification pattern that reference a concept. */
    private static List<SemanticEntity<SemanticEntityVersion>> specificationsOf(long concept) {
        return EntityService.get()
                .semanticsForComponentOfPattern(concept, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()).toList();
    }

    private SemanticEntityVersion head(long concept) {
        return ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
    }

    private static long uncommittedVersions(SemanticEntity<SemanticEntityVersion> semantic) {
        return semantic.versions().stream().filter(SemanticEntityVersion::uncommitted).count();
    }

    private static void assertRefused(KometActionResult result) {
        assertEquals(KometConcept.ACTION_REFUSED.nid(), result.outcome().nid(), result.message());
        assertTrue(result.writtenVersion().isEmpty(), result.message());
        assertFalse(result.message().matches(".*-?\\d{6,}.*"), "a refusal names no nid: " + result.message());
    }

    @Test
    void thePluginImplementsBothActions() {
        assertInstanceOf(AddConceptSetSpecification.class, KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION));
        assertInstanceOf(EditConceptSetSpecification.class, KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION));
    }

    @Test
    void aSpecificationIsAddedToAConceptAndEditedAsOneUncommittedChange() {
        long concept = namedSet("added and edited");
        DiTreeEntity first = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);

        KometActionInput input = AddConceptSetSpecification.input(concept, first);
        KometActionResult added = KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION).perform(input, view, edit);

        assertTrue(added.completed(), added.message());
        assertEquals(input.id(), added.input(), "the result refers to its input");
        assertEquals(Long.MAX_VALUE, EntityService.get().getStampFast(added.writtenVersion().orElseThrow().nid()).time(),
                "the specification is uncommitted");
        List<SemanticEntity<SemanticEntityVersion>> specifications = specificationsOf(concept);
        assertEquals(1, specifications.size(), "the specification references the concept that names the set");
        SemanticEntity<SemanticEntityVersion> specification = specifications.getFirst();
        assertTrue(added.message().contains(specification.publicId().idString()), "the message names the specification");
        assertEquals(first, ConceptSetSpecificationWrites.treeOf(head(concept)));
        assertEquals(edit.getAuthorNidForChanges(), head(concept).stamp().authorNid());

        KometAction editAction = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION);
        DiTreeEntity second = descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE);
        KometActionResult edited = editAction.perform(EditConceptSetSpecification.input(specification.nid(), second), view, edit);

        assertTrue(edited.completed(), edited.message());
        SemanticEntity<SemanticEntityVersion> after = specificationsOf(concept).getFirst();
        assertEquals(1, uncommittedVersions(after), "the edit replaced the pending version rather than stacking on it");
        assertEquals(second, ConceptSetSpecificationWrites.treeOf(head(concept)));
        assertEquals(added.writtenVersion().orElseThrow().nid(), edited.writtenVersion().orElseThrow().nid(),
                "the edit joined the pending change");

        KometActionResult same = editAction.perform(EditConceptSetSpecification.input(specification.nid(), second), view, edit);
        assertTrue(same.completed() && same.writtenVersion().isEmpty(), "an unchanged tree writes nothing: " + same);

        Transaction.forVersion(head(concept)).orElseThrow().commit();
        assertFalse(head(concept).uncommitted(), "the one change is published by one commit");
        assertEquals(second, ConceptSetSpecificationWrites.treeOf(head(concept)));
    }

    @Test
    void aConceptHasOneSpecification() {
        long concept = namedSet("one specification");
        KometAction add = KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION);
        DiTreeEntity tree = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertTrue(add.perform(AddConceptSetSpecification.input(concept, tree), view, edit).completed());

        KometActionResult whilePending = add.perform(AddConceptSetSpecification.input(concept,
                descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE)), view, edit);
        assertRefused(whilePending);
        assertTrue(whilePending.message().contains("already has a concept set specification"), whilePending.message());

        Transaction.forVersion(head(concept)).orElseThrow().commit();
        assertRefused(add.perform(AddConceptSetSpecification.input(concept,
                descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE)), view, edit));
        assertEquals(1, specificationsOf(concept).size(), "no refused run added a second specification");
        assertEquals(tree, ConceptSetSpecificationWrites.treeOf(head(concept)));
    }

    @Test
    void aSpecificationThatWasDiscardedIsAddedAgain() {
        long concept = namedSet("discarded and added again");
        KometAction add = KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION);
        DiTreeEntity first = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertTrue(add.perform(AddConceptSetSpecification.input(concept, first), view, assistant).completed());
        long specification = head(concept).nid();

        // Discarded, as the Unpublished Changes tray discards it: the version is withdrawn, and the
        // specification has no version left.
        Transaction.forVersion(head(concept)).orElseThrow().cancel();
        assertTrue(ConceptSetSpecificationWrites.specificationOf(concept, view).isEmpty(),
                "the concept has no specification again");
        assertRefused(KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                .perform(EditConceptSetSpecification.input(specification, first), view, edit));

        DiTreeEntity second = descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE);
        KometActionResult again = add.perform(AddConceptSetSpecification.input(concept, second), view, edit);
        assertTrue(again.completed(), again.message());
        assertEquals(specification, head(concept).nid(), "the same specification, with a new first version");
        assertEquals(second, ConceptSetSpecificationWrites.treeOf(head(concept)));
        assertEquals(edit.getAuthorNidForChanges(), head(concept).stamp().authorNid());
        assertEquals(1, specificationsOf(concept).size());
    }

    @Test
    void aSpecificationUnderConstructionIsWrittenAndTheMessageSaysWhatItStillNeeds() {
        long concept = namedSet("under construction");
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OF);

        KometActionResult added = KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION)
                .perform(AddConceptSetSpecification.input(concept, builder.asDiTree()), view, edit);

        assertTrue(added.completed(), added.message());
        assertTrue(added.message().contains("It still needs: the operand of Descendant of"), added.message());
    }

    @Test
    void whatTheAssistantWroteIsPublishedBeforeAPersonEditsIt() {
        long concept = namedSet("the assistant then a person");
        DiTreeEntity proposed = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertTrue(KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION)
                .perform(AddConceptSetSpecification.input(concept, proposed), view, assistant).completed());
        long specification = head(concept).nid();
        assertTrue(head(concept).uncommitted());
        assertEquals(IkeConcept.KOMET_ASSISTANT.nid(), head(concept).stamp().authorNid(),
                "the assistant's version is under its own author");
        DiTreeEntity changed = descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE);
        KometAction editAction = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION);

        KometActionResult refused = editAction.perform(EditConceptSetSpecification.input(specification, changed), view, edit);

        assertRefused(refused);
        assertTrue(refused.message().contains("is waiting to be published"), refused.message());
        assertEquals(proposed, ConceptSetSpecificationWrites.treeOf(head(concept)), "nothing was written over the pending edit");
        assertEquals(refused.message(), ConceptSetSpecificationWrites.waitingOn(head(concept),
                edit.getAuthorNidForChanges(), view).orElseThrow(), "an editor gives the same reason before the person tries");

        // The person publishes what the assistant wrote, and then edits it as their own.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        assertTrue(ConceptSetSpecificationWrites.waitingOn(head(concept), edit.getAuthorNidForChanges(), view).isEmpty());
        KometActionResult edited = editAction.perform(EditConceptSetSpecification.input(specification, changed), view, edit);

        assertTrue(edited.completed(), edited.message());
        SemanticEntityVersion head = head(concept);
        assertTrue(head.uncommitted(), "the person's edit waits to be published in its turn");
        assertEquals(edit.getAuthorNidForChanges(), head.stamp().authorNid(), "the edit is the person's");
        assertEquals(changed, ConceptSetSpecificationWrites.treeOf(head));
        assertEquals(1, specificationsOf(concept).getFirst().versions().stream()
                .filter(version -> !version.uncommitted()
                        && version.stamp().authorNid() == IkeConcept.KOMET_ASSISTANT.nid()).count(),
                "the published version stays the assistant's");
    }

    @Test
    void whatTheActionsDoNotTakeIsRefusedWithNothingWritten() {
        long concept = namedSet("refusals");
        long other = namedSet("refusals, with a specification");
        DiTreeEntity tree = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        KometAction add = KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION);
        KometAction editAction = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION);
        assertTrue(add.perform(AddConceptSetSpecification.input(other, tree), view, edit).completed());
        long specification = head(other).nid();

        // A tree whose root is not a specification's root.
        DiTreeEntity.Builder notOurs = DiTreeEntity.builder();
        EntityVertex root = EntityVertex.make(UUID.randomUUID(), KernelConcept.DEFINITION_ROOT.nid());
        notOurs.addVertex(root);
        notOurs.setRoot(root);
        DiTreeEntity notASpecification = notOurs.build();

        List<KometActionResult> refusals = List.of(
                add.perform(AddConceptSetSpecification.input(specification, tree), view, edit),
                add.perform(AddConceptSetSpecification.input(concept, notASpecification), view, edit),
                add.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET_SPECIFICATION,
                        EntityProxy.Concept.make(concept), Lists.immutable.of("Not a tree.")), view, edit),
                add.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.EDIT_CONCEPT_SET_SPECIFICATION,
                        EntityProxy.Concept.make(concept), Lists.immutable.of(tree)), view, edit),
                editAction.perform(EditConceptSetSpecification.input(concept, tree), view, edit),
                editAction.perform(EditConceptSetSpecification.input(specification, notASpecification), view, edit));

        refusals.forEach(ConceptSetSpecificationActionsIT::assertRefused);
        assertTrue(refusals.get(0).message().contains("not a concept"), refusals.get(0).message());
        assertTrue(refusals.get(1).message().contains("not a well-formed concept set specification"),
                refusals.get(1).message());
        assertTrue(refusals.get(4).message().contains("not a concept set specification"), refusals.get(4).message());
        assertEquals(List.of(), specificationsOf(concept), "no refused run added a specification");
        assertEquals(tree, ConceptSetSpecificationWrites.treeOf(head(other)), "no refused run edited one");
    }
}
