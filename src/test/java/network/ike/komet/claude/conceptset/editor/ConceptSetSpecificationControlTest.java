/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.komet.framework.Identicon;
import dev.ikm.komet.kview.controls.ComponentItem;
import dev.ikm.komet.kview.controls.ControlSceneStylesheets;
import dev.ikm.komet.kview.controls.ComponentItemNode;
import dev.ikm.komet.kview.controls.KLComponentControl;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidUtil;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeGroup;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.text.EclConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The concept set specification control draws a specification as an outline and edits it through the
 * specification's builder (IKE-Network/ike-issues#1445): choices that exclude each other are one
 * segmented control, a refused edit is shown and left undone, a move goes through the builder,
 * every edit can be undone, ECL text is read in and written out, a specification under construction
 * lists what it still needs, and a control with nothing to pick concepts with is read-only.
 *
 * <p>The control is rendered in a scene that is never shown, so no window opens; the edits run on
 * the FX thread through the control's own nodes or the skin's edit entry points, which the menus
 * call too (a menu needs a showing window).</p>
 */
class ConceptSetSpecificationControlTest {

    private static final Map<Long, String> NAMES = new ConcurrentHashMap<>();
    private static final Minted CONCEPTS = new Minted();

    private ConceptSetSpecificationControl control;

    /** Concepts minted from SNOMED CT identifiers: every identifier a text names is a concept. */
    private static final class Minted implements EclConcepts {

        private final Map<Long, String> identifiers = new ConcurrentHashMap<>();

        ConceptFacade concept(String identifier) {
            EntityProxy.Concept concept = EntityProxy.Concept.make(identifier, UuidUtil.fromSNOMED(identifier));
            identifiers.put(concept.nid(), identifier);
            NAMES.putIfAbsent(concept.nid(), "Concept " + identifier);
            return concept;
        }

        @Override
        public Optional<ConceptFacade> bySnomedIdentifier(String identifier) {
            return Optional.of(concept(identifier));
        }

        @Override
        public Optional<ConceptFacade> byAlternateIdentifier(String scheme, String code) {
            return Optional.empty();
        }

        @Override
        public String identifier(ConceptFacade concept) {
            String identifier = identifiers.get(concept.nid());
            if (identifier == null) {
                throw new IllegalStateException("a concept this test did not mint");
            }
            return identifier;
        }

        @Override
        public Optional<String> term(ConceptFacade concept) {
            return Optional.empty();
        }
    }

