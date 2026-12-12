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

import dev.ikm.komet.actions.KometActionResult;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.framework.view.ObservableViewNoOverride;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import javafx.application.Platform;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.authoring.BlockConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.StampNames;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The assistant's tools for concept set specifications (IKE-Network/ike-issues#1445), called as
 * the model calls them, with the input a tool call carries, against the starter set in a
 * memory-only store: the assistant writes a specification as an uncommitted version under its own
 * author, through the actions a person writes through, and a person edits it once it is published.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationToolsIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("2f6b8d04-c3a1-5e97-b0d2-8a4c6e1f3b75");

    private ViewProperties viewProperties;
    /** What follows a count of members: the view they were counted under, by its STAMP. */
    private static final String UNDER_THIS_VIEW = " members under this view (Path: Development path"
            + " · Position on path: Latest · Modules: all · Allowed states: Active, Inactive)";

    private ViewCalculator view;
    private EditCoordinateRecord person;
    private Map<String, AnthropicTool> tools;

    @BeforeAll
    void setup() {
        try {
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
        assertTrue(new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute().getTotalCount() > 0);
        viewProperties = onFx(() -> new ObservableViewNoOverride(Coordinates.View.DefaultView()).makeOverridableViewProperties());
        view = viewProperties.calculator();
        person = EditCoordinateRecord.make(view.viewCoordinateRecord().getAuthorNidForChanges(),
                view.viewCoordinateRecord().getDefaultModuleNid(), view.viewCoordinateRecord().getDefaultPathNid());
        tools = new LinkedHashMap<>();
        new ConceptSetSpecificationTools(() -> viewProperties).tools().forEach(tool -> tools.put(tool.name(), tool));
    }

    @AfterAll
    void teardown() {
        PrimitiveData.stop();
    }

    @Test
    void theToolsAreTheThreeTheContractNames() {
        assertEquals(List.of("read_concept_set", "propose_concept_set_specification", "propose_concept_set_name"),
                List.copyOf(tools.keySet()));
    }

    @Test
    void aSetIsProposedByItsNameAndGivenAFurtherName() {
        String called = "Property keys proposed by name (tools test)";
        String properties = "<< " + ecl(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertEquals("No concept set is named “" + called + "” under this view.", call("read_concept_set", Map.of("name", called)));

        // No set has the name: the set is made, its concept and its specification in one change.
        String proposed = call("propose_concept_set_specification", Map.of("name", called, "ecl", properties));

        assertTrue(proposed.startsWith("Proposed a new concept set, "), proposed);
        assertTrue(proposed.contains("4" + UNDER_THIS_VIEW + ":"), proposed);
        String assistant = StampNames.name(view, IkeConcept.KOMET_ASSISTANT.nid());
        assertTrue(proposed.contains("It is pending under " + assistant), proposed);
        long concept = AddConceptSet.named(called, view).orElseThrow();
        assertTrue(ConceptSetSpecificationWrites.isConceptSet(concept, view), "the concept made is a kind of Concept set");
        SemanticEntityVersion head = ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
        assertTrue(head.uncommitted(), "nothing is committed by the tool");
        assertEquals(IkeConcept.KOMET_ASSISTANT.nid(), head.stamp().authorNid(), "the set is the assistant's proposal");
        assertEquals(view.latestNoCache(concept).get().stampNid(), head.stampNid(), "the concept and its specification are one change");

        // The set is read by its name, and the name now means the set: a second proposal edits it.
        String read = call("read_concept_set", Map.of("name", called.toLowerCase()));
        assertTrue(read.startsWith("Concept set specification of "), read);
        assertTrue(read.contains("Names: " + called), read);
        String values = "<< " + ecl(IkeConcept.HISTORY_PROFILE_VALUE);
        String again = call("propose_concept_set_specification", Map.of("name", called, "ecl", values));
        assertTrue(again.startsWith("Proposed for "), again);
        assertEquals(concept, AddConceptSet.named(called, view).orElseThrow(), "no second concept was made");
        assertEquals(1, ConceptSetSpecificationWrites.setsNamed(called, view).size());

        // A further name is a further description, in the change that makes the set.
        String named = call("propose_concept_set_name", Map.of("set", called, "name", "Keys by another name (tools test)"));
        assertTrue(named.startsWith("Proposed for "), named);
        assertEquals(List.of(called, "Keys by another name (tools test)"),
                ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(concept), view));
        assertTrue(call("read_concept_set", Map.of("name", "keys by another name (tools test)")).contains("Names: " + called),
                "the set is read by its further name");
        String twice = call("propose_concept_set_name", Map.of("set", called, "name", "Keys by another name (tools test)"));
        assertTrue(twice.startsWith("Not proposed: ") && twice.contains("already has the name"), twice);

        // The name of a concept that is no set makes no second concept; passed as the concept, it is given
        // the specification, since any concept may have one.
        String taken = "A concept that is no set (tools test)";
        new BlockConcepts("A concept that is no set", view, ConceptFacade.make(person.getAuthorNidForChanges()),
                ConceptFacade.make(person.getDefaultModuleNid()), ConceptFacade.make(person.getDefaultPathNid()))
                .concept(LocalConcepts.identity(taken, view), taken, List.of(),
                        BlockConcepts.primitiveBelow(IkeConcept.HISTORY_PROFILE_VALUE));
        long noSet = AddConceptSet.named(taken, view).orElseThrow();
        String byName = call("propose_concept_set_specification", Map.of("name", taken, "ecl", properties));
        assertTrue(byName.startsWith("Not proposed: ") && byName.contains("add a concept set specification to it"), byName);
        assertTrue(byName.contains("pass it as 'concept' in place of 'name'"), byName);
        assertTrue(ConceptSetSpecificationWrites.specificationOf(noSet, view).isEmpty(), "nothing was written by name");
        String byConcept = call("propose_concept_set_specification",
                Map.of("concept", id(EntityProxy.Concept.make(noSet)), "ecl", properties));
        assertTrue(byConcept.startsWith("Proposed for "), byConcept);
        assertTrue(ConceptSetSpecificationWrites.specificationOf(noSet, view).isPresent());
        assertTrue(!ConceptSetSpecificationWrites.isConceptSet(noSet, view), "its definition is as it was");

        // One of 'name' and 'concept', and a set to name.
        assertTrue(call("propose_concept_set_specification", Map.of("ecl", properties)).startsWith("Error:"), "neither");
        assertTrue(call("propose_concept_set_specification", Map.of("name", called, "concept", id(EntityProxy.Concept.make(concept)),
                "ecl", properties)).startsWith("Error:"), "both");
        assertTrue(call("propose_concept_set_name", Map.of("set", "No such set (tools test)", "name", "Anything")).startsWith("Error:"));
    }

    @Test
    void theAssistantWritesUnderItsOwnAuthorAndAPersonEditsWhatIsPublished() {
        EntityFacade concept = namedSet("written by the assistant");
        String properties = "<< " + ecl(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);

        String proposed = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", properties));

        assertTrue(proposed.startsWith("Proposed for "), proposed);
        assertTrue(proposed.contains("ECL: << uuid#"), proposed);
        assertTrue(proposed.contains("4" + UNDER_THIS_VIEW + ":"), proposed);
        String assistant = StampNames.name(view, IkeConcept.KOMET_ASSISTANT.nid());
        assertTrue(proposed.contains("It is pending under " + assistant), proposed);
        SemanticEntityVersion head = head(concept);
        assertTrue(head.uncommitted(), "nothing is committed by the tool");
        assertEquals(IkeConcept.KOMET_ASSISTANT.nid(), head.stamp().authorNid(), "the version is the assistant's own");
        assertEquals(person.getDefaultModuleNid(), head.stamp().moduleNid());
        assertEquals(person.getDefaultPathNid(), head.stamp().pathNid());

        String read = call("read_concept_set", Map.of("concept", id(concept)));
        assertTrue(read.contains("a version written by " + assistant + " is waiting to be published"), read);
        assertTrue(read.contains("ECL: << uuid#") && read.contains("4" + UNDER_THIS_VIEW + ":"), read);
        assertEquals(4, read.lines().filter(line -> line.startsWith("- ")).count(), read);

        // The assistant's next text replaces its own waiting version: one change, not two.
        String values = "<< " + ecl(IkeConcept.HISTORY_PROFILE_VALUE);
        String again = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", values));
        assertTrue(again.startsWith("Proposed for "), again);
        assertEquals(1, EntityService.get().semanticsForComponentOfPattern(concept.nid(),
                        IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()).toList().getFirst().versions().stream()
                .filter(SemanticEntityVersion::uncommitted).count());
        assertTrue(call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", values))
                .startsWith("Nothing to propose for "), "the same text again writes nothing");

        // A person edits it, through the action the tool wrote through, once it is published.
        long specification = head(concept).nid();
        DiTreeEntity bothKinds = EclReader.read(properties + " OR " + values, new ViewEclConcepts(view));
        KometActionResult early = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                .perform(EditConceptSetSpecification.input(specification, bothKinds), view, person);
        assertEquals(KometConcept.ACTION_REFUSED.nid(), early.outcome().nid(), early.message());
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        KometActionResult edited = KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                .perform(EditConceptSetSpecification.input(specification, bothKinds), view, person);
        assertTrue(edited.completed(), edited.message());
        assertEquals(person.getAuthorNidForChanges(), head(concept).stamp().authorNid(), "the edit is the person's");
        String afterEdit = call("read_concept_set", Map.of("concept", id(concept)));
        assertTrue(afterEdit.contains("8" + UNDER_THIS_VIEW + ":"), afterEdit);

        // While the person's edit waits, the assistant's next proposal is refused, with the reason.
        String refused = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", properties));
        assertTrue(refused.startsWith("Not proposed: ") && refused.contains("is waiting to be published"), refused);
        assertEquals(person.getAuthorNidForChanges(), head(concept).stamp().authorNid(), "nothing was written over it");
    }

    @Test
    void textIsEvaluatedWithoutWritingAnything() {
        String read = call("read_concept_set", Map.of("ecl", "< " + ecl(IkeConcept.CONCEPT_SET_SPECIFICATION_MODEL),
                "limit", 3));

        assertTrue(read.startsWith("Nothing is written. 12" + UNDER_THIS_VIEW + ", the first 3 by name:"), read);
        assertEquals(3, read.lines().filter(line -> line.startsWith("- ")).count(), read);
    }

    @Test
    void aDiscardedProposalLeavesTheConceptWithNoSpecification() {
        EntityFacade concept = namedSet("proposed and discarded");
        String values = "<< " + ecl(IkeConcept.HISTORY_PROFILE_VALUE);
        String proposed = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", values));
        assertTrue(proposed.startsWith("Proposed for "), proposed);

        // The person discards it, as the Unpublished Changes tray does.
        Transaction.forVersion(head(concept)).orElseThrow().cancel();

        String read = call("read_concept_set", Map.of("concept", id(concept)));
        assertTrue(read.endsWith(" has no concept set specification under this view."), read);
        String again = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", values));
        assertTrue(again.startsWith("Proposed for "), again);
        assertTrue(head(concept).uncommitted());
        assertEquals(IkeConcept.KOMET_ASSISTANT.nid(), head(concept).stamp().authorNid());
    }

    @Test
    void whatTheToolsDoNotTakeIsAnErrorAndWritesNothing() {
        EntityFacade concept = namedSet("errors");
        String properties = "<< " + ecl(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);

        assertTrue(call("read_concept_set", Map.of()).startsWith("Error:"), "neither a concept nor text");
        assertTrue(call("read_concept_set", Map.of("concept", id(concept), "ecl", properties)).startsWith("Error:"),
                "both a concept and text");
        assertTrue(call("read_concept_set", Map.of("concept", id(concept))).contains("has no concept set specification"));
        assertTrue(call("propose_concept_set_specification", Map.of("concept", "00000000-0000-0000-0000-000000000000",
                "ecl", properties)).startsWith("Error:"), "an unknown concept");
        String leftOut = call("propose_concept_set_specification", Map.of("concept", id(concept),
                "ecl", properties + " {{ term = \"heart\" }}"));
        assertTrue(leftOut.startsWith("Error: the ECL text is not read:"), leftOut);
        String notEcl = call("propose_concept_set_specification", Map.of("concept", id(concept), "ecl", "all of them"));
        assertTrue(notEcl.startsWith("Error: the ECL text is not read:"), notEcl);
        assertTrue(ConceptSetSpecificationWrites.specificationOf(concept.nid(), view).isEmpty(), "no error wrote anything");
    }

    // ── fixtures and reads ──────────────────────────────────────────────

    /** A committed concept that names a set. */
    private EntityFacade namedSet(String name) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name,
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-tools:" + name));
        StampedWriter writer = StampedWriter.open("A concept that names a set: " + name, State.ACTIVE,
                ConceptFacade.make(person.getAuthorNidForChanges()), ConceptFacade.make(person.getDefaultModuleNid()),
                ConceptFacade.make(person.getDefaultPathNid()));
        writer.concept(concept.publicId());
        writer.commit();
        return concept;
    }

    private SemanticEntityVersion head(EntityFacade concept) {
        return ConceptSetSpecificationWrites.specificationOf(concept.nid(), view).orElseThrow();
    }

    private String call(String tool, Map<String, Object> input) {
        return tools.get(tool).execute(input);
    }

    private static String id(EntityFacade component) {
        return component.publicId().asUuidArray()[0].toString();
    }

    /** A concept as ECL text names it when it has no SNOMED identifier. */
    private static String ecl(EntityFacade concept) {
        return "uuid#" + id(concept);
    }

    private static <T> T onFx(Supplier<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(work.get());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        try {
            return result.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(e.getCause() == null ? e : e.getCause());
        }
    }
}
