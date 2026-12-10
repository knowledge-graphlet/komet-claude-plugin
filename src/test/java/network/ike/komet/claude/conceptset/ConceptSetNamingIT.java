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
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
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
import javafx.application.Platform;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.authoring.BlockConcepts;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The starter set's {@code Add concept set} and {@code Add concept set name} actions against the
 * starter set itself (IKE-Network/ike-issues#1445; ruled 2026-12-10): a set is made from its name
 * and its specification's tree, its concept a kind of Concept set and primitive, in one
 * unpublished change; a further name is a further description of that concept; and both are
 * refused, with nothing written, whenever the subject, the name or the tree is not what the
 * action takes.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetNamingIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("4d7b1e92-3c5a-5f18-9e60-2a8c4b6d0f37");

    private EditCoordinateRecord edit;
    private ViewCalculator view;
    private KometAction add;
    private KometAction name;

    @BeforeAll
    void startStore() {
        try {
            // A new concept is written on the JavaFX application thread, as every new concept is.
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // Started by another test class in this JVM.
        } catch (RuntimeException | Error noToolkit) {
            Assumptions.abort("no JavaFX toolkit here: " + noToolkit);
        }
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
        add = KometActions.expect(KometConcept.ADD_CONCEPT_SET);
        name = KometActions.expect(KometConcept.ADD_CONCEPT_SET_NAME);
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** {@code << concept}: a complete specification over one concept of the starter set. */
    private static DiTreeEntity descendantsOrSelfOf(ConceptFacade concept) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.concept(builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), concept);
        return builder.asDiTree();
    }

    private long set(String called) {
        return AddConceptSet.named(called, view).orElseThrow();
    }

    private SemanticEntityVersion head(long concept) {
        return ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
    }

    private List<String> names(long concept) {
        return ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(concept), view);
    }

    /** The stamp of the version of a concept that the view sees. */
    private long stampOf(long concept) {
        return view.latestNoCache(concept).get().stampNid();
    }

    /** How many concept set specifications the store has with a version left. */
    private static int specifications() {
        AtomicInteger count = new AtomicInteger();
        EntityService.get().forEachSemanticOfPattern(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(), semantic -> {
            if (!semantic.versions().isEmpty()) {
                count.incrementAndGet();
            }
        });
        return count.get();
    }

    private static void assertRefused(KometActionResult result) {
        assertEquals(KometConcept.ACTION_REFUSED.nid(), result.outcome().nid(), result.message());
        assertTrue(result.writtenVersion().isEmpty(), result.message());
        assertFalse(result.message().matches(".*-?\\d{6,}.*"), "a refusal names no nid: " + result.message());
    }

    @Test
    void thePluginImplementsBothActions() {
        assertInstanceOf(AddConceptSet.class, add);
        assertInstanceOf(AddConceptSetName.class, name);
    }

    @Test
    void aSetIsMadeFromItsNameAsOneUnpublishedChange() {
        String called = "Keys of a specification's properties (naming test)";
        DiTreeEntity tree = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertTrue(AddConceptSet.named(called, view).isEmpty(), "no concept is called that yet");

        KometActionInput input = AddConceptSet.input("  " + called + " ", tree);
        KometActionResult made = add.perform(input, view, edit);

        assertTrue(made.completed(), made.message());
        assertEquals(input.id(), made.input(), "the result refers to its input");
        long concept = set(called);
        assertTrue(PublicId.equals(LocalConcepts.identity(called, view), PrimitiveData.publicId(concept)),
                "the concept is the one the name names");
        assertTrue(EntityHandle.get(concept).expectEntity().uncommitted(), "the concept is not published");
        assertEquals(List.of(called), names(concept), "its fully qualified name and its regular name are the name given");

        // A kind of Concept set, and primitive: one necessary set with one is-a, and nothing sufficient.
        assertTrue(ConceptSetSpecificationWrites.isConceptSet(concept, view));
        DiTreeEntity stated = view.getAxiomTreeForEntity(concept, PremiseType.STATED).get();
        List<Long> meanings = stated.vertexMap().castToList().stream().map(EntityVertex::getMeaningNid).toList();
        assertEquals(4, meanings.size(), "the definition's root, a necessary set, its And and the one is-a");
        assertTrue(meanings.contains(KernelConcept.NECESSARY_SET.nid()));
        assertFalse(meanings.contains(KernelConcept.SUFFICIENT_SET.nid()), "nothing is sufficient for being in the set");

        // The specification is on the concept, in the concept's change.
        SemanticEntityVersion head = head(concept);
        assertTrue(head.uncommitted());
        assertEquals(tree, ConceptSetSpecificationWrites.treeOf(head));
        assertEquals(edit.getAuthorNidForChanges(), head.stamp().authorNid());
        assertEquals(made.writtenVersion().orElseThrow().nid(), head.stampNid(), "the result names the specification's version");
        assertEquals(stampOf(concept), head.stampNid(), "the concept and its specification are one change");
        assertTrue(made.message().contains(PrimitiveData.publicId(concept).idString()), made.message());
        assertTrue(ConceptSetSpecificationWrites.sets(view).contains(concept), "the set is among the sets the view sees");
        assertEquals(List.of(concept), ConceptSetSpecificationWrites.setsNamed(called.toUpperCase(), view),
                "and is found by its name, whatever the case");

        // The set has a specification now, so it is edited and never made again.
        KometActionResult again = add.perform(AddConceptSet.input(called, descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE)),
                view, edit);
        assertRefused(again);
        assertTrue(again.message().contains("already names a concept set"), again.message());

        // An edit joins the change that made the set.
        DiTreeEntity second = descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE);
        KometActionResult edited = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                .perform(EditConceptSetSpecification.input(head.nid(), second), view, edit);
        assertTrue(edited.completed(), edited.message());
        assertEquals(stampOf(concept), head(concept).stampNid(), "the edit is in the change that made the set");
        assertEquals(second, ConceptSetSpecificationWrites.treeOf(head(concept)));

        // One discard leaves neither the concept nor its specification.
        Transaction.forVersion(head(concept)).orElseThrow().cancel();
        assertTrue(AddConceptSet.named(called, view).isEmpty(), "the concept went with the change");
        assertTrue(ConceptSetSpecificationWrites.specificationOf(concept, view).isEmpty());
        assertFalse(ConceptSetSpecificationWrites.sets(view).contains(concept));

        // The set is made again under the same name and identity, and one commit publishes both.
        KometActionResult remade = add.perform(AddConceptSet.input(called, tree), view, edit);
        assertTrue(remade.completed(), remade.message());
        assertEquals(concept, set(called), "the name names the same concept");
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        assertFalse(EntityHandle.get(concept).expectEntity().uncommitted(), "the concept is published");
        assertFalse(head(concept).uncommitted(), "and its specification with it");
        assertEquals(tree, ConceptSetSpecificationWrites.treeOf(head(concept)));
    }

    @Test
    void whatIsNotASetToMakeIsRefusedWithNothingWritten() {
        DiTreeEntity tree = descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        int before = specifications();

        // A tree whose root is not a specification's root.
        DiTreeEntity.Builder notOurs = DiTreeEntity.builder();
        EntityVertex root = EntityVertex.make(UUID.randomUUID(), KernelConcept.DEFINITION_ROOT.nid());
        notOurs.addVertex(root);
        notOurs.setRoot(root);
        DiTreeEntity notASpecification = notOurs.build();

        // A concept that is there under the name, and is not a set.
        String taken = "A concept that is no set (naming test)";
        PublicId other = LocalConcepts.identity(taken, view);
        new BlockConcepts("A concept that is no set", view, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()))
                .concept(other, taken, List.of(), BlockConcepts.primitiveBelow(IkeConcept.HISTORY_PROFILE_VALUE));
        assertTrue(AddConceptSet.named(taken, view).isPresent(), "the name is a concept's");

        List<KometActionResult> refusals = List.of(
                add.perform(AddConceptSet.input("   ", tree), view, edit),
                add.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET,
                        IkeConcept.CONCEPT_SET, Lists.immutable.of(tree)), view, edit),
                add.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET,
                        IkeConcept.HISTORY_PROFILE_VALUE, Lists.immutable.of("Under another parent (naming test)", tree)),
                        view, edit),
                add.perform(AddConceptSet.input("Not a specification (naming test)", notASpecification), view, edit),
                add.perform(AddConceptSet.input(taken, tree), view, edit),
                add.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET_NAME,
                        IkeConcept.CONCEPT_SET, Lists.immutable.of("Another action's input (naming test)", tree)), view, edit));

        refusals.forEach(ConceptSetNamingIT::assertRefused);
        assertTrue(refusals.get(0).message().contains("takes two fields"), refusals.get(0).message());
        assertTrue(refusals.get(1).message().contains("takes two fields"), refusals.get(1).message());
        assertTrue(refusals.get(2).message().contains("The subject is not Concept set"), refusals.get(2).message());
        assertTrue(refusals.get(3).message().contains("not a well-formed concept set specification"),
                refusals.get(3).message());
        assertTrue(refusals.get(4).message().contains("is the fully qualified name of a concept the knowledge base"
                + " has already"), refusals.get(4).message());
        assertTrue(refusals.get(4).message().contains("add a concept set specification to it"),
                refusals.get(4).message());
        assertEquals(before, specifications(), "no refused run wrote a specification");
        assertTrue(AddConceptSet.named("Under another parent (naming test)", view).isEmpty(), "nor a concept");
        assertTrue(AddConceptSet.named("Not a specification (naming test)", view).isEmpty());
        assertFalse(ConceptSetSpecificationWrites.namesASet(PrimitiveData.nid(other), view),
                "the concept whose name was asked for is as it was");
    }

    @Test
    void aFurtherNameIsAFurtherDescriptionAndPublishesWithASetThatIsNotYetPublished() {
        String called = "Reach of a history extension (naming test)";
        assertTrue(add.perform(AddConceptSet.input(called, descendantsOrSelfOf(IkeConcept.HISTORY_PROFILE_VALUE)), view, edit)
                .completed());
        long concept = set(called);

        KometActionResult named = name.perform(AddConceptSetName.input(concept, " History profiles (naming test) "), view, edit);

        assertTrue(named.completed(), named.message());
        assertEquals(List.of(called, "History profiles (naming test)"), names(concept), "the name it had stays");
        assertEquals(stampOf(concept), named.writtenVersion().orElseThrow().nid(),
                "the name is in the change that makes the set");
        assertEquals(List.of(concept), ConceptSetSpecificationWrites.setsNamed("history profiles (naming test)", view),
                "the set is found by its further name");

        // A name the set has is not added again, whatever its case; nor is no name.
        KometActionResult twice = name.perform(AddConceptSetName.input(concept, "HISTORY PROFILES (naming test)"), view, edit);
        assertRefused(twice);
        assertTrue(twice.message().contains("already has the name"), twice.message());
        assertRefused(name.perform(AddConceptSetName.input(concept, called), view, edit));
        assertRefused(name.perform(AddConceptSetName.input(concept, "  "), view, edit));
        assertEquals(2, names(concept).size(), "no refused run added a name");

        // One commit publishes the set with both its names.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        assertFalse(EntityHandle.get(concept).expectEntity().uncommitted());
        assertEquals(List.of(called, "History profiles (naming test)"), names(concept));

        // A name added to a published set is a change of its own, and a discard takes only it back.
        KometActionResult later = name.perform(AddConceptSetName.input(concept, "Profiles of history (naming test)"), view, edit);
        assertTrue(later.completed(), later.message());
        assertEquals(3, names(concept).size());
        assertFalse(EntityHandle.get(concept).expectEntity().uncommitted(), "the set itself has no new version");
        assertEquals(Long.MAX_VALUE, EntityService.get().getStampFast(later.writtenVersion().orElseThrow().nid()).time(),
                "the name is not published");
        Transaction.forStamp(EntityService.get().getStampFast(later.writtenVersion().orElseThrow().nid()).publicId())
                .orElseThrow().cancel();
        assertEquals(List.of(called, "History profiles (naming test)"), names(concept));
        assertFalse(head(concept).uncommitted(), "the published set is as it was");
    }

    @Test
    void aNameIsAddedOnlyToAConceptThatNamesASet() {
        // A concept a source has for a set, given its specification where it is: it names a set
        // though it is no kind of Concept set, and takes a further name.
        EntityProxy.Concept sourced = EntityProxy.Concept.make("A source's own concept for a set",
                UuidT5Generator.get(NAMESPACE, "concept-set-naming:sourced"));
        StampedWriter writer = StampedWriter.open("A source's own concept for a set", State.ACTIVE,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        writer.concept(sourced.publicId());
        writer.commit();

        KometActionResult beforeItIsASet = name.perform(AddConceptSetName.input(sourced.nid(), "Too soon (naming test)"), view, edit);
        assertRefused(beforeItIsASet);
        assertTrue(beforeItIsASet.message().contains("names no set"), beforeItIsASet.message());

        assertTrue(KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION).perform(AddConceptSetSpecification
                .input(sourced.nid(), descendantsOrSelfOf(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY)), view, edit).completed());
        assertFalse(ConceptSetSpecificationWrites.isConceptSet(sourced.nid(), view));
        KometActionResult named = name.perform(AddConceptSetName.input(sourced.nid(), "Sourced set (naming test)"), view, edit);
        assertTrue(named.completed(), named.message());
        assertEquals(List.of("Sourced set (naming test)"), names(sourced.nid()));

        // Not a concept at all, and another action's input.
        assertRefused(name.perform(AddConceptSetName.input(head(sourced.nid()).nid(), "On a semantic (naming test)"), view, edit));
        assertRefused(name.perform(new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET,
                sourced, Lists.immutable.of("Another action's input (naming test)")), view, edit));
    }
}