    @BeforeAll
    static void start() {
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // Started by another test class in this JVM.
        } catch (RuntimeException | Error noToolkit) {
            Assumptions.abort("no JavaFX toolkit here: " + noToolkit);
        }
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        // The names a view would give: each meaning by its own name, as "Our names" reads.
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            NAMES.put(semantic.nid, semantic.describe());
        }
        ConceptSetSpecificationControlSkin.COMPARISONS.forEach(named -> NAMES.put(named.nid(), named.description()));
        ConceptSetSpecificationControlSkin.HISTORY_PROFILES.forEach(named -> NAMES.put(named.nid(), named.description()));
    }

    @AfterAll
    static void stop() {
        PrimitiveData.stop();
    }

    @BeforeEach
    void clear() {
        control = null;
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
        return result.get(20, TimeUnit.SECONDS);
    }

    private static void fx(Runnable work) throws Exception {
        onFx(() -> {
            work.run();
            return null;
        });
    }

    private static DiTreeEntity read(String ecl) {
        return EclReader.read(ecl, CONCEPTS);
    }

    private void render(DiTreeEntity tree, boolean editable) throws Exception {
        fx(() -> {
            control = new ConceptSetSpecificationControl();
            control.setComponentItemResolver(nid -> new ComponentItem(NAMES.getOrDefault(nid, "Concept"),
                    Identicon.generateIdenticonImage(PrimitiveData.publicId(nid))));
            control.setDescriptionResolver(nid -> NAMES.getOrDefault(nid, "Concept"));
            control.setEclConcepts(CONCEPTS);
            if (editable) {
                control.setComponentSlotFactory(KLComponentControl::new);
            }
            control.setValue(tree);
            sceneOf(control);
            control.applyCss();
            control.layout();
        });
    }


    /**
     * Puts a control in a scene set up as a Komet window sets its scene up: kview's stylesheet, then
     * the stylesheets of kview's controls, all before the first styling pass. A search control adds
     * its stylesheet to a scene that lacks it, and a stylesheet added while the scene is being
     * styled leaves every colour of the root unresolved for the rest of that pass.
     */
    private static Scene sceneOf(Region shown) {
        Scene scene = new Scene(new StackPane(shown), 900, 700);
        scene.getStylesheets().add(ControlSceneStylesheets.class
                .getResource("/dev/ikm/komet/kview/mvvm/view/kview.css").toExternalForm());
        ControlSceneStylesheets.install(scene);
        return scene;
    }

    private ConceptSetSpecificationControlSkin skin() {
        return (ConceptSetSpecificationControlSkin) control.getSkin();
    }

    private ConceptSetSpecificationExpression value() throws Exception {
        return ConceptSetSpecificationExpression.from(onFx(control::getValue));
    }

    /** The specification's expression: the one child of its root. */
    private ConceptSetSpecification expression() throws Exception {
        return value().root().expression().orElseThrow();
    }

    /** A vertex of the tree now shown; call it on the FX thread. */
    private EntityVertex vertex(ConceptSetSpecification node) {
        return control.getValue().vertex(node.vertexIndex());
    }

    private static void collectSegments(Node node, List<ToggleButton> into) {
        if (node instanceof ToggleButton toggle && toggle.getStyleClass().contains("ec-segment")) {
            into.add(toggle);
        } else if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collectSegments(child, into));
        }
    }

    /** The segments of each segmented control of a style class, in the order drawn. */
    private List<List<ToggleButton>> segmented(String styleClass) throws Exception {
        return onFx(() -> {
            List<List<ToggleButton>> controls = new ArrayList<>();
            for (Node container : control.lookupAll("." + styleClass)) {
                List<ToggleButton> segments = new ArrayList<>();
                collectSegments(container, segments);
                controls.add(segments);
            }
            return controls;
        });
    }

    private static ToggleButton named(List<ToggleButton> segments, String name) {
        return segments.stream().filter(segment -> segment.getText().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("no segment " + name + " among "
                        + segments.stream().map(ToggleButton::getText).toList()));
    }

    private static String selected(List<ToggleButton> segments) {
        List<String> chosen = segments.stream().filter(ToggleButton::isSelected).map(ToggleButton::getText).toList();
        assertEquals(1, chosen.size(), "exactly one segment is selected: " + chosen);
        return chosen.getFirst();
    }

    private static void oneGroup(List<ToggleButton> segments) {
        assertNotNull(segments.getFirst().getToggleGroup(), "the segments exclude each other");
        segments.forEach(segment -> assertSame(segments.getFirst().getToggleGroup(), segment.getToggleGroup(),
                "one segmented control, not several: " + segment.getText()));
    }

    private List<Label> labels(String styleClass, String text) throws Exception {
        return onFx(() -> control.lookupAll("." + styleClass).stream().map(Label.class::cast)
                .filter(label -> label.getText().equals(text)).toList());
    }

    /** The next step said under the top. */
    private String next() throws Exception {
        return onFx(() -> ((Label) control.lookup(".ec-next")).getText());
    }

    /** The numbers of the clauses, in the order drawn. */
    private List<String> clauseNumbers() throws Exception {
        return onFx(() -> control.lookupAll(".ec-clause-number").stream().map(Label.class::cast)
                .map(Label::getText).toList());
    }

    private static void click(Node node) {
        Event.fireEvent(node, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, true, false, false, null));
    }

    /** A click that stayed where it was pressed: what a chip opens its search on. */
    private static void clickStill(Node node) {
        Event.fireEvent(node, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, true, null));
    }

    private TextField field(String styleClass) throws Exception {
        return onFx(() -> (TextField) control.lookup("." + styleClass));
    }

    private void type(TextField field, String text) throws Exception {
        fx(() -> {
            field.setText(text);
            field.getOnAction().handle(new ActionEvent());
        });
    }

    private static String name(ConceptSetSpecificationSemantic semantic) {
        return semantic.describe();
    }

    @Test
    @DisplayName("A specification is an outline: one row for an operator over a concept, one for a refinement")
    void drawsTheOutline() throws Exception {
        String ecl = "<< 404684003 : 363698007 = << 39057004";
        render(read(ecl), true);

        List<List<ToggleButton>> andOr = segmented("ec-and-or");
        assertEquals(1, andOr.size(), "the focus and its refinement are joined by one set");
        assertEquals(2, andOr.getFirst().size());
        oneGroup(andOr.getFirst());
        assertEquals(name(ConceptSetSpecificationSemantic.SET_AND), selected(andOr.getFirst()));

        assertEquals(2, labels("ec-operator", name(ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)).size(),
                "each operator is named by the names the control was given");
        assertEquals(3, (int) onFx(() -> control.lookupAll(".ec-menu-button").size()),
                "a menu button on the set, the focus and the refinement: three rows in all");
        assertTrue(onFx(() -> control.lookupAll(".ec-menu-button").stream().allMatch(Node::isVisible)),
                "and each is drawn whether or not the pointer is over its row");

        assertTrue(onFx(() -> control.getMissing().isEmpty()), "the specification is complete");
        assertNull(onFx(control::getLastRefusal));
        assertEquals(ecl, onFx(control::getEclText));
        assertEquals(ecl, onFx(() -> ((TextArea) control.lookup(".ec-ecl-text")).getText()),
                "the ECL text stands under the tree");
    }

    @Test
    @DisplayName("The hierarchy operator over a concept is chosen in one segmented control")
    void theHierarchyOperatorIsOneChoice() throws Exception {
        render(read("404684003"), true);
        UUID conceptId = assertInstanceOf(ConceptReference.class, expression()).vertexUUID();

        assertTrue(onFx(() -> skin().chooseOperator(conceptId, ConceptSetSpecificationSemantic.DESCENDANT_OF)));
        Hierarchy descendants = assertInstanceOf(Hierarchy.class, expression());
        assertEquals(ConceptSetSpecificationSemantic.DESCENDANT_OF, descendants.semantic());
        assertEquals(conceptId, descendants.operand().orElseThrow().vertexUUID(), "the concept keeps its identity");
        assertEquals("< 404684003", onFx(control::getEclText));

        // Clicking the operator's name opens its choices beneath the row.
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-choice").size()));
        Label operator = labels("ec-choosable", name(ConceptSetSpecificationSemantic.DESCENDANT_OF)).getFirst();
        fx(() -> click(operator));
        List<List<ToggleButton>> choice = segmented("ec-choice");
        assertEquals(1, choice.size());
        assertEquals(9, choice.getFirst().size(), "the concept itself, four operators below and four above");
        oneGroup(choice.getFirst());
        assertEquals(name(ConceptSetSpecificationSemantic.DESCENDANT_OF), selected(choice.getFirst()));

        fx(() -> named(choice.getFirst(), name(ConceptSetSpecificationSemantic.CHILD_OR_SELF_OF)).fire());
        Hierarchy children = assertInstanceOf(Hierarchy.class, expression());
        assertEquals(ConceptSetSpecificationSemantic.CHILD_OR_SELF_OF, children.semantic());
        assertEquals(descendants.vertexUUID(), children.vertexUUID(), "the operator keeps its identity");
        assertEquals("<<! 404684003", onFx(control::getEclText));
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-choice").size()), "the choice closes once made");

        // The first segment is the concept itself: the operator is taken away.
        Label again = labels("ec-choosable", name(ConceptSetSpecificationSemantic.CHILD_OR_SELF_OF)).getFirst();
        fx(() -> click(again));
        fx(() -> {
            List<ToggleButton> segments = new ArrayList<>();
            control.lookupAll(".ec-choice").forEach(opened -> collectSegments(opened, segments));
            named(segments, "Self").fire();
        });
        assertEquals(conceptId, assertInstanceOf(ConceptReference.class, expression()).vertexUUID());
        assertEquals("404684003", onFx(control::getEclText));

        // With no operator the clause reads Self, which opens the same choices.
        Label self = labels("ec-choosable", ConceptSetSpecificationControlSkin.SELF).getFirst();
        fx(() -> click(self));
        List<ToggleButton> fromSelf = segmented("ec-choice").getFirst();
        assertEquals(9, fromSelf.size());
        assertEquals(ConceptSetSpecificationControlSkin.SELF, selected(fromSelf));
        fx(() -> named(fromSelf, name(ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)).fire());
        Hierarchy below = assertInstanceOf(Hierarchy.class, expression());
        assertEquals(conceptId, below.operand().orElseThrow().vertexUUID());
        assertEquals("<< 404684003", onFx(control::getEclText));
    }

    @Test
    @DisplayName("Set AND and Set OR are one segmented control, and the set keeps its identity")
    void andAndOrAreOneSegmentedControl() throws Exception {
        render(read("< 404684003 AND < 71388002"), true);
        SetOperation and = assertInstanceOf(SetOperation.class, expression());
        assertTrue(and.and());
        List<ToggleButton> andOr = segmented("ec-and-or").getFirst();
        oneGroup(andOr);
        assertEquals(name(ConceptSetSpecificationSemantic.SET_AND), selected(andOr));

        fx(() -> named(andOr, name(ConceptSetSpecificationSemantic.SET_OR)).fire());
        SetOperation or = assertInstanceOf(SetOperation.class, expression());
        assertFalse(or.and());
        assertEquals(and.vertexUUID(), or.vertexUUID());
        assertEquals(and.operands().stream().map(ConceptSetSpecification::vertexUUID).toList(),
                or.operands().stream().map(ConceptSetSpecification::vertexUUID).toList(), "and its operands theirs");
        assertEquals("< 404684003 OR < 71388002", onFx(control::getEclText));
        assertEquals(name(ConceptSetSpecificationSemantic.SET_OR), selected(segmented("ec-and-or").getFirst()));
    }

    @Test
    @DisplayName("An edit the builder refuses is shown under the tree and leaves the tree as it was")
    void aRefusedEditIsShownAndLeftUndone() throws Exception {
        render(read("< 404684003"), true);
        Hierarchy descendants = assertInstanceOf(Hierarchy.class, expression());
        UUID conceptId = descendants.operand().orElseThrow().vertexUUID();
        DiTreeEntity before = onFx(control::getValue);

        assertFalse(onFx(() -> skin().add(conceptId, ConceptSetSpecificationSemantic.ANY_CONCEPT)),
                "nothing stands beneath a concept");
        String refusal = onFx(control::getLastRefusal);
        assertNotNull(refusal);
        assertEquals(before, onFx(control::getValue));
        Label shown = onFx(() -> (Label) control.lookup(".ec-refusal"));
        assertTrue(onFx(shown::isVisible));
        assertEquals(refusal, onFx(shown::getText));
        assertFalse(onFx(control::canUndo), "a refused edit is not an edit to undo");

        assertTrue(onFx(() -> skin().chooseOperator(descendants.vertexUUID(), ConceptSetSpecificationSemantic.ANCESTOR_OF)));
        assertNull(onFx(control::getLastRefusal), "the next edit that is accepted clears the refusal");
        assertFalse(onFx(shown::isVisible));
    }

    @Test
    @DisplayName("A move goes through the builder: applied where it is allowed, refused where it is not")
    void aMoveGoesThroughTheBuilder() throws Exception {
        render(read("(< 111115 OR < 222226) AND < 333337 AND < 444448"), true);
        SetOperation and = assertInstanceOf(SetOperation.class, expression());
        assertEquals(3, and.operands().size());
        SetOperation or = assertInstanceOf(SetOperation.class, and.operands().get(0));
        ConceptSetSpecification last = and.operands().get(2);

        assertTrue(onFx(() -> control.canMove(vertex(last), vertex(or))));
        assertTrue(onFx(() -> control.moveVertex(vertex(last), vertex(or))));
        SetOperation andAfter = assertInstanceOf(SetOperation.class, expression());
        SetOperation orAfter = assertInstanceOf(SetOperation.class, andAfter.operands().get(0));
        assertEquals(2, andAfter.operands().size());
        assertEquals(3, orAfter.operands().size());
        assertEquals(last.vertexUUID(), orAfter.operands().get(2).vertexUUID(), "the moved set keeps its identity");
        assertEquals(or.vertexUUID(), orAfter.vertexUUID());
        assertNull(onFx(control::getLastRefusal));

        // An operator over a concept has its one operand: nothing more moves beneath it.
        ConceptSetSpecification full = orAfter.operands().get(0);
        ConceptSetSpecification other = andAfter.operands().get(1);
        DiTreeEntity before = onFx(control::getValue);
        assertFalse(onFx(() -> control.canMove(vertex(other), vertex(full))));
        assertFalse(onFx(() -> skin().moveVertex(vertex(other), vertex(full))));
        assertNotNull(onFx(control::getLastRefusal), "the builder's reason is shown");
        assertEquals(before, onFx(control::getValue));
    }

    @Test
    @DisplayName("An edit is undone and done again, and so is taking everything out")
    void anEditIsUndoneAndRedone() throws Exception {
        render(read("< 404684003"), true);
        DiTreeEntity first = onFx(control::getValue);
        UUID operatorId = expression().vertexUUID();
        assertFalse(onFx(control::canUndo));

        assertTrue(onFx(() -> skin().chooseOperator(operatorId, ConceptSetSpecificationSemantic.ANCESTOR_OF)));
        DiTreeEntity second = onFx(control::getValue);
        assertEquals("> 404684003", onFx(control::getEclText));
        assertTrue(onFx(control::canUndo));

        assertTrue(onFx(control::undo));
        assertEquals(first, onFx(control::getValue));
        assertEquals("< 404684003", onFx(control::getEclText));
        assertTrue(onFx(control::canRedo));
        assertTrue(onFx(control::redo));
        assertEquals(second, onFx(control::getValue));

        assertTrue(onFx(control::clear));
        assertTrue(value().root().expression().isEmpty(), "only the root is left");
        assertFalse(onFx(control::clear), "there is nothing more to take out");
        assertTrue(onFx(control::undo));
        assertEquals(second, onFx(control::getValue));
    }

    @Test
    @DisplayName("ECL text is read in as the specification; text that is refused says why and where")
    void eclTextIsReadIn() throws Exception {
        render(ConceptSetSpecificationControl.emptySpecification(), true);
        assertNull(onFx(control::getEclText), "a specification with nothing in it has no ECL text");
        String ecl = "< 404684003 : 363698007 = 39057004";
        TextArea text = onFx(() -> (TextArea) control.lookup(".ec-ecl-text"));
        Button readButton = onFx(() -> (Button) control.lookup(".ec-read-button"));
        Button paste = onFx(() -> (Button) control.lookup(".ec-paste-button"));
        assertFalse(onFx(() -> text.getParent().isVisible()), "with no ECL text yet the box is closed");
        assertTrue(onFx(paste::isVisible));
        fx(paste::fire);
        assertTrue(onFx(() -> text.getParent().isVisible()), "and opens for text a person pastes in");
        assertFalse(onFx(paste::isVisible));
        assertTrue(onFx(readButton::isDisabled), "there is nothing to read yet");
        fx(() -> text.setText(ecl));
        assertFalse(onFx(readButton::isDisabled));
        fx(readButton::fire);

        SetOperation set = assertInstanceOf(SetOperation.class, expression());
        assertInstanceOf(Hierarchy.class, set.operands().get(0));
        assertInstanceOf(AttributeRefinement.class, set.operands().get(1));
        assertEquals(ecl, onFx(control::getEclText));
        assertNull(onFx(control::getLastRefusal));
        assertTrue(onFx(readButton::isDisabled), "the text shown is the specification's own again");

        // A part of ECL the specification leaves out is refused by name and place.
        DiTreeEntity before = onFx(control::getValue);
        assertFalse(onFx(() -> control.readEcl("< 373873005 :\n    111115 = \"PAN*\"")));
        String leftOut = onFx(control::getLastRefusal);
        assertTrue(leftOut.contains("Text with a wild card"), leftOut);
        assertTrue(leftOut.contains("line 2, column 18"), leftOut);
        assertEquals(before, onFx(control::getValue));

        // Text that is not ECL is refused too, and the tree stays.
        assertFalse(onFx(() -> control.readEcl("< ")));
        assertNotNull(onFx(control::getLastRefusal));
        assertEquals(before, onFx(control::getValue));

        // Reading text in is one edit: undone, the empty specification is back, its ECL text closed.
        assertTrue(onFx(control::undo));
        assertTrue(value().root().expression().isEmpty());
        assertFalse(onFx(() -> text.getParent().isVisible()));
        assertTrue(onFx(paste::isVisible));
    }

    @Test
    @DisplayName("A specification under construction lists what it still needs, and has ECL text once complete")
    void aSpecificationUnderConstructionListsWhatItNeeds() throws Exception {
        render(ConceptSetSpecificationControl.emptySpecification(), true);
        assertFalse(onFx(() -> control.getMissing().isEmpty()));
        Label missing = onFx(() -> (Label) control.lookup(".ec-missing"));
        assertFalse(onFx(missing::isVisible), "with nothing built the next step says where to start");
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(1), next());
        assertEquals(1, segmented("ec-held-join").size(), "Set AND or Set OR stands at the top already");
        assertEquals(name(ConceptSetSpecificationSemantic.SET_AND), selected(segmented("ec-held-join").getFirst()));
        assertEquals(List.of("1"), clauseNumbers(), "clause 1 is open");
        assertEquals(1L, (long) onFx(() -> control.lookupAll(".ec-row").stream()
                        .filter(Parent.class::isInstance).map(Parent.class::cast)
                        .flatMap(row -> row.getChildrenUnmodifiable().stream())
                        .filter(KLComponentControl.class::isInstance).count()),
                "with a search control for its concept");
        assertEquals(1, labels("ec-choosable", ConceptSetSpecificationControlSkin.SELF).size(),
                "and Self, which opens the operators");
        assertEquals(1, (int) onFx(() -> control.lookupAll(".ec-add-clause").size()));
        assertEquals(1, (int) onFx(() -> control.lookupAll(".ec-other-clause").size()));

        assertTrue(onFx(() -> skin().addToWhole(ConceptSetSpecificationSemantic.DESCENDANT_OF)));
        Hierarchy descendants = assertInstanceOf(Hierarchy.class, expression());
        assertTrue(descendants.operand().isEmpty());
        assertFalse(onFx(() -> control.getMissing().isEmpty()), "an operator needs what it works on");
        assertTrue(onFx(missing::isVisible), "once something is built the line says what it still needs");
        assertTrue(onFx(missing::getText).startsWith("Still needs "), onFx(missing::getText));
        assertNull(onFx(control::getEclText));
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(1), next(), "clause 1 still needs its concept");

        long concept = CONCEPTS.concept("404684003").nid();
        assertTrue(onFx(() -> skin().addConcept(descendants.vertexUUID(), concept)));
        assertTrue(onFx(() -> control.getMissing().isEmpty()));
        assertFalse(onFx(missing::isVisible));
        assertEquals("< 404684003", onFx(control::getEclText));
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next());

        // A further clause is joined to the first by the Set AND at the top.
        assertTrue(onFx(() -> skin().addToWhole(ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT)));
        SetOperation joined = assertInstanceOf(SetOperation.class, expression());
        assertTrue(joined.and());
        assertEquals(descendants.vertexUUID(), joined.operands().get(0).vertexUUID());
        assertInstanceOf(AttributeRefinement.class, joined.operands().get(1));
        assertEquals(0, segmented("ec-held-join").size(), "the top is the set that joins the clauses now");
        assertEquals(1, segmented("ec-and-or").size());
        assertEquals(List.of("1", "2"), clauseNumbers());
        assertEquals("Next: finish clause 2.", next(), "a refinement says below what it still needs");
    }

    @Test
    @DisplayName("Set OR chosen at the top joins the clauses when the second is added; one left stands alone")
    void clausesAreJoinedByTheChoiceAtTheTop() throws Exception {
        render(ConceptSetSpecificationControl.emptySpecification(), true);
        List<ToggleButton> held = segmented("ec-held-join").getFirst();
        oneGroup(held);
        fx(() -> named(held, name(ConceptSetSpecificationSemantic.SET_OR)).fire());
        assertTrue(value().root().expression().isEmpty(), "a choice with no clauses yet writes nothing");
        assertEquals(name(ConceptSetSpecificationSemantic.SET_OR), selected(segmented("ec-held-join").getFirst()));
        assertEquals(ConceptSetSpecificationControlSkin.joinSentence(ConceptSetSpecificationSemantic.SET_OR),
                onFx(() -> ((Label) control.lookup(".ec-join-sentence")).getText()));

        // Clause 1, picked in its search.
        fx(() -> ((KLComponentControl) control.lookup(".ec-open-clause")).setEntity(CONCEPTS.concept("404684003")));
        UUID first = assertInstanceOf(ConceptReference.class, expression()).vertexUUID();
        assertEquals(name(ConceptSetSpecificationSemantic.SET_OR), selected(segmented("ec-held-join").getFirst()),
                "one clause: the choice is still held");
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-open-clause").size()), "no clause is open");
        assertEquals(1, labels("ec-choosable", ConceptSetSpecificationControlSkin.SELF).size(),
                "the clause reads Self before its concept");
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next());
        assertEquals("404684003", onFx(control::getEclText), "one clause is complete as it is");

        // Add clause opens clause 2, which holds nothing until its concept is picked.
        assertTrue(onFx(() -> skin().openClause()));
        assertEquals(List.of("1", "2"), clauseNumbers());
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(2), next());
        assertInstanceOf(ConceptReference.class, expression());
        fx(() -> ((KLComponentControl) control.lookup(".ec-open-clause")).setEntity(CONCEPTS.concept("71388002")));
        SetOperation either = assertInstanceOf(SetOperation.class, expression());
        assertFalse(either.and(), "the second clause is joined by the Set OR chosen before it");
        assertEquals(first, either.operands().getFirst().vertexUUID());
        assertEquals("404684003 OR 71388002", onFx(control::getEclText));
        assertEquals(0, segmented("ec-held-join").size());
        assertEquals(name(ConceptSetSpecificationSemantic.SET_OR), selected(segmented("ec-and-or").getFirst()));
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-open-clause").size()));
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next());

        // Removing clause 2 leaves clause 1 alone, not a set of one; the choice stays Set OR.
        UUID second = either.operands().get(1).vertexUUID();
        assertTrue(onFx(() -> skin().remove(second)));
        assertEquals(first, assertInstanceOf(ConceptReference.class, expression()).vertexUUID());
        assertTrue(onFx(() -> control.getMissing().isEmpty()));
        assertEquals(name(ConceptSetSpecificationSemantic.SET_OR), selected(segmented("ec-held-join").getFirst()));

        // An open clause closed again leaves the tree as it was.
        DiTreeEntity before = onFx(control::getValue);
        assertTrue(onFx(() -> skin().openClause()));
        assertEquals(1, (int) onFx(() -> control.lookupAll(".ec-open-clause").size()));
        fx(() -> {
            Node search = control.lookup(".ec-open-clause");
            Event.fireEvent(search, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE,
                    false, false, false, false));
        });
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-open-clause").size()), "Escape closes it");
        assertEquals(before, onFx(control::getValue));
    }

    @Test
    @DisplayName("A concept's search open in place of its chip changes nothing, and Escape, its ✕ or Undo puts the chip back")
    void aChipsOpenSearchIsClosedAgain() throws Exception {
        render(read("< 404684003"), true);
        DiTreeEntity before = onFx(control::getValue);
        String ecl = onFx(control::getEclText);
        Node chip = onFx(() -> control.lookup(".component-item"));
        assertNotNull(chip);
        assertFalse(onFx(control::canUndo));

        // By a click on the chip.
        fx(() -> clickStill(chip));
        assertTrue(onFx(control::isChipSearchOpen));
        assertNull(onFx(() -> control.lookup(".component-item")), "the search stands in place of the chip");
        KLComponentControl search = onFx(() -> (KLComponentControl) control.lookup(".ditree-chip-search .ditree-slot"));
        assertEquals("Search for a concept to replace " + NAMES.get(CONCEPTS.concept("404684003").nid()),
                onFx(search::getPromptText), "the empty search says what it replaces");
        assertEquals(before, onFx(control::getValue), "nothing of the specification has changed");
        assertEquals(ecl, onFx(control::getEclText));
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next(), "and it is still complete");
        assertTrue(onFx(control::canUndo), "the open search is what Undo takes back");

        // Escape puts the chip back.
        fx(() -> Event.fireEvent(search, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE,
                false, false, false, false)));
        assertFalse(onFx(control::isChipSearchOpen), "Escape closes it");
        assertSame(chip, onFx(() -> control.lookup(".component-item")), "the chip is back");
        assertFalse(onFx(control::canUndo));

        // By Choose concept in the chip's menu, and back by the ✕ beside the search.
        fx(() -> ((ComponentItemNode) chip).getContextMenuItemsSupplier().get().stream()
                .filter(item -> "Choose concept".equals(item.getText())).findFirst().orElseThrow().fire());
        assertTrue(onFx(control::isChipSearchOpen));
        fx(() -> ((Button) control.lookup(".ditree-chip-search .ditree-chip-search-keep")).fire());
        assertFalse(onFx(control::isChipSearchOpen), "the ✕ closes it");
        assertSame(chip, onFx(() -> control.lookup(".component-item")));

        // Undo puts the chip back, and the specification was never changed.
        fx(() -> clickStill(chip));
        assertTrue(onFx(control::isChipSearchOpen));
        assertTrue(onFx(control::undo));
        assertFalse(onFx(control::isChipSearchOpen), "Undo closes it");
        assertSame(chip, onFx(() -> control.lookup(".component-item")));
        assertEquals(before, onFx(control::getValue));
        assertEquals(ecl, onFx(control::getEclText));
        assertFalse(onFx(control::canUndo));
        assertFalse(onFx(control::undo), "nothing is left to take back");
    }

    @Test
    @DisplayName("An attribute group lists its tests, joined by one segmented control in its header")
    void aGroupListsItsTests() throws Exception {
        render(read("< 404684003 : { 363698007 = 39057004, 116676008 = 72704001 }"), true);
        SetOperation whole = assertInstanceOf(SetOperation.class, expression());
        AttributeGroup group = assertInstanceOf(AttributeGroup.class, whole.operands().get(1));
        SetOperation tests = assertInstanceOf(SetOperation.class, group.operand().orElseThrow());
        assertEquals(2, tests.operands().size());
        assertEquals(2, segmented("ec-and-or").size(), "the whole specification's set and the group's");
        assertEquals(5, (int) onFx(() -> control.lookupAll(".ec-menu-button").size()),
                "a row for the set, the focus, the group and each of its two tests: none for the set"
                        + " between the group and its tests");
        List<ToggleButton> joining = segmented("ec-and-or").get(1);
        oneGroup(joining);
        fx(() -> named(joining, name(ConceptSetSpecificationSemantic.SET_OR)).fire());
        SetOperation either = assertInstanceOf(SetOperation.class, value().vertex(tests.vertexUUID()));
        assertFalse(either.and(), "the group's control changes the set that joins its tests");
        assertTrue(assertInstanceOf(SetOperation.class, expression()).and(), "and not the whole specification's");
    }

    @Test
    @DisplayName("A group's last test but one leaves no set of one, and a further test joins by Set AND")
    void aGroupNeverKeepsASetOfOne() throws Exception {
        render(read("< 404684003 : { 363698007 = 39057004, 116676008 = 72704001 }"), true);
        AttributeGroup group = assertInstanceOf(AttributeGroup.class,
                assertInstanceOf(SetOperation.class, expression()).operands().get(1));
        SetOperation tests = assertInstanceOf(SetOperation.class, group.operand().orElseThrow());
        UUID first = tests.operands().get(0).vertexUUID();
        UUID second = tests.operands().get(1).vertexUUID();

        assertTrue(onFx(() -> skin().remove(second)));
        AttributeGroup one = assertInstanceOf(AttributeGroup.class, value().vertex(group.vertexUUID()));
        assertEquals(first, assertInstanceOf(AttributeRefinement.class, one.operand().orElseThrow()).vertexUUID(),
                "the remaining test stands in the group as itself");
        assertEquals("< 404684003 : { 363698007 = 39057004 }", onFx(control::getEclText));

        assertTrue(onFx(() -> skin().add(group.vertexUUID(), ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT)));
        AttributeGroup two = assertInstanceOf(AttributeGroup.class, value().vertex(group.vertexUUID()));
        SetOperation joined = assertInstanceOf(SetOperation.class, two.operand().orElseThrow());
        assertTrue(joined.and());
        assertEquals(first, joined.operands().get(0).vertexUUID());
        assertInstanceOf(AttributeRefinement.class, joined.operands().get(1));
        assertFalse(onFx(() -> control.getMissing().isEmpty()), "the new test needs its attribute and its value");
    }

    @Test
    @DisplayName("A count's numbers and a compared literal are edited in place")
    void valuesAreEditedInPlace() throws Exception {
        render(read("< 404684003 : [1..3] 363698007 = 39057004"), true);
        AttributeCount count = assertInstanceOf(AttributeCount.class,
                assertInstanceOf(SetOperation.class, expression()).operands().get(1));
        assertEquals("1", onFx(field("ec-least")::getText));
        assertEquals("3", onFx(field("ec-greatest")::getText));

        type(field("ec-greatest"), "");
        AttributeCount open = assertInstanceOf(AttributeCount.class, value().vertex(count.vertexUUID()));
        assertEquals(1, open.least().orElseThrow());
        assertTrue(open.greatest().isEmpty(), "no greatest number: any number");
        assertEquals("< 404684003 : [1..*] 363698007 = 39057004", onFx(control::getEclText));

        DiTreeEntity before = onFx(control::getValue);
        type(field("ec-least"), "some");
        assertEquals("The least count is a whole number", onFx(control::getLastRefusal));
        assertEquals(before, onFx(control::getValue));
        assertEquals("1", onFx(field("ec-least")::getText), "the field shows the count's number again");

        // A compared literal, and its comparison as one segmented control.
        render(read("< 404684003 : 111115 >= #250"), true);
        AttributeRefinement refinement = assertInstanceOf(AttributeRefinement.class,
                assertInstanceOf(SetOperation.class, expression()).operands().get(1));
        assertEquals("250", onFx(field("ec-literal")::getText));
        type(field("ec-literal"), "2.50");
        AttributeRefinement decimal = assertInstanceOf(AttributeRefinement.class, value().vertex(refinement.vertexUUID()));
        assertEquals(0, new BigDecimal("2.50").compareTo(new BigDecimal(String.valueOf(decimal.literal().orElseThrow()))));
        assertEquals(IkeConcept.GREATER_THAN_OR_EQUAL_TO.nid(), decimal.comparison().orElseThrow().nid());

        Label comparison = labels("ec-choosable", skin().nameOf(IkeConcept.GREATER_THAN_OR_EQUAL_TO)).getFirst();
        fx(() -> click(comparison));
        List<ToggleButton> comparisons = segmented("ec-choice").getFirst();
        assertEquals(5, comparisons.size());
        oneGroup(comparisons);
        fx(() -> named(comparisons, skin().nameOf(IkeConcept.LESS_THAN)).fire());
        AttributeRefinement less = assertInstanceOf(AttributeRefinement.class, value().vertex(refinement.vertexUUID()));
        assertEquals(IkeConcept.LESS_THAN.nid(), less.comparison().orElseThrow().nid());
        assertEquals(0, new BigDecimal("2.50").compareTo(new BigDecimal(String.valueOf(less.literal().orElseThrow()))),
                "the literal stays");
    }

    @Test
    @DisplayName("A literal is read as it is typed, and a day is the start of it in UTC")
    void literalsAndTimesAsTyped() {
        assertEquals(5, ConceptSetSpecificationControlSkin.parseLiteral(" 5 "));
        assertEquals("5", ConceptSetSpecificationControlSkin.parseLiteral("\"5\""));
        assertEquals(new BigDecimal("2.50"), ConceptSetSpecificationControlSkin.parseLiteral("2.50"));
        assertEquals(Boolean.TRUE, ConceptSetSpecificationControlSkin.parseLiteral("true"));
        assertEquals("tablet", ConceptSetSpecificationControlSkin.parseLiteral("tablet"));
        assertEquals("\"tablet\"", ConceptSetSpecificationControlSkin.literalText("tablet"));
        assertEquals("5", ConceptSetSpecificationControlSkin.literalText(5));

        Instant day = Instant.parse("2026-01-31T00:00:00Z");
        assertEquals(day, ConceptSetSpecificationControlSkin.parseTime("2026-01-31"));
        assertEquals("2026-01-31", ConceptSetSpecificationControlSkin.timeText(day));
        Instant noon = Instant.parse("2026-01-31T12:00:00Z");
        assertEquals(noon, ConceptSetSpecificationControlSkin.parseTime("2026-01-31T12:00:00Z"));
        assertEquals("2026-01-31T12:00:00Z", ConceptSetSpecificationControlSkin.timeText(noon));
    }

    @Test
    @DisplayName("With nothing to pick a concept with, the specification is shown read-only")
    void readOnly() throws Exception {
        String ecl = "< 404684003 AND < 71388002";
        render(read(ecl), false);
        DiTreeEntity before = onFx(control::getValue);
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-menu-button").size()));
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-place-add").size()));
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-choosable").size()));
        List<ToggleButton> andOr = segmented("ec-and-or").getFirst();
        assertEquals(name(ConceptSetSpecificationSemantic.SET_AND), selected(andOr), "what is chosen still shows");
        assertTrue(andOr.stream().allMatch(ToggleButton::isDisabled));
        assertFalse(onFx(() -> control.lookup(".ec-read-button").isVisible()));
        assertEquals(ecl, onFx(control::getEclText), "the ECL text can still be copied");

        assertFalse(onFx(() -> control.readEcl("< 404684003")));
        assertEquals("This specification is shown read-only", onFx(control::getLastRefusal));
        assertEquals(before, onFx(control::getValue));
    }
}
