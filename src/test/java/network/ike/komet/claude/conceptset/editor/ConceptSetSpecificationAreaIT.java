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
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.komet.framework.controls.KonceptBadge;
import dev.ikm.komet.framework.controls.KonceptStatus;
import dev.ikm.komet.framework.settings.KometSettings;
import dev.ikm.komet.framework.settings.KonceptGlyphSettings;
import dev.ikm.komet.framework.view.ObservableViewNoOverride;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.controls.ControlSceneStylesheets;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.KometPreferencesImpl;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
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
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.util.Subscription;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.authoring.BlockConcepts;
import network.ike.komet.claude.conceptset.AddConceptSet;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationTools;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationWrites;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers.Member;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.text.EclConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclWriter;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationArea.Offer;
import network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationArea.OfferKind;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.StampNames;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The Concept Set Specification tool area on the starter set (IKE-Network/ike-issues#1445), as a
 * person uses it: with no concept named it writes nothing; once the person names the concept the
 * set belongs to, each change is written through the starter set's two actions as their own
 * unpublished version; what the assistant proposed is read-only, with whose edit it is, until
 * it is published or discarded; and the count of concepts follows the view of the card the area
 * is in when a person changes that view.
 *
 * <p>The area is rendered in a scene that is never shown, so no window opens.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationAreaIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("5c1e7a39-d2b4-5f06-8e9a-3b7c0d4f6a12");
    /** The line under the count for the view of the tests, as the STAMP coordinate menu names its parts, up to the states. */
    private static final String STAMP_OF_THE_VIEW =
            "Path: Development path · Position on path: Latest · Modules: all · Allowed states: ";

    private ViewProperties viewProperties;
    private ViewCalculator view;
    private EclConcepts concepts;
    private long person;
    private Map<String, AnthropicTool> assistant;
    private final List<KometPreferences> nodes = new ArrayList<>();

    @BeforeAll
    void start() throws Exception {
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
        viewProperties = onFx(() ->
                new ObservableViewNoOverride(Coordinates.View.DefaultView()).makeOverridableViewProperties());
        view = viewProperties.calculator();
        concepts = new ViewEclConcepts(view);
        person = view.viewCoordinateRecord().getAuthorNidForChanges();
        assistant = new LinkedHashMap<>();
        new ConceptSetSpecificationTools(() -> viewProperties).tools().forEach(tool -> assistant.put(tool.name(), tool));
    }

    @AfterAll
    void stop() {
        for (KometPreferences node : nodes) {
            try {
                node.removeNode();
            } catch (Exception neverWritten) {
                // a node never flushed has no folder to delete
            }
        }
        PrimitiveData.stop();
    }

    @Test
    void withNoConceptNamedTheAreaWritesNothing() throws Exception {
        ConceptSetSpecificationArea area = area();
        int before = specifications();

        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");

        assertEquals(text(read(properties())), shown(area));
        assertEquals(before, specifications(), "a place to try a specification writes nothing");
        assertEquals("", said(area));
    }

    @Test
    void onceTheConceptIsNamedEachChangeIsThePersonsOwnUnpublishedVersion() throws Exception {
        EntityFacade concept = namedSet("named by a person");
        ConceptSetSpecificationArea area = area();
        fx(() -> area.editor().replace(read(properties())));

        // Naming the concept gives it what is built here, through Add concept set specification.
        fx(() -> area.show(concept));

        SemanticEntityVersion added = head(concept);
        assertTrue(added.uncommitted(), "written, and not published");
        assertEquals(person, added.stamp().authorNid(), "under the person's own author");
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(added)));
        assertTrue(said(area).startsWith("Your changes to the specification of "), said(area));
        assertNull(readOnlyReason(area));

        // A change in the outline is written at once, through Edit concept set specification, into
        // the same unpublished change.
        DiTreeEntity both = read(properties() + " OR " + values());
        assertTrue(onFx(() -> area.editor().replace(both)));
        SemanticEntityVersion edited = head(concept);
        assertEquals(added.nid(), edited.nid(), "the same specification");
        assertEquals(text(both), text(ConceptSetSpecificationWrites.treeOf(edited)));
        assertEquals(1, versions(concept), "a run of changes is one unpublished version");
        assertTrue(edited.uncommitted());

        // Undo is a change as well.
        assertTrue(onFx(() -> area.editor().undo()));
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head(concept))));
        assertEquals(1, versions(concept));

        // Another area on the same concept shows what is stored, and writes nothing by showing it.
        ConceptSetSpecificationArea second = area();
        fx(() -> second.show(concept));
        assertEquals(text(read(properties())), shown(second));
        assertEquals(1, versions(concept));
        // Nothing was built in it, so there is nothing to undo: an Undo would empty the specification.
        assertFalse(onFx(() -> second.editor().canUndo()));
        assertFalse(onFx(() -> second.editor().undo()));
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head(concept))));

        // An area with something built in it shows what is stored as one edit: Undo brings back what
        // was built, as a change to the specification.
        ConceptSetSpecificationArea third = area();
        fx(() -> third.editor().replace(read(values())));
        fx(() -> third.show(concept));
        assertEquals(text(read(properties())), shown(third));
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head(concept))),
                "showing it wrote nothing");
        assertTrue(onFx(() -> third.editor().undo()));
        assertEquals(text(read(values())), text(ConceptSetSpecificationWrites.treeOf(head(concept))));
        assertEquals(1, versions(concept));
    }

    @Test
    void aSetIsNamedByTypingItsNameAndMadeWithWhatIsBuilt() throws Exception {
        String called = "Sets named in the tool: property keys";
        ConceptSetSpecificationArea area = area();
        int before = specifications();

        // A name no set goes by is a new set's, and nothing is written until something is built.
        assertEquals(List.of("New set “" + called + "”"), offered(area, called));
        fx(() -> area.name(" " + called + " "));
        assertTrue(said(area).contains("is a new set"), said(area));
        assertEquals(called, nameShown(area));
        assertTrue(AddConceptSet.named(called, view).isEmpty(), "naming wrote nothing");
        assertEquals(before, specifications());

        // The first thing built makes the set: its concept and its specification, in one change.
        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");
        long concept = AddConceptSet.named(called, view).orElseThrow();
        assertTrue(ConceptSetSpecificationWrites.isConceptSet(concept, view), "the concept made is a kind of Concept set");
        SemanticEntityVersion made = ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
        assertTrue(made.uncommitted(), "written, and not published");
        assertEquals(person, made.stamp().authorNid(), "under the person's own author");
        assertEquals(view.latestNoCache(concept).get().stampNid(), made.stampNid(), "the concept and its specification are one change");
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(made)));
        assertTrue(said(area).startsWith("Your changes to the specification of " + called), said(area));
        assertEquals(called, nameShown(area));
        assertEquals("", alsoNamed(area));

        // The set is offered by its name now, and no new set of that name; another area shows it.
        assertEquals(List.of(called, "New set “property KEYS”"), offered(area, "property KEYS"));
        assertEquals(List.of(called), offered(area, called.toUpperCase()));
        ConceptSetSpecificationArea second = area();
        fx(() -> second.name(called.toUpperCase()));
        assertEquals(text(read(properties())), shown(second));
        assertEquals(called, nameShown(second));
        assertEquals(1, versions(EntityProxy.Concept.make(concept)), "showing it wrote nothing");

        // A further name is a further description of the concept, in the change that makes the set.
        assertTrue(onFx(() -> area.addFurtherName(" Attribute keys ")), "the further name is added");
        assertEquals(List.of(called, "Attribute keys"), names(concept));
        assertEquals("Also named: Attribute keys", alsoNamed(area));
        assertFalse(onFx(() -> area.addFurtherName("attribute KEYS")), "a name the set has is not added again");
        assertTrue(said(area).contains("already has the name"), said(area));
        assertEquals(2, names(concept).size());
        // The set is found by its further name, and the offer says which name it was found by.
        ConceptSetSpecificationArea third = area();
        assertEquals(List.of(called + "  (Attribute keys)", "New set “attribute”"), offered(third, "attribute"));
        fx(() -> third.name("attribute keys"));
        assertEquals(text(read(properties())), shown(third));
        assertEquals(called, nameShown(third), "the field shows the set's own name");

        // The person discards the change: the concept goes with its specification, and the name is a
        // new set's again.
        Transaction.forVersion(ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow()).orElseThrow().cancel();
        await("the name is a new set's again", () -> saidNow(area).contains("It is made again")
                && area.editor().getValue().successors(area.editor().getValue().root()).isEmpty());
        assertTrue(AddConceptSet.named(called, view).isEmpty(), "the concept went with the change");
        assertEquals(called, nameShown(area), "the name stays");

        // Undo brings the tree back, and the set is made again under its name.
        assertTrue(onFx(() -> area.editor().undo()));
        assertEquals(concept, AddConceptSet.named(called, view).orElseThrow(), "the name names the same concept");
        SemanticEntityVersion own = ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
        assertTrue(own.uncommitted());
        assertEquals(person, own.stamp().authorNid());
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(own)));
        assertEquals(List.of(called), names(concept), "the further name went with the discarded change");
    }

    @Test
    void aNewNameTypedOverASetThatIsShownStartsEmpty() throws Exception {
        String first = "Sets named in the tool: the first of two";
        String second = "Sets named in the tool: the second of two";
        ConceptSetSpecificationArea area = area();
        fx(() -> area.name(first));
        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");
        EntityFacade firstSet = EntityProxy.Concept.make(AddConceptSet.named(first, view).orElseThrow());
        int before = specifications();

        // A second name: the outline starts empty, and the first set keeps its specification.
        fx(() -> area.name(second));

        assertTrue(said(area).contains("is a new set, and starts empty"), said(area));
        assertEquals(second, nameShown(area));
        assertTrue(onFx(() -> area.editor().getValue().successors(area.editor().getValue().root()).isEmpty()),
                "the tree of the first set is not the second's");
        assertEquals(before, specifications(), "naming wrote nothing");
        assertTrue(AddConceptSet.named(second, view).isEmpty(), "no concept either");
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head(firstSet))),
                "the first set is as it was");
        assertEquals(1, versions(firstSet));

        // What is built now is the second set's, and the first set is found again by its name.
        assertTrue(onFx(() -> area.editor().replace(read(values()))));
        EntityFacade secondSet = EntityProxy.Concept.make(AddConceptSet.named(second, view).orElseThrow());
        assertEquals(text(read(values())), text(ConceptSetSpecificationWrites.treeOf(head(secondSet))));
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head(firstSet))));
        fx(() -> area.name(first));
        assertEquals(text(read(properties())), shown(area));
        assertEquals(first, nameShown(area));
        assertEquals(text(read(values())), text(ConceptSetSpecificationWrites.treeOf(head(secondSet))),
                "showing the first wrote nothing to the second");
        assertEquals(1, versions(secondSet));
    }

    @Test
    void theKnowledgeBaseIsSearchedForConceptsAndAConceptDroppedOnTheRowNamesTheSet() throws Exception {
        long value = IkeConcept.HISTORY_PROFILE_VALUE.nid();
        ConceptSetSpecificationArea area = area();
        int before = specifications();

        // A concept of the starter set is found by the words of its name, under the sets and before
        // a new set; it names no set, so it is a concept to put a specification on.
        List<Offer> offers = onFx(() -> area.offersFor("history profile val"));
        assertTrue(offers.stream().anyMatch(offer -> offer.kind() == OfferKind.CONCEPT && offer.concept() == value),
                offers.toString());
        List<OfferKind> kinds = offers.stream().map(Offer::kind).toList();
        assertEquals(kinds.stream().sorted().toList(), kinds, "sets, then concepts, then a new set");
        assertEquals(OfferKind.NEW_SET, kinds.getLast(), "no concept goes by exactly what is typed");

        // A bracket typed is a word to the search, and not its syntax: a name typed up to an unclosed
        // bracket still finds the concept. Its whole fully qualified name is that concept, first, and
        // no new set is offered under it.
        String full = ComponentText.fullyQualifiedName(view, value);
        assertTrue(full.endsWith(")"), full);
        assertTrue(conceptsOffered(area, full.substring(0, full.length() - 1)).contains(value));
        assertEquals(value, conceptsOffered(area, full).getFirst());
        assertTrue(onFx(() -> area.offersFor(full)).stream().noneMatch(offer -> offer.kind() == OfferKind.NEW_SET));

        // A concept dropped on the row names the set by it; nothing is written until something is built.
        assertTrue(onFx(() -> area.drop(value)));
        assertEquals(ComponentText.name(view, value), nameShown(area));
        assertTrue(said(area).contains("is a concept the knowledge base has already"), said(area));

        // A description dropped, as one dragged from a search, is its concept.
        long assistant = IkeConcept.KOMET_ASSISTANT.nid();
        long description = view.languageCalculator().getDescriptionsForComponent(assistant).getFirst().nid();
        assertTrue(onFx(() -> area.drop(description)));
        assertEquals(ComponentText.name(view, assistant), nameShown(area));

        // What is neither a concept nor a semantic of one is not taken, and the set named stays.
        assertFalse(onFx(() -> area.drop(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid())));
        assertTrue(said(area).contains("what was dropped is not one"), said(area));
        assertEquals(ComponentText.name(view, assistant), nameShown(area));
        assertEquals(before, specifications(), "nothing was written");
    }

    @Test
    void theNameOfAConceptThatIsNoSetIsThatConceptAndNoNameWritesNothing() throws Exception {
        // A concept that is there under the name, and was not made to name a set.
        String taken = "A concept that is no set (area test)";
        long concept = conceptThatIsNoSet(taken);
        ConceptSetSpecificationArea area = area();
        int before = specifications();

        // It is offered as the concept it is, first among the concepts, and no new set of its name is.
        assertEquals(List.of(), offered(area, taken.toUpperCase()), "no set, and no new set");
        assertEquals(concept, conceptsOffered(area, taken.toUpperCase()).getFirst());

        // Its name is that concept: a specification may be put on any concept (ruled 2026-12-10).
        fx(() -> area.name(taken));

        assertTrue(said(area).contains("is a concept the knowledge base has already"), said(area));
        assertEquals(taken, nameShown(area));
        assertEquals(before, specifications(), "naming wrote nothing");
        assertFalse(onFx(() -> area.addFurtherName("A further name before it names a set (area test)")),
                "a concept that names no set yet is not given a further name");
        assertTrue(said(area).contains("names no set"), said(area));

        // What is built is written on it, and no second concept is made under its name.
        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");
        assertEquals(before + 1, specifications());
        assertEquals(concept, AddConceptSet.named(taken, view).orElseThrow(), "the same concept");
        SemanticEntityVersion head = ConceptSetSpecificationWrites.specificationOf(concept, view).orElseThrow();
        assertTrue(head.uncommitted(), "the specification is the person's own change, not yet published");
        assertEquals(text(read(properties())), text(ConceptSetSpecificationWrites.treeOf(head)));
        assertFalse(ConceptSetSpecificationWrites.isConceptSet(concept, view), "its definition is as it was");
        assertTrue(ConceptSetSpecificationWrites.namesASet(concept, view), "and it names a set now");
        assertTrue(said(area).contains("are waiting in Unpublished Changes"), said(area));

        // Now that it names a set it is found as one, and may be given a further name.
        assertEquals(List.of(taken), offered(area, taken));
        assertTrue(onFx(() -> area.addFurtherName("A further name once it names a set (area test)")), said(area));
        assertEquals(List.of(taken, "A further name once it names a set (area test)"), names(concept));

        // With something built before the name is typed, the concept is given it at once.
        String second = "A second concept that is no set (area test)";
        long other = conceptThatIsNoSet(second);
        ConceptSetSpecificationArea built = area();
        assertTrue(onFx(() -> built.editor().replace(read(values()))));
        int beforeNaming = specifications();
        fx(() -> built.name(second));
        assertEquals(beforeNaming + 1, specifications());
        assertEquals(text(read(values())),
                text(ConceptSetSpecificationWrites.treeOf(ConceptSetSpecificationWrites.specificationOf(other, view).orElseThrow())));

        // No name leaves the area a place to try a specification.
        int after = specifications();
        fx(() -> built.name("   "));
        assertEquals("", said(built));
        assertEquals("", nameShown(built));
        assertTrue(onFx(() -> built.editor().replace(read(properties()))));
        assertEquals(after, specifications());
        assertEquals(text(read(values())),
                text(ConceptSetSpecificationWrites.treeOf(ConceptSetSpecificationWrites.specificationOf(other, view).orElseThrow())),
                "what is tried with no name is not written to the concept that was named");
    }

    @Test
    void whatTheAssistantProposedIsReadOnlyUntilItIsPublishedAndThenThePersonEditsIt() throws Exception {
        EntityFacade concept = namedSet("proposed by the assistant");
        ConceptSetSpecificationArea area = area();
        fx(() -> area.show(concept));
        assertTrue(said(area).contains("has no concept set specification under this view"), said(area));

        // The assistant proposes while the area shows the concept: the area follows the store.
        String proposed = assistant.get("propose_concept_set_specification")
                .execute(Map.of("concept", id(concept), "ecl", properties()));
        assertTrue(proposed.startsWith("Proposed for "), proposed);
        await("the assistant's proposal is shown", () -> area.editor().getReadOnlyReason() != null);

        String reason = readOnlyReason(area);
        assertTrue(reason.contains(StampNames.name(view, IkeConcept.KOMET_ASSISTANT.nid()))
                && reason.contains("waiting to be published"), reason);
        assertEquals(text(read(properties())), shown(area));
        assertFalse(onFx(() -> area.editor().replace(read(values()))), "nothing is edited while it waits");
        assertEquals(IkeConcept.KOMET_ASSISTANT.nid(), head(concept).stamp().authorNid());
        assertEquals(1, versions(concept));

        // The person publishes it, as the Unpublished Changes tray does, and then edits it.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("the published specification is editable", () -> area.editor().getReadOnlyReason() == null);
        assertTrue(said(area).startsWith("The published specification of "), said(area));

        DiTreeEntity both = read(properties() + " OR " + values());
        assertTrue(onFx(() -> area.editor().replace(both)), "the person edits what is published");
        SemanticEntityVersion edited = head(concept);
        assertTrue(edited.uncommitted());
        assertEquals(person, edited.stamp().authorNid(), "the edit is the person's own version");
        assertEquals(text(both), text(ConceptSetSpecificationWrites.treeOf(edited)));
        assertEquals(2, versions(concept), "the assistant's published version and the person's unpublished one");
    }

    @Test
    void aDiscardedProposalLeavesTheOutlineEmptyAndUndoMakesItThePersonsOwn() throws Exception {
        EntityFacade concept = namedSet("proposed and discarded");
        ConceptSetSpecificationArea area = area();
        fx(() -> area.show(concept));
        String proposed = assistant.get("propose_concept_set_specification")
                .execute(Map.of("concept", id(concept), "ecl", values()));
        assertTrue(proposed.startsWith("Proposed for "), proposed);
        await("the assistant's proposal is shown", () -> area.editor().getReadOnlyReason() != null);

        // The person discards it, as the Unpublished Changes tray does.
        Transaction.forVersion(head(concept)).orElseThrow().cancel();
        assertTrue(ConceptSetSpecificationWrites.specificationOf(concept.nid(), view).isEmpty(),
                "discarded: the view sees no specification of the concept");
        try {
            await("the outline is empty again", () -> area.editor().getReadOnlyReason() == null
                    && area.editor().getValue().successors(area.editor().getValue().root()).isEmpty());
        } catch (AssertionError notEmptied) {
            fail(notEmptied.getMessage() + "; read-only reason: " + readOnlyReason(area) + "; the row says: "
                    + said(area) + "; vertices under the root: "
                    + onFx(() -> area.editor().getValue().successors(area.editor().getValue().root()).size()));
        }
        assertTrue(said(area).contains("has no concept set specification under this view"), said(area));

        // Undo brings the tree back, and it is then the person's own.
        assertTrue(onFx(() -> area.editor().undo()));
        SemanticEntityVersion own = head(concept);
        assertTrue(own.uncommitted());
        assertEquals(person, own.stamp().authorNid());
        assertEquals(text(read(values())), text(ConceptSetSpecificationWrites.treeOf(own)));
    }

    @Test
    void theCountAndTheStampSaidWithItFollowTheViewOfTheCardWhenItsStatusesChange() throws Exception {
        EntityFacade kept = written("kept under a view of active concepts", State.ACTIVE);
        EntityFacade retired = written("retired from a view of active concepts", State.INACTIVE);
        ConceptSetSpecificationArea area = area();
        String both = "(" + ecl(kept) + " OR " + ecl(retired) + ")";
        assertTrue(onFx(() -> area.editor().replace(read(both))), "the outline takes the specification");
        // The view of the tests allows retired versions, as a journal's view does until a person changes it.
        await("both concepts are counted", () -> counted(area).equals("2 members"));
        assertEquals(STAMP_OF_THE_VIEW + "Active, Inactive", countedUnder(area));
        try {
            // What Apply in a card's view options does: the statuses of the card's own view, and nothing else.
            fx(() -> viewProperties.nodeView().stampCoordinate().allowedStatesProperty().setValue(StateSet.ACTIVE));
            await("the count is under the view of active concepts", () -> counted(area).equals("1 member"));
            assertEquals(STAMP_OF_THE_VIEW + "Active", countedUnder(area),
                    "the line under the count names the statuses the members were counted under");
            // A view of retired concepts only: the other member, and a line that still reads by names,
            // though that view sees no description of its own status or path.
            fx(() -> viewProperties.nodeView().stampCoordinate().allowedStatesProperty().setValue(StateSet.INACTIVE));
            await("the count is under the view of retired concepts",
                    () -> counted(area).equals("1 member") && stampShown(area).endsWith(" · Allowed states: Inactive"));
            assertEquals(STAMP_OF_THE_VIEW + "Inactive", countedUnder(area));
            assertEquals(text(read(both)), shown(area), "the outline keeps the specification");
        } finally {
            fx(() -> viewProperties.nodeView().stampCoordinate().allowedStatesProperty()
                    .setValue(StateSet.ACTIVE_AND_INACTIVE));
        }
        await("the count is under the view that allows retired concepts again",
                () -> counted(area).equals("2 members"));
        assertEquals(STAMP_OF_THE_VIEW + "Active, Inactive", countedUnder(area));
    }

    @Test
    void aCardOfRetiredConceptsOnlyStillReadsTheSetItsSpecificationAndTheNamesOfItsMembers() throws Exception {
        EntityFacade kept = described("kept beside a retired member", State.ACTIVE);
        EntityFacade retired = described("the retired member of a stored set", State.INACTIVE);
        EntityFacade concept = namedSet("a stored set with a retired member");
        ConceptSetSpecificationArea area = area();
        String both = "(" + ecl(kept) + " OR " + ecl(retired) + ")";
        fx(() -> area.editor().replace(read(both)));
        fx(() -> area.show(concept));
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("both members are counted", () -> counted(area).equals("2 members"));
        try {
            fx(() -> viewProperties.nodeView().stampCoordinate().allowedStatesProperty().setValue(StateSet.INACTIVE));
            await("the retired member alone is counted",
                    () -> counted(area).equals("1 member") && stampShown(area).endsWith(" · Allowed states: Inactive"));
            // The set's specification is an active semantic, which the card's view does not see: the
            // tool reads it with active versions allowed, and counts under the card's own view.
            assertEquals(text(read(both)), shown(area), "the outline keeps the stored specification");
            assertFalse(said(area).contains("has no concept set specification"), said(area));
            // The member's description was retired with it; the view sees it and not its pattern.
            fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
            await("the member is listed by its name",
                    () -> listed(area).equals(List.of("the retired member of a stored set")));
            // Its row is its badge, read with active versions allowed as its name is: struck through as retired.
            assertEquals(List.of(retired.nid()), onFx(() -> members(area).getShown().stream().map(Member::nid).toList()));
            KonceptBadge row = onFx(() -> rows(area).getFirst());
            assertTrue(onFx(row::isInactive), "the row shows the member is retired");
        } finally {
            fx(() -> viewProperties.nodeView().stampCoordinate().allowedStatesProperty()
                    .setValue(StateSet.ACTIVE_AND_INACTIVE));
        }
        await("both members are counted again", () -> counted(area).equals("2 members"));
    }

    @Test
    void aMemberIsListedAsItsConceptBadgeWhoseIdenticonFollowsTheIdenticonsSetting() throws Exception {
        ConceptSetSpecificationArea area = area();
        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");
        await("the members are counted", () -> counted(area).equals("4 members"));
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
        await("the members are listed", () -> listed(area).size() == 4);

        // A row is the member's badge: the mark of its definition status, its identicon, its name.
        List<KonceptBadge> rows = onFx(() -> rows(area));
        assertEquals(4, rows.size());
        long first = onFx(() -> members(area).getShown().getFirst().nid());
        assertEquals(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid(), first, "the rows are by name");
        KonceptStatus status = KonceptBadge.computeStatus(first, view, PremiseType.INFERRED);
        assertNotEquals(KonceptStatus.NONE, status);
        assertEquals(status, onFx(() -> rows.getFirst().getStatus()));
        assertFalse(onFx(() -> rows.getFirst().isInactive()));
        assertTrue(onFx(() -> rows(area).stream().allMatch(KonceptBadge::isShowIdenticon)),
                "with no settings in effect every mark is shown");

        // The identicon is the Identicons setting of Komet's settings, which its shortcut turns on and off.
        KometPreferences node = KometPreferencesImpl.getConfigurationRootPreferences()
                .node("concept-set-members-settings-" + UUID.randomUUID());
        nodes.add(node);
        KometSettings settings = KometSettings.backedBy(node);
        Subscription inEffect = onFx(() -> KonceptGlyphSettings.install(settings));
        try {
            assertFalse(settings.isShowSidePanelIdenticons(), "the setting is off until a person turns it on");
            assertTrue(onFx(() -> rows(area).stream().noneMatch(KonceptBadge::isShowIdenticon)));
            fx(() -> settings.setShowSidePanelIdenticons(true));
            assertTrue(onFx(() -> rows(area).stream().allMatch(KonceptBadge::isShowIdenticon)));
            fx(() -> settings.setShowSidePanelIdenticons(false));
            assertTrue(onFx(() -> rows(area).stream().noneMatch(KonceptBadge::isShowIdenticon)));
            // The mark of the definition status is the Definition status setting, as on every badge.
            assertEquals(status, onFx(() -> rows(area).getFirst().getStatus()));
        } finally {
            fx(inEffect::unsubscribe);
        }
        assertTrue(onFx(() -> rows(area).stream().allMatch(KonceptBadge::isShowIdenticon)));
    }

    @Test
    void theSearchWithinTheMembersFindsAMemberByANameItsRowDoesNotShow() throws Exception {
        String name = "Quinquereme listed for the member search";
        String other = "Zygomorphic";
        long member = conceptOfTwoNames(name, other);
        ConceptSetSpecificationArea area = area();
        String specification = "(" + properties() + " OR " + ecl(EntityProxy.Concept.make(PrimitiveData.publicId(member))) + ")";
        assertTrue(onFx(() -> area.editor().replace(read(specification))), "the outline takes the specification");
        await("the members are counted", () -> counted(area).equals("5 members"));
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
        await("the members are listed", () -> listed(area).size() == 5);

        String shown = onFx(() -> members(area).getShown().stream().filter(row -> row.nid() == member)
                .map(Member::name).findFirst().orElseThrow());
        assertTrue(shown.equals(name) || shown.equals(other), shown);
        // Typed: the start of a word of the name the row does not show.
        String typed = shown.equals(name) ? "zygomor" : "quinquer";
        assertFalse(shown.toLowerCase(Locale.ROOT).contains(typed));
        TextField search = onFx(() -> (TextField) area.fxObject().lookup(".ec-member-search"));
        assertEquals("Search the members", onFx(search::getPromptText));
        fx(() -> search.setText(typed));
        await("the member the text index finds", () -> listed(area).equals(List.of(shown)));
        assertEquals("1 of 5 · A–Z", onFx(() -> ((Label) area.fxObject().lookup(".ec-member-summary")).getText()));

        // The index is asked for every word typed, the last as the start of a word, over the whole knowledge base.
        assertTrue(ConceptSetMemberSearch.found("Zygomorphic").concepts().contains(member));
        assertTrue(ConceptSetMemberSearch.found("zygo").concepts().contains(member));
        assertTrue(ConceptSetMemberSearch.found("listed quinquereme (sear").concepts().contains(member));
        assertFalse(ConceptSetMemberSearch.found("quinquereme zygomorphic").concepts().contains(member),
                "no one name of the member has both words");
        assertFalse(ConceptSetMemberSearch.found("zygomorphic").cut());
        assertTrue(ConceptSetMemberSearch.found("  ").concepts().isEmpty());
        // Asked for fewer descriptions than it has, it says its answer is cut short.
        ConceptSetMemberList.Found one = ConceptSetMemberSearch.found("path", 1);
        assertTrue(one.cut());
        assertEquals(1, one.concepts().size());
    }

    @Test
    void undoPutsBackAChipWhoseSearchIsOpenBeforeItTakesBackAChange() throws Exception {
        ConceptSetSpecificationArea area = area();
        Button undo = onFx(() -> area.fxObject().lookupAll(".button").stream()
                .filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> "Undo".equals(button.getText())).findFirst().orElseThrow());

        // A specification the outline was given, not one built in it: there is no change to undo.
        fx(() -> area.editor().setValue(read(properties())));
        String given = shown(area);
        await("Undo has nothing to take back", undo::isDisabled);

        // A click on the concept's chip opens a search in its place. The specification is as it was.
        fx(() -> {
            area.fxObject().applyCss();
            area.fxObject().layout();
            Node chip = area.editor().lookup(".component-item");
            clickStill(chip);
        });
        assertTrue(onFx(() -> area.editor().isChipSearchOpen()), "the click opens the chip's search");
        assertNull(onFx(() -> area.editor().lookup(".component-item")), "in place of the chip");
        assertNotNull(onFx(() -> area.editor().lookup(".ditree-chip-search .ditree-chip-search-keep")),
                "with the ✕ that puts the chip back");
        assertEquals(given, shown(area), "nothing of the specification has changed");

        // Undo is the way back a person reaches for: it is offered, and it puts the chip back.
        await("Undo is offered for the open search", () -> !undo.isDisabled());
        fx(undo::fire);
        assertFalse(onFx(() -> area.editor().isChipSearchOpen()));
        assertNotNull(onFx(() -> area.editor().lookup(".component-item")), "the chip is back");
        assertEquals(given, shown(area));
        await("Undo has nothing more to take back", undo::isDisabled);

        // With a change made in the outline, Undo closes the search first and leaves the change.
        assertTrue(onFx(() -> area.editor().replace(read(properties() + " OR " + values()))));
        String changed = shown(area);
        fx(() -> {
            area.fxObject().applyCss();
            area.fxObject().layout();
            Node chip = area.editor().lookup(".component-item");
            clickStill(chip);
        });
        assertTrue(onFx(() -> area.editor().isChipSearchOpen()));
        fx(undo::fire);
        assertFalse(onFx(() -> area.editor().isChipSearchOpen()));
        assertEquals(changed, shown(area), "the first Undo closed the search, and the change stands");
        fx(undo::fire);
        assertEquals(given, shown(area), "the second Undo takes the change back");
    }

    @Test
    void theMembersAreSavedAsAnEnumeratedSetAndASavedSetIsUpdatedByTheDifference() throws Exception {
        EntityFacade concept = described("Saved from the editor", State.ACTIVE);
        ConceptSetSpecificationArea area = area();
        fx(() -> area.editor().replace(read(properties())));
        fx(() -> area.show(concept));
        await("the members are counted", () -> counted(area).equals("4 members"));
        Button open = onFx(() -> (Button) area.fxObject().lookup(".ec-save-members"));
        assertEquals("Save members…", onFx(open::getText));
        assertTrue(onFx(open::isVisible), "a counted set offers to save its members");
        assertFalse(onFx(() -> savePanel(area).isVisible()));

        // The specification is still the person's unpublished change: nothing is saved from it.
        fx(open::fire);
        await("the panel says why nothing is saved", () -> saveSays(area).equals("The specification of Saved from the"
                + " editor has a change waiting in Unpublished Changes. Publish or discard it first: a saved set says"
                + " which published specification its members were worked out from."));
        assertTrue(onFx(() -> savePanel(area).isVisible() && open.isDisabled()));
        assertEquals("Saved from the editor", onFx(() -> saveTo(area).getItems().getFirst().name()),
                "the set being specified is the first set offered");
        assertEquals(concept.nid(), onFx(() -> saveTo(area).getValue().concept()), "and the one chosen");
        assertTrue(onFx(() -> saveButton(area).isDisabled()));
        fx(() -> saveCancel(area).fire());
        assertFalse(onFx(() -> savePanel(area).isVisible() || open.isDisabled()));
        assertFalse(PrimitiveData.get().hasPublicId(ConceptSetMemberSave.patternId(concept.publicId())),
                "nothing was written");

        // Published, its members are saved: the panel says what the save does, and Save does it.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("the members are counted", () -> counted(area).equals("4 members"));
        fx(open::fire);
        await("the panel says what is saved", () -> saveSays(area).equals("Saved from the editor has no enumerated"
                + " members yet. 4 members are saved."));
        assertFalse(onFx(() -> saveButton(area).isDisabled()));
        fx(() -> saveButton(area).fire());
        await("the members are saved", () -> saveSays(area).equals("Saved the members of Saved from the editor:"
                + " 4 members added. The change is waiting in Unpublished Changes, to publish or discard."));
        assertEquals("Close", onFx(() -> saveCancel(area).getText()));
        assertFalse(onFx(() -> saveButton(area).isVisible()));
        long pattern = PrimitiveData.nid(ConceptSetMemberSave.patternId(concept.publicId()));
        List<SemanticEntity<SemanticEntityVersion>> saved = memberships(pattern);
        assertEquals(4, saved.size(), "a membership on each member");
        assertTrue(saved.stream().allMatch(membership -> membership.versions().getLast().uncommitted()
                && membership.versions().getLast().stamp().authorNid() == person), "unpublished, and the person's own");
        long[] members = saved.stream().mapToLong(SemanticEntity::referencedComponentNid).sorted().toArray();
        assertTrue(Arrays.stream(members).anyMatch(member ->
                member == IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid()));
        fx(() -> saveCancel(area).fire());
        assertFalse(onFx(() -> savePanel(area).isVisible()));

        // Until that change is published or discarded, the set is not saved again.
        fx(open::fire);
        await("the panel says the set has a change waiting", () -> saveSays(area).equals("Saved from the editor has"
                + " changes to its enumerated members waiting in Unpublished Changes. Publish or discard them first."));
        fx(() -> saveCancel(area).fire());
        publishMembers(pattern);

        // Member of reads the saved members, with no specification worked out.
        ConceptSetSpecificationArea reader = area();
        assertTrue(onFx(() -> reader.editor().replace(read("^ " + ecl(concept)))), "the outline takes Member of");
        await("Member of counts the saved members", () -> counted(reader).equals("4 members"));

        // The specification changes and is published: a save writes the difference, and nothing else.
        assertTrue(onFx(() -> area.editor().replace(read(properties() + " OR " + values()))));
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("the members are counted again", () -> counted(area).matches("\\d+ members") && !counted(area).equals("4 members"));
        int now = Integer.parseInt(onFx(() -> counted(area)).replace(" members", ""));
        fx(open::fire);
        await("the panel says the difference", () -> saveSays(area).equals("Of the 4 members Saved from the editor has"
                + " now, 0 are retired and 4 stay; " + (now - 4) + " are added."));
        fx(() -> saveButton(area).fire());
        await("the difference is saved", () -> saveSays(area).startsWith("Saved the members of Saved from the editor: "
                + (now - 4) + " members added, 0 retired, 4 left as they were."));
        fx(() -> saveCancel(area).fire());
        assertEquals(now, memberships(pattern).size());
        assertEquals(4, memberships(pattern).stream().filter(membership -> membership.versions().size() == 1
                && !membership.versions().getLast().uncommitted()).count(), "the members that stay were not written again");
        publishMembers(pattern);
        // A count is worked out for a specification and a view, and is not worked out again when the
        // knowledge base changes under it: Member of is read again by an area that reads it new.
        ConceptSetSpecificationArea readerNow = area();
        assertTrue(onFx(() -> readerNow.editor().replace(read("^ " + ecl(concept)))));
        await("Member of counts the members now", () -> counted(readerNow).equals(now + " members"));

        // Another set offers this one to save to: an enumerated set of the knowledge base.
        EntityFacade other = described("Another set saved from the editor", State.ACTIVE);
        ConceptSetSpecificationArea second = area();
        fx(() -> second.editor().replace(read(properties())));
        fx(() -> second.show(other));
        Transaction.forVersion(head(other)).orElseThrow().commit();
        await("the members are counted", () -> counted(second).equals("4 members"));
        fx(() -> ((Button) second.fxObject().lookup(".ec-save-members")).fire());
        await("the sets are read", () -> saveSays(second).equals("Another set saved from the editor has no enumerated"
                + " members yet. 4 members are saved."));
        assertEquals("Another set saved from the editor", onFx(() -> saveTo(second).getItems().getFirst().name()));
        ConceptSetMemberSave.Target first = onFx(() -> saveTo(second).getItems().stream()
                .filter(target -> target.concept() == concept.nid()).findFirst().orElseThrow());
        assertEquals("Saved from the editor", first.name());
        // Chosen, the panel says what saving these members to that set would change.
        fx(() -> saveTo(second).setValue(first));
        await("the panel says the difference for the other set", () -> saveSays(second).equals("Of the " + now
                + " members Saved from the editor has now, " + (now - 4) + " are retired and 4 stay; 0 are added."));
        fx(() -> saveCancel(second).fire());
        assertEquals(now, memberships(pattern).stream().filter(membership ->
                !membership.versions().getLast().uncommitted()).count(), "looking wrote nothing");
    }

    @Test
    void aSpecificationOfNoNamedSetHasNowhereToSaveItsMembers() throws Exception {
        ConceptSetSpecificationArea area = area();
        assertTrue(onFx(() -> area.editor().replace(read(properties()))), "the outline takes the specification");
        await("the members are counted", () -> counted(area).equals("4 members"));

        fx(() -> ((Button) area.fxObject().lookup(".ec-save-members")).fire());

        await("the panel says the set is to be named first", () -> saveSays(area).equals("This specification is of no"
                + " named set yet, so there is nowhere to save its members. Name the set first."));
        assertTrue(onFx(() -> saveButton(area).isDisabled() && saveTo(area).getItems().isEmpty()));
        fx(() -> saveCancel(area).fire());
        assertFalse(onFx(() -> savePanel(area).isVisible()));
    }

    @Test
    void exportWritesTheMembersToAFileUnderLinesThatSayWhichSpecificationAndViewTheyCameFrom(@TempDir Path folder)
            throws Exception {
        EntityFacade concept = described("Exported from the editor", State.ACTIVE);
        ConceptSetSpecificationArea area = area();
        // Nothing is worked out yet: there is nothing to write, and no export is offered.
        assertFalse(onFx(() -> area.fxObject().lookup(".ec-export-members").isVisible()));
        assertFalse(onFx(() -> area.editor().exportMembers(folder.resolve("nothing.tsv"))));
        fx(() -> area.editor().replace(read(properties())));
        fx(() -> area.show(concept));
        await("the members are counted", () -> counted(area).equals("4 members"));
        Button export = onFx(() -> (Button) area.fxObject().lookup(".ec-export-members"));
        assertEquals("Export…", onFx(export::getText));
        assertTrue(onFx(export::isVisible), "a counted set offers to write its members to a file");
        assertEquals("", onFx(() -> exportSays(area)));
        assertEquals("Exported from the editor members.tsv", onFx(() -> area.editor().getMemberExporter().fileName()),
                "the file is offered under the name of the set");
        // The names are read once the members are listed; the file has them whether they are listed or not.
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
        await("the names of the members", () -> members(area).getShown().size() == 4);
        List<Member> byName = onFx(() -> List.copyOf(members(area).getShown()));
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
        assertEquals(List.of(), onFx(() -> listed(area)));

        // What Export… does once a person has said where the file goes.
        Path file = folder.resolve("members.tsv");
        assertTrue(onFx(() -> area.editor().exportMembers(file)));
        await("the export says what it wrote", () -> exportSays(area).startsWith("Wrote "));

        assertEquals("Wrote 4 members to members.tsv, in " + folder.toAbsolutePath() + ".", onFx(() -> exportSays(area)));
        assertFalse(onFx(export::isDisabled));
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals(12, lines.size(), String.join("\n", lines));
        assertTrue(lines.get(0).startsWith("# Members of a concept set, written by Komet on "), lines.get(0));
        assertEquals("# Set: Exported from the editor", lines.get(1));
        // The specification is still the person's unpublished change, and the file says so.
        String specification = ComponentText.publicIdKey(head(concept).publicId());
        assertEquals("# Specification: " + specification + ", a version not yet published", lines.get(2));
        assertEquals("# ECL text: " + onFx(() -> area.editor().getEclText()), lines.get(3));
        assertEquals("# View: " + countedUnder(area), lines.get(4));
        // when the members were counted, to the minute, in UTC as the first line writes a time
        assertTrue(lines.get(5).matches("# Counted at: \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC"), lines.get(5));
        assertEquals("# Members: 4", lines.get(6));
        assertEquals("Public identifier\tName\tStatus", lines.get(7));
        // A line a member, in the order of the list: its public identifier, the name its row shows, its status.
        for (int row = 0; row < 4; row++) {
            Member member = byName.get(row);
            assertEquals(ComponentText.publicIdKey(member.nid()).orElseThrow() + "\t" + member.name() + "\tActive",
                    lines.get(8 + row));
            assertFalse(lines.get(8 + row).contains(Long.toString(member.nid())), "a line names no nid");
        }

        // Published, the file says which version of the specification the members are of.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        Path again = folder.resolve("published.tsv");
        assertTrue(onFx(() -> area.editor().exportMembers(again)));
        await("the export says what it wrote", () -> exportSays(area).startsWith("Wrote 4 members to published.tsv"));
        List<String> published = Files.readAllLines(again, StandardCharsets.UTF_8);
        assertTrue(published.get(2).matches("# Specification: " + specification
                + ", the version of \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC"), published.get(2));
        assertEquals(lines.subList(3, 12), published.subList(3, 12));

        // What the export said was of these members: it goes when the specification is another.
        String wider = "(" + properties() + " OR " + values() + ")";
        int more = new ConceptSetSpecificationEvaluator(view).evaluate(read(wider)).size();
        assertTrue(more > 4, more + " members");
        assertTrue(onFx(() -> area.editor().replace(read(wider))));
        await("the members are counted again", () -> counted(area).equals(more + " members"));
        assertEquals("", onFx(() -> exportSays(area)));
    }

    @Test
    void theAdvancedSearchKeepsTheMembersThatItsClausesMatch() throws Exception {
        ConceptSetSpecificationEvaluator evaluator = new ConceptSetSpecificationEvaluator(view);
        int both = evaluator.evaluate(read("(" + properties() + " OR " + values() + ")")).size();
        int values = evaluator.evaluate(read(values())).size();
        assertTrue(values > 0 && values < both, values + " of " + both);
        ConceptSetSpecificationArea area = area();
        assertTrue(onFx(() -> area.editor().replace(read("(" + properties() + " OR " + values() + ")"))));
        await("the members are counted", () -> counted(area).equals(both + " members"));
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-show-selection")).fire());
        await("the members are listed", () -> listed(area).size() == both);
        List<String> all = onFx(() -> listed(area));
        String specification = shown(area);

        // The list starts on the simple search, with a switch to the advanced one.
        assertTrue(onFx(() -> area.fxObject().lookup(".ec-search-kind").isVisible()));
        assertTrue(onFx(() -> ((ToggleButton) area.fxObject().lookup(".ec-search-simple")).isSelected()));
        assertNull(onFx(() -> within(area)), "the editor of the advanced search is not made until it is asked for");

        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-search-advanced")).fire());

        // Advanced: clauses as the specification's own, in the field's place, worded for a search.
        await("the editor of the advanced search", () -> {
            rows(area);
            return within(area) != null && within(area).getSkin() != null && within(area).lookup(".ec-next") != null;
        });
        ConceptSetSpecificationControl within = onFx(() -> within(area));
        assertTrue(onFx(within::isSearchWithin));
        assertFalse(onFx(within::isTitleVisible), "a search has no title of its own");
        assertFalse(onFx(() -> area.fxObject().lookup(".ec-member-search").isVisible()));
        assertEquals("A member is listed when every clause matches it.",
                onFx(() -> ((Label) within.lookup(".ec-join-sentence")).getText()));
        assertEquals("Next: search for the concept of clause 1.", onFx(() -> ((Label) within.lookup(".ec-next")).getText()));
        assertEquals(all, onFx(() -> listed(area)), "with no clause yet, every member is listed");
        assertEquals("A–Z", onFx(() -> summary(area)));

        // A clause, built as a specification's is: the members it matches are kept.
        assertTrue(onFx(() -> within.replace(read(values()))), "the search takes the clause");
        await("the members the clause matches", () -> listed(area).size() == values);
        assertEquals(String.format("%,d of %,d · A–Z", values, both), onFx(() -> summary(area)));
        assertTrue(all.containsAll(onFx(() -> listed(area))));
        assertEquals("Next: add a clause, or the search is complete as it is.",
                onFx(() -> ((Label) within.lookup(".ec-next")).getText()));
        // The search is of the members only: the set and its count are as they were, and nothing is written.
        assertEquals(both + " members", onFx(() -> counted(area)));
        assertEquals(specification, shown(area));
        assertFalse(onFx(() -> within.lookup(".ec-export-members").isVisible()
                || within.lookup(".ec-show-selection").isVisible()), "a search has no count, list or export of its own");

        // Simple again: the clause no longer counts; Advanced again: it is as it was left.
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-search-simple")).fire());
        assertEquals(all, onFx(() -> listed(area)));
        assertTrue(onFx(() -> area.fxObject().lookup(".ec-member-search").isVisible()));
        fx(() -> ((ToggleButton) area.fxObject().lookup(".ec-search-advanced")).fire());
        await("the members the clause matches", () -> listed(area).size() == values);

        // The clause is applied to whatever the set's members are: a set of the values alone keeps all of them.
        assertTrue(onFx(() -> area.editor().replace(read(values()))));
        await("the members are counted again", () -> counted(area).equals(values + " members"));
        await("the members are listed again", () -> listed(area).size() == values);
        assertEquals("A–Z", onFx(() -> summary(area)));
        // And a set none of whose members the clause matches says so in place of the rows.
        assertTrue(onFx(() -> area.editor().replace(read(properties()))));
        await("no member matches", () -> counted(area).equals("4 members") && !memberMessage(area).isEmpty());
        assertEquals("No member matches the clauses.", onFx(() -> memberMessage(area)));
        assertEquals("0 of 4 · A–Z", onFx(() -> summary(area)));

        // Start again takes every clause out, and every member is listed.
        fx(() -> ((Button) area.fxObject().lookup(".ec-search-start-again")).fire());
        await("every member is listed", () -> members(area).getShown().size() == 4);
        assertEquals("A–Z", onFx(() -> summary(area)));
    }

    /** The editor of the advanced search within the members, or null before it is made; read on the application thread. */
    private static ConceptSetSpecificationControl within(ConceptSetSpecificationArea area) {
        return (ConceptSetSpecificationControl) members(area).lookup(".ec-search-within .concept-set-specification-control");
    }

    /**
     * The line the list of members says in place of its rows, empty when the rows are shown; read
     * on the application thread. The line is the list's own child: the editor of the advanced
     * search, inside the list, has a list of its own that is never shown.
     */
    private static String memberMessage(ConceptSetSpecificationArea area) {
        return members(area).getChildrenUnmodifiable().stream()
                .filter(child -> child.getStyleClass().contains("ec-member-message")).map(Label.class::cast)
                .filter(Label::isVisible).map(Label::getText).findFirst().orElse("");
    }

    /** What the list of members says beside its search; read on the application thread. */
    private static String summary(ConceptSetSpecificationArea area) {
        return ((Label) members(area).lookup(".ec-member-summary")).getText();
    }

    /** What the last export said, empty when nothing is said; read on the application thread. */
    private static String exportSays(ConceptSetSpecificationArea area) {
        Label says = (Label) area.fxObject().lookup(".ec-export-says");
        return says == null || !says.isVisible() || says.getText() == null ? "" : says.getText();
    }

    @Test
    void theCountSaysWhenItWasCountedAndThatAChangePublishedAfterItMayMakeItOutOfDate() throws Exception {
        EntityFacade concept = described("Counted at a time", State.ACTIVE);
        ConceptSetSpecificationArea area = area();
        fx(() -> area.editor().replace(read(properties())));
        fx(() -> area.show(concept));
        await("the members are counted", () -> counted(area).equals("4 members"));
        ConceptSetSpecificationResult first = onFx(() -> area.editor().getSelection());
        assertEquals("4 members · counted " + first.countedAtShown(), onFx(() -> countLine(area)),
                "the count says when it was counted, as the view's STAMP line writes a time");
        assertEquals("", onFx(() -> staleLine(area)), "nothing was published after the count");

        // Publishing the specification just counted changes nothing it counted: nothing is said of it.
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("the members are counted", () -> counted(area).equals("4 members"));
        settle();
        assertEquals("", onFx(() -> staleLine(area)), "the specification's own publishing is no later change");

        // A change the view sees, published after the count, may make it out of date: it is said, with when.
        EntityFacade later = described("Published after the count", State.ACTIVE);
        long published = EntityHandle.get(later.nid()).expectEntity().versions().getLast().stamp().time();
        await("the count may be out of date", () -> !staleLine(area).isEmpty());
        assertEquals("May be out of date: changes were published at " + ConceptSetSpecificationResult.shown(published)
                + ", after the count.", onFx(() -> staleLine(area)));
        assertEquals("4 members", onFx(() -> counted(area)), "the count stays as it was until it is asked for again");

        // Count again counts from the knowledge base as it is now, and the line goes.
        ConceptSetSpecificationResult before = onFx(() -> area.editor().getSelection());
        fx(() -> countAgain(area).fire());
        await("the members are counted again", () -> area.editor().getSelection() != null
                && area.editor().getSelection() != before);
        assertTrue(onFx(() -> area.editor().getSelection().countedAt()) >= published,
                "the new count is of the knowledge base after the change");
        assertEquals("", onFx(() -> staleLine(area)));
        assertEquals("4 members · counted " + onFx(() -> area.editor().getSelection().countedAtShown()),
                onFx(() -> countLine(area)));
    }

    @Test
    void theSavedMembersSayWhenTheyWereCountedAndWhetherAChangeWasPublishedAfter() throws Exception {
        EntityFacade concept = described("Saved at a time", State.ACTIVE);
        ConceptSetSpecificationArea area = area();
        fx(() -> area.editor().replace(read(properties())));
        fx(() -> area.show(concept));
        Transaction.forVersion(head(concept)).orElseThrow().commit();
        await("the members are counted", () -> counted(area).equals("4 members"));
        assertEquals("", onFx(() -> savedLine(area)), "a set with no saved members says nothing of them");

        Button open = onFx(() -> (Button) area.fxObject().lookup(".ec-save-members"));
        fx(open::fire);
        await("the panel says what is saved", () -> saveSays(area).equals("Saved at a time has no enumerated"
                + " members yet. 4 members are saved."));
        ConceptSetSpecificationResult savedFrom = onFx(() -> area.editor().getSelection());
        fx(() -> saveButton(area).fire());
        await("the members are saved", () -> saveSays(area).startsWith("Saved the members of Saved at a time:"));
        fx(() -> saveCancel(area).fire());
        long pattern = PrimitiveData.nid(ConceptSetMemberSave.patternId(concept.publicId()));
        assertEquals("", onFx(() -> savedLine(area)), "members waiting in Unpublished Changes are not saved yet");

        // Published, the saved members say when they were counted; their own publishing is no later change.
        publishMembers(pattern);
        await("the saved members are said", () -> !savedLine(area).isEmpty());
        assertEquals("Saved members: 4, counted " + savedFrom.countedAtShown()
                + ". Nothing this view sees was published after them.", onFx(() -> savedLine(area)));
        assertFalse(onFx(() -> savedOutOfDate(area)));
        settle();
        assertEquals("", onFx(() -> staleLine(area)), "saving the members counted is no change to them");

        // A change the view sees, published after, may make the saved members out of date, and the count too.
        EntityFacade later = described("Published after the save", State.ACTIVE);
        long published = EntityHandle.get(later.nid()).expectEntity().versions().getLast().stamp().time();
        await("the saved members may be out of date", () -> savedLine(area).endsWith("so they may be out of date."));
        assertEquals("Saved members: 4, counted " + savedFrom.countedAtShown() + ". Changes were published after"
                + " them (the newest " + ConceptSetSpecificationResult.shown(published) + "), so they may be out of date.",
                onFx(() -> savedLine(area)));
        assertTrue(onFx(() -> savedOutOfDate(area)), "and the line is marked as such");
        await("the count may be out of date too", () -> !staleLine(area).isEmpty());
    }

    /**
     * Lets what a commit sets going off the application thread come back to it, before a check
     * that nothing was said: there is nothing to wait for when nothing is to be shown.
     */
    private static void settle() throws Exception {
        for (int pass = 0; pass < 5; pass++) {
            Thread.sleep(100);
            fx(() -> { });
        }
    }

    /** The memberships of a set's pattern that have a version; none when the store has no such pattern. */
    private static List<SemanticEntity<SemanticEntityVersion>> memberships(long pattern) {
        try (Stream<SemanticEntity<SemanticEntityVersion>> semantics = EntityService.get().semanticsOfPattern(pattern)) {
            return semantics.filter(membership -> !membership.versions().isEmpty()).toList();
        }
    }

    /** Publishes the one unpublished change the memberships of a set are waiting in. */
    private static void publishMembers(long pattern) {
        SemanticEntityVersion waiting = memberships(pattern).stream().map(membership -> membership.versions().getLast())
                .filter(SemanticEntityVersion::uncommitted).findFirst().orElseThrow();
        Transaction.forVersion(waiting).orElseThrow().commit();
    }

    private static Node savePanel(ConceptSetSpecificationArea area) {
        return area.fxObject().lookup(".ec-save-panel");
    }

    /** What the save panel says; read on the application thread. */
    private static String saveSays(ConceptSetSpecificationArea area) {
        Label says = (Label) area.fxObject().lookup(".ec-save-says");
        return says == null || says.getText() == null ? "" : says.getText();
    }

    private static Button saveButton(ConceptSetSpecificationArea area) {
        return (Button) area.fxObject().lookup(".ec-save-button");
    }

    private static Button saveCancel(ConceptSetSpecificationArea area) {
        return (Button) area.fxObject().lookup(".ec-save-cancel");
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<ConceptSetMemberSave.Target> saveTo(ConceptSetSpecificationArea area) {
        return (ComboBox<ConceptSetMemberSave.Target>) area.fxObject().lookup(".ec-save-to");
    }

    /** A click that stayed where it was pressed: what a chip opens its search on. */
    private static void clickStill(Node node) {
        Event.fireEvent(node, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, true, null));
    }

    // ── the area, as a journal shows it ─────────────────────────────────

    /** A new area on the view, in a scene set up as a Komet window sets its scene up, never shown. */
    private ConceptSetSpecificationArea area() throws Exception {
        ConceptSetSpecificationArea area = onFx(() -> {
            KometPreferences node = KometPreferencesImpl.getConfigurationRootPreferences()
                    .node("concept-set-specification-area-" + UUID.randomUUID());
            nodes.add(node);
            ConceptSetSpecificationArea made = new ConceptSetSpecificationArea(node);
            BorderPane pane = made.fxObject();
            Scene scene = new Scene(new StackPane(pane), 900, 700);
            scene.getStylesheets().add(ControlSceneStylesheets.class
                    .getResource("/dev/ikm/komet/kview/mvvm/view/kview.css").toExternalForm());
            ControlSceneStylesheets.install(scene);
            made.setToolViewProperties(viewProperties);
            return made;
        });
        // The view is followed in a later pulse; the outline edits once its skin is there.
        await("the area follows the view", () -> {
            area.fxObject().applyCss();
            area.fxObject().layout();
            return area.editor().getSkin() != null
                    && area.fxObject().lookup(".concept-set-specification-name") != null;
        });
        return area;
    }

    /** The name the name field shows. */
    private static String nameShown(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> ((TextField) area.fxObject().lookup(".concept-set-specification-name")).getText());
    }

    /** The line of the set's other names, empty when it is not shown. */
    private static String alsoNamed(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> {
            TextField others = (TextField) area.fxObject().lookup(".concept-set-specification-also-named");
            return others.isVisible() ? others.getText() : "";
        });
    }

    /** What the name field offers for what is typed. */
    /** What is offered for what is typed that is a set or a new set, by label. */
    private static List<String> offered(ConceptSetSpecificationArea area, String typed) throws Exception {
        return onFx(() -> area.offersFor(typed).stream()
                .filter(offer -> offer.kind() != OfferKind.CONCEPT).map(Offer::label).toList());
    }

    /** The concepts that name no set yet that the search offers for what is typed, in order. */
    private static List<Long> conceptsOffered(ConceptSetSpecificationArea area, String typed) throws Exception {
        return onFx(() -> area.offersFor(typed).stream()
                .filter(offer -> offer.kind() == OfferKind.CONCEPT).map(Offer::concept).toList());
    }

    private List<String> names(long concept) {
        return ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(concept), view);
    }

    /** What the row that names the set says, read on the application thread. */
    private static String saidNow(ConceptSetSpecificationArea area) {
        Label state = (Label) area.fxObject().lookup(".concept-set-specification-named .ec-missing");
        return state == null || state.getText() == null ? "" : state.getText();
    }

    /** What the row that names the set says about where its specification stands. */
    private static String said(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> {
            Label state = (Label) area.fxObject().lookup(".concept-set-specification-named .ec-missing");
            assertNotNull(state, "the row that names the concept says where its specification stands");
            return state.getText();
        });
    }

    /**
     * What the outline says about how many members the set has, without when they were counted;
     * read on the application thread.
     */
    private static String counted(ConceptSetSpecificationArea area) {
        String line = countLine(area);
        int when = line.indexOf(" · counted ");
        return when < 0 ? line : line.substring(0, when);
    }

    /** The whole count line: how many members, and when they were counted; read on the application thread. */
    private static String countLine(ConceptSetSpecificationArea area) {
        Label count = (Label) area.fxObject().lookup(".ec-count");
        return count == null || count.getText() == null ? "" : count.getText();
    }

    /** What the line about changes published after the count says; empty while it is not shown. */
    private static String staleLine(ConceptSetSpecificationArea area) {
        Label stale = (Label) area.fxObject().lookup(".ec-stale");
        return stale == null || !stale.getParent().isVisible() || stale.getText() == null ? "" : stale.getText();
    }

    private static Button countAgain(ConceptSetSpecificationArea area) {
        return (Button) area.fxObject().lookup(".ec-count-again");
    }

    /** What the line about the set's saved members says; empty while it is not shown. */
    private static String savedLine(ConceptSetSpecificationArea area) {
        Label saved = (Label) area.fxObject().lookup(".ec-saved-members");
        return saved == null || !saved.isVisible() || saved.getText() == null ? "" : saved.getText();
    }

    /** Whether the line about the saved members is marked as about members that may be out of date. */
    private static boolean savedOutOfDate(ConceptSetSpecificationArea area) {
        Label saved = (Label) area.fxObject().lookup(".ec-saved-members");
        return saved.getPseudoClassStates().stream().anyMatch(state -> state.getPseudoClassName().equals("out-of-date"));
    }

    /** The list of the members; read on the application thread. */
    private static ConceptSetMemberList members(ConceptSetSpecificationArea area) {
        return (ConceptSetMemberList) area.fxObject().lookup(".ec-members");
    }

    /** The names of the members listed, in the order of the rows, none while the list is not shown; read on the application thread. */
    private static List<String> listed(ConceptSetSpecificationArea area) {
        ConceptSetMemberList list = members(area);
        return list == null || !list.isVisible() ? List.of() : list.getShown().stream().map(Member::name).toList();
    }

    /** The badges of the rows in view, top to bottom; read on the application thread. */
    private static List<KonceptBadge> rows(ConceptSetSpecificationArea area) {
        // The scene is never shown, so nothing gives its root a size or lays it out but this.
        Parent root = area.fxObject().getScene().getRoot();
        root.resize(root.getScene().getWidth(), root.getScene().getHeight());
        for (int pass = 0; pass < 2; pass++) {
            root.applyCss();
            root.layout();
        }
        return area.fxObject().lookupAll(".ec-member").stream().map(ListCell.class::cast)
                .filter(cell -> !cell.isEmpty() && cell.isVisible())
                .sorted(Comparator.comparingInt(ListCell::getIndex))
                .map(cell -> assertInstanceOf(KonceptBadge.class, cell.getGraphic())).toList();
    }

    /** The STAMP of the view the outline says the members were counted under. */
    private static String countedUnder(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> stampShown(area));
    }

    /** The line under the count, when it is shown; read on the application thread. */
    private static String stampShown(ConceptSetSpecificationArea area) {
        Label stamp = (Label) area.fxObject().lookup(".ec-view-stamp");
        return stamp == null || !stamp.isVisible() || stamp.getText() == null ? "" : stamp.getText();
    }

    /** Why the outline is read-only, or null when it is not. */
    private static String readOnlyReason(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> area.editor().getReadOnlyReason());
    }

    /** The specification the outline shows, as ECL text. */
    private String shown(ConceptSetSpecificationArea area) throws Exception {
        return onFx(() -> text(area.editor().getValue()));
    }

    // ── fixtures and reads ──────────────────────────────────────────────

    /**
     * A published concept the store has under a fully qualified name, not made to name a set,
     * as a concept of a source is; its nid.
     */
    private long conceptThatIsNoSet(String name) {
        new BlockConcepts("A concept that is no set", view, ConceptFacade.make(person),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultModuleNid()),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultPathNid()))
                .concept(LocalConcepts.identity(name, view), name, List.of(),
                        BlockConcepts.primitiveBelow(IkeConcept.HISTORY_PROFILE_VALUE));
        long concept = AddConceptSet.named(name, view).orElseThrow();
        Transaction.forVersion(view.latestNoCache(concept).get()).orElseThrow().commit();
        return concept;
    }

    /** A published concept that goes by two names, each a preferred regular name; its nid. */
    private long conceptOfTwoNames(String name, String other) {
        new BlockConcepts("A concept of two names", view, ConceptFacade.make(person),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultModuleNid()),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultPathNid()))
                .concept(LocalConcepts.identity(name, view), name, List.of(other),
                        BlockConcepts.primitiveBelow(IkeConcept.HISTORY_PROFILE_VALUE));
        long concept = AddConceptSet.named(name, view).orElseThrow();
        Transaction.forVersion(view.latestNoCache(concept).get()).orElseThrow().commit();
        return concept;
    }

    /** A committed concept that names a set. */
    private EntityFacade namedSet(String name) {
        return written(name, State.ACTIVE);
    }

    /** A committed concept whose one version has the status given. */
    private EntityFacade written(String name, State status) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name,
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-area:" + name));
        StampedWriter writer = StampedWriter.open("A concept for the area's tests: " + name, status,
                ConceptFacade.make(person), ConceptFacade.make(view.viewCoordinateRecord().getDefaultModuleNid()),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultPathNid()));
        writer.concept(concept.publicId());
        writer.commit();
        return concept;
    }

    /** A committed concept with a fully qualified name, both of the status given. */
    private EntityFacade described(String name, State status) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name,
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-area:" + name));
        StampedWriter writer = StampedWriter.open("A named concept for the area's tests: " + name, status,
                ConceptFacade.make(person), ConceptFacade.make(view.viewCoordinateRecord().getDefaultModuleNid()),
                ConceptFacade.make(view.viewCoordinateRecord().getDefaultPathNid()));
        writer.concept(concept.publicId());
        writer.fullyQualifiedName(concept.publicId(), name);
        writer.commit();
        return concept;
    }

    private SemanticEntityVersion head(EntityFacade concept) {
        Optional<SemanticEntityVersion> head = ConceptSetSpecificationWrites.specificationOf(concept.nid(), view);
        assertTrue(head.isPresent(), "the concept has a specification under the view");
        return head.get();
    }

    /** How many versions the concept's one specification has. */
    private static int versions(EntityFacade concept) {
        List<SemanticEntity<SemanticEntityVersion>> specifications = EntityService.get()
                .semanticsForComponentOfPattern(concept.nid(), IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid())
                .toList();
        assertEquals(1, specifications.size(), "a concept has one specification");
        return specifications.getFirst().versions().size();
    }

    /** How many concept set specifications the store has. */
    private static int specifications() {
        AtomicInteger count = new AtomicInteger();
        EntityService.get().forEachSemanticOfPattern(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(),
                semantic -> count.incrementAndGet());
        return count.get();
    }

    private DiTreeEntity read(String ecl) {
        return EclReader.read(ecl, concepts);
    }

    private String text(DiTreeEntity tree) {
        return EclWriter.write(tree, concepts);
    }

    private static String properties() {
        return "<< " + ecl(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
    }

    private static String values() {
        return "<< " + ecl(IkeConcept.HISTORY_PROFILE_VALUE);
    }

    private static String id(EntityFacade component) {
        return component.publicId().asUuidArray()[0].toString();
    }

    /** A concept as ECL text names it when it has no SNOMED identifier. */
    private static String ecl(EntityFacade concept) {
        return EclConcepts.UUID_SCHEME + "#" + id(concept);
    }

    private static <T> T onFx(Callable<T> work) throws Exception {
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

    private static void fx(Runnable work) throws Exception {
        onFx(() -> {
            work.run();
            return null;
        });
    }

    /** Waits for something that happens off the FX thread and is then shown on it. */
    private static void await(String what, Callable<Boolean> shown) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!onFx(shown)) {
            if (System.nanoTime() > deadline) {
                fail("Not within a minute: " + what);
            }
            Thread.sleep(50);
        }
    }
}
