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
package network.ike.komet.claude.complexconcept.editor;

import dev.ikm.komet.framework.Identicon;
import dev.ikm.komet.kview.controls.ComponentItem;
import dev.ikm.komet.kview.controls.KLComponentControl;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.EntityProxy;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Labeled;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anf.editor.AnfStatementControl;
import network.ike.komet.claude.anf.model.AnfExpression;
import network.ike.komet.claude.anf.model.AnfExpressionBuilder;
import network.ike.komet.claude.anf.model.AnfSemantic;
import network.ike.komet.claude.anf.model.AnfStatement;
import network.ike.komet.claude.complexconcept.model.ComplexConcept;
import network.ike.komet.claude.complexconcept.model.ComplexConcept.Expansion;
import network.ike.komet.claude.complexconcept.model.ComplexConceptBuilder;
import network.ike.komet.claude.complexconcept.model.ComplexConceptExpression;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The complex concept control renders a complex concept specification with the axiom control's
 * rows and styles and edits it through the complex concept builder (IKE-Network/ike-issues#1312):
 * the definition as the axiom control itself, each prerequisite as the ANF statement control, the
 * conjunction and the OR policy as segmented controls, a refused edit shown and left undone, chip
 * edits routed to the builder, nested statement edits spliced back, undo across them, and the
 * missing parts listed.
 *
 * <p>The control is rendered in a scene that is never shown, so no window opens; the edits run on
 * the FX thread through the control's own nodes or the skin's edit entry points.</p>
 */
class ComplexConceptControlTest {

    private static final UUID NAMESPACE = UUID.fromString("2b7c9e41-6a0d-5f83-9b1e-4c5d6e7f8a90");
    private static final Map<Long, String> NAMES = new ConcurrentHashMap<>();

    private ComplexConceptControl control;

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
    }

    @AfterAll
    static void stop() {
        PrimitiveData.stop();
    }

    @BeforeEach
    void clear() {
        control = null;
    }

    private static EntityProxy.Concept concept(String name) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name, UuidT5Generator.get(NAMESPACE, "cc-editor:" + name));
        NAMES.put(concept.nid(), name);
        return concept;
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

    private static DiTreeEntity prerequisite(String topic, String lower, String upper, String unit) {
        AnfExpressionBuilder statement = new AnfExpressionBuilder(IkeConcept.PERFORMANCE_CIRCUMSTANCE);
        statement.expression(statement.context(), AnfSemantic.TOPIC, concept(topic));
        statement.measure(statement.circumstance(), AnfSemantic.RESULT, new BigDecimal(lower),
                upper == null ? null : new BigDecimal(upper), true, upper != null, null, concept(unit));
        return statement.asDiTree();
    }

    /** Sitting systolic blood pressure: a focused expansion with three preconditions. */
    private static DiTreeEntity sittingSystolic() {
        ComplexConceptBuilder builder = new ComplexConceptBuilder();
        builder.definition(AnfExpressionBuilder.singleConceptExpression(concept("Systolic blood pressure observation")));
        Expansion.Focused focused = builder.focusedExpansion(concept("Systolic blood pressure observation"));
        builder.prerequisite(focused, prerequisite("Seated position", "1", "1", "Presence"), IkeConcept.PRECONDITION_ASSOCIATION);
        builder.prerequisite(focused, prerequisite("Seated duration", "5", null, "Minutes"), IkeConcept.PRECONDITION_ASSOCIATION);
        builder.prerequisite(focused, prerequisite("Recent voiding", "1", "1", "Presence"), IkeConcept.PRECONDITION_ASSOCIATION);
        return builder.asDiTree();
    }

    /** NVD screening: a uniform OR expansion of three members, with no policy yet. */
    private static DiTreeEntity nvdScreening() {
        ComplexConceptBuilder builder = new ComplexConceptBuilder();
        builder.definition(AnfExpressionBuilder.singleConceptExpression(concept("Gastrointestinal symptom screening")));
        Expansion.Uniform uniform = builder.uniformExpansion(IkeConcept.OR_CONJUNCTION, concept("Presence"));
        for (String member : List.of("Nausea assessment", "Vomiting assessment", "Diarrhea assessment")) {
            builder.member(uniform, concept(member));
        }
        return builder.asDiTree();
    }

    private void render(DiTreeEntity tree, boolean editable) throws Exception {
        fx(() -> {
            control = new ComplexConceptControl();
            control.setComponentItemResolver(nid -> new ComponentItem(NAMES.getOrDefault(nid, "Concept"),
                    Identicon.generateIdenticonImage(PrimitiveData.publicId(nid))));
            control.setDescriptionResolver(nid -> NAMES.getOrDefault(nid, "Concept"));
            if (editable) {
                control.setComponentSlotFactory(KLComponentControl::new);
            }
            control.setValue(tree);
            new Scene(new StackPane(control), 900, 700);
            control.applyCss();
            control.layout();
        });
    }

    private ComplexConceptControlSkin skin() {
        return (ComplexConceptControlSkin) control.getSkin();
    }

    /** Renders the editor in a host of one width, as a card gives it, and lets the layout come to rest. */
    private void renderAt(DiTreeEntity tree, double width) throws Exception {
        fx(() -> {
            control = new ComplexConceptControl();
            control.setComponentItemResolver(nid -> new ComponentItem(NAMES.getOrDefault(nid, "Concept"),
                    Identicon.generateIdenticonImage(PrimitiveData.publicId(nid))));
            control.setDescriptionResolver(nid -> NAMES.getOrDefault(nid, "Concept"));
            control.setComponentSlotFactory(KLComponentControl::new);
            control.setValue(tree);
            new Scene(new VBox(control), width, 700);
        });
        widen(width);
    }

    /** Gives the editor's host a width. A header that wraps answers for its height on a second pass. */
    private void widen(double width) throws Exception {
        for (int pass = 0; pass < 4; pass++) {
            fx(() -> {
                Parent host = control.getParent();
                host.resize(width, 700);
                host.applyCss();
                host.layout();
            });
        }
    }

    /** A control of the expansion's header, where it is drawn in the editor. */
    private record Drawn(String name, Bounds bounds, double needs) {

        boolean isDrawnOver(Drawn other) {
            return Math.min(bounds.getMaxX(), other.bounds.getMaxX()) - Math.max(bounds.getMinX(), other.bounds.getMinX()) > 0.5
                    && Math.min(bounds.getMaxY(), other.bounds.getMaxY()) - Math.max(bounds.getMinY(), other.bounds.getMinY()) > 0.5;
        }

        double middle() {
            return (bounds.getMinY() + bounds.getMaxY()) / 2;
        }
    }

    private Drawn drawn(Node node) {
        String name = node instanceof Labeled labeled && !labeled.getText().isBlank()
                ? labeled.getText() : node.getClass().getSimpleName();
        return new Drawn(name, control.sceneToLocal(node.localToScene(node.getBoundsInLocal())), node.prefWidth(-1));
    }

    /** The controls of the uniform expansion's header, in reading order. */
    private List<Drawn> headerControls() throws Exception {
        return onFx(() -> ((Parent) control.lookup(".cc-wrapping-header")).getChildrenUnmodifiable().stream()
                .map(this::drawn).toList());
    }

    private Drawn named(List<Drawn> controls, String name) {
        return controls.stream().filter(one -> one.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + name + " among " + controls.stream().map(Drawn::name).toList()));
    }

    private ComplexConceptExpression value() {
        return ComplexConceptExpression.from(control.getValue());
    }

    private ToggleButton segment(String label) {
        return control.lookupAll(".cc-segment").stream()
                .map(ToggleButton.class::cast)
                .filter(segment -> segment.getText().equalsIgnoreCase(label))
                .findFirst().orElseThrow(() -> new AssertionError("no segment " + label));
    }

    @Test
    @DisplayName("The definition is an axiom control and each prerequisite an ANF statement control")
    void rendersAFocusedSpecification() throws Exception {
        render(sittingSystolic(), true);
        assertEquals(1, (int) onFx(() -> control.lookupAll(".cc-nested-definition").size()));
        List<AnfStatementControl> statements = onFx(() -> control.lookupAll(".cc-nested-statement").stream()
                .map(AnfStatementControl.class::cast).toList());
        assertEquals(3, statements.size(), "one statement control per prerequisite");
        javafx.scene.layout.Region bar = onFx(() -> (javafx.scene.layout.Region) statements.getFirst().lookup(".ditree-clause-bar.anf-statement"));
        assertNotNull(bar, "a prerequisite's statement has its bar");
        assertTrue(onFx(() -> bar.getBorder() != null && bar.getBorder().getStrokes().stream()
                .anyMatch(stroke -> stroke.getLeftStyle().equals(javafx.scene.layout.BorderStrokeStyle.DOTTED))),
                "dotted: a prerequisite is what must hold, not what was found");
        assertTrue(onFx(() -> bar.getBackground() == null || bar.getBackground().getFills().stream()
                .allMatch(fill -> fill.getFill().equals(javafx.scene.paint.Color.TRANSPARENT))), "and no solid bar stands behind the dots");
        assertEquals(network.ike.komet.claude.anf.editor.MarkMeaning.MUST_HOLD, network.ike.komet.claude.anf.editor.MarkMeaning.of(bar),
                "the bar says what it means");
        assertEquals(1, (int) onFx(() -> bar.getParent().getChildrenUnmodifiable().indexOf(statements.getFirst().lookup(".anf-statement-sign"))),
                "and the statement's sign follows it");
        assertFalse(statements.getFirst().isShowsMissing(), "a prerequisite does not list a subject of record as missing");
        assertTrue(onFx(() -> control.getMissing().isEmpty()), "the specification is complete");
        assertNull(onFx(control::getLastRefusal));
    }

    @Test
    @DisplayName("The conjunction and the OR policy are segmented controls, and the safety rule holds")
    void theOrPolicyIsChosenAndGuardsTheConjunction() throws Exception {
        render(nvdScreening(), true);
        assertTrue(onFx(() -> segment("OR").isSelected()));
        assertEquals(List.of("how the OR conjunction handles a non-absent value"),
                onFx(() -> List.copyOf(control.getMissing())));

        fx(() -> segment("Refuse expansion").fire());
        Expansion.Uniform uniform = (Expansion.Uniform) value().root().expansion().orElseThrow();
        assertEquals(IkeConcept.REFUSE_EXPANSION.nid(), uniform.unsafeDistributionPolicy().orElseThrow().nid());
        assertTrue(onFx(() -> control.getMissing().isEmpty()));

        DiTreeEntity before = onFx(control::getValue);
        fx(() -> segment("AND").fire());
        String refusal = onFx(control::getLastRefusal);
        assertNotNull(refusal, "an AND conjunction keeping a policy is refused");
        assertTrue(refusal.contains("remove the policy"), refusal);
        assertEquals(before, onFx(control::getValue), "a refused edit leaves the tree as it was");
    }

    @Test
    @DisplayName("In a narrow card the expansion's header wraps: no control is cut short or drawn over another")
    void theExpansionHeaderWrapsInANarrowCard() throws Exception {
        double width = 400;
        renderAt(nvdScreening(), width);
        List<Drawn> controls = headerControls();
        assertEquals(List.of("UNIFORM EXPANSION", "AND", "OR", "over"), controls.stream().map(Drawn::name).limit(4).toList());
        for (Drawn one : controls) {
            assertTrue(one.bounds().getWidth() >= one.needs() - 0.5,
                    one.name() + " is cut short: " + one.bounds().getWidth() + " of " + one.needs());
            assertTrue(one.bounds().getMinX() >= -0.5 && one.bounds().getMaxX() <= width + 0.5,
                    one.name() + " is drawn outside the editor: " + one.bounds());
        }
        for (int i = 0; i < controls.size(); i++) {
            for (int j = i + 1; j < controls.size(); j++) {
                assertFalse(controls.get(i).isDrawnOver(controls.get(j)),
                        controls.get(i).name() + " and " + controls.get(j).name() + " are drawn over each other");
            }
        }

        Drawn refuse = named(controls, "Refuse expansion");
        Drawn flag = named(controls, "Flag as indeterminate positive");
        Drawn retain = named(controls, "Retain compound code");
        assertEquals(refuse.bounds().getMinX(), flag.bounds().getMinX(), 0.5, "the three policies stand one above another");
        assertEquals(refuse.bounds().getMinX(), retain.bounds().getMinX(), 0.5);
        assertEquals(refuse.bounds().getMaxY(), flag.bounds().getMinY(), 0.5);
        assertEquals(flag.bounds().getMaxY(), retain.bounds().getMinY(), 0.5);
        assertEquals(flag.bounds().getWidth(), refuse.bounds().getWidth(), 0.5, "each as wide as the widest");
        assertTrue(onFx(() -> segment("Retain compound code").getPseudoClassStates().stream()
                .anyMatch(state -> state.getPseudoClassName().equals("stacked"))), "and say so, for their style");
        assertTrue(named(controls, "if present:").middle() < flag.bounds().getMinY(),
                "the policy's label is on the first policy's line");
        assertTrue(onFx(() -> segment("Refuse expansion").getBackground().getFills().getFirst().getRadii().getTopRightHorizontalRadius()) > 0,
                "the stack's first end is rounded");
        assertTrue(onFx(() -> segment("Retain compound code").getBackground().getFills().getFirst().getRadii().getBottomLeftHorizontalRadius()) > 0,
                "and its last end");

        // The lines the header took are the header's height: the members begin beneath them.
        List<Drawn> rows = onFx(() -> control.lookupAll(".ditree-concept-row").stream().map(this::drawn).toList());
        assertFalse(rows.isEmpty());
        for (Drawn row : rows) {
            for (Drawn one : controls) {
                assertFalse(row.isDrawnOver(one), "a row is drawn over " + one.name() + " of the header");
            }
        }
        double lowest = rows.stream().mapToDouble(row -> row.bounds().getMaxY()).max().orElseThrow();
        assertTrue(onFx(control::getHeight) >= lowest - 0.5, "and the editor is as tall as its rows");
        assertTrue(onFx(() -> segment("OR").isSelected()), "the conjunction is as it was");
    }

    @Test
    @DisplayName("Where there is room the expansion's header is one line, also after a narrow card is widened")
    void theExpansionHeaderIsOneLineWhereThereIsRoom() throws Exception {
        renderAt(nvdScreening(), 400);
        double narrow = onFx(control::getHeight);
        widen(1400);
        List<Drawn> controls = headerControls();
        double line = controls.getFirst().middle();
        for (Drawn one : controls) {
            assertEquals(line, one.middle(), 1.0, one.name() + " is on the header's one line");
            assertTrue(one.bounds().getWidth() >= one.needs() - 0.5, one.name() + " is cut short");
        }
        for (int i = 1; i < controls.size(); i++) {
            assertTrue(controls.get(i).bounds().getMinX() >= controls.get(i - 1).bounds().getMaxX() - 0.5,
                    controls.get(i).name() + " follows " + controls.get(i - 1).name());
        }
        assertFalse(onFx(() -> segment("Retain compound code").getPseudoClassStates().stream()
                .anyMatch(state -> state.getPseudoClassName().equals("stacked"))));
        assertTrue(onFx(control::getHeight) < narrow, "and the editor gives the lines back");
        assertTrue(onFx(() -> segment("AND").getBackground().getFills().getFirst().getRadii().getTopLeftHorizontalRadius()) > 0,
                "a segmented control's first end is rounded");
        assertTrue(onFx(() -> segment("OR").getBackground().getFills().getFirst().getRadii().getTopRightHorizontalRadius()) > 0,
                "and its last end");
        assertEquals(0, onFx(() -> segment("Flag as indeterminate positive").getBackground().getFills().getFirst().getRadii()
                .getTopLeftHorizontalRadius()), 0.01, "a segment between the ends is square");

        renderAt(nvdScreening(), 1400);
        List<Drawn> fresh = headerControls();
        for (Drawn one : fresh) {
            assertEquals(fresh.getFirst().middle(), one.middle(), 1.0, one.name() + " is on one line from the start");
        }
    }

    @Test
    @DisplayName("A chosen concept is routed to the builder, which refuses a repeated member")
    void chipEditsAreRoutedToTheBuilder() throws Exception {
        render(nvdScreening(), true);
        ComplexConcept.Member diarrhea = ((Expansion.Uniform) value().root().expansion().orElseThrow()).members().get(2);
        long abdominalPain = concept("Abdominal pain assessment").nid();
        fx(() -> skin().chooseConcept(control.getValue().vertex(diarrhea.vertexIndex()), abdominalPain));
        ComplexConcept.Member changed = ((Expansion.Uniform) value().root().expansion().orElseThrow()).members().get(2);
        assertEquals(abdominalPain, changed.phenomenon().orElseThrow().nid());
        assertEquals(diarrhea.vertexUUID(), changed.vertexUUID(), "the member keeps its identity");

        long nausea = concept("Nausea assessment").nid();
        fx(() -> skin().chooseConcept(control.getValue().vertex(changed.vertexIndex()), nausea));
        assertNotNull(onFx(control::getLastRefusal), "a phenomenon is a member at most once");
    }

    @Test
    @DisplayName("An edit inside a prerequisite's statement control is spliced back and undone")
    void aNestedStatementEditIsSplicedBack() throws Exception {
        render(sittingSystolic(), true);
        DiTreeEntity before = onFx(control::getValue);
        AnfStatementControl seatedDuration = onFx(() -> (AnfStatementControl) control.lookupAll(".cc-nested-statement")
                .stream().toList().get(1));
        DiTreeEntity edited = onFx(() -> {
            AnfExpressionBuilder statement = new AnfExpressionBuilder(seatedDuration.getValue());
            AnfStatement.Attribute.Measure result = AnfExpression.from(seatedDuration.getValue()).root().circumstance()
                    .map(c -> ((AnfStatement.Circumstance.Performance) c).result().orElseThrow()).orElseThrow();
            statement.updateMeasure((AnfStatement.Attribute.Measure) statement.expression().vertex(result.vertexUUID()),
                    new BigDecimal("10"), null, true, false, null, null);
            return statement.asDiTree();
        });
        fx(() -> seatedDuration.setValue(edited));

        ComplexConcept.Prerequisite prerequisite =
                ((Expansion.Focused) value().root().expansion().orElseThrow()).prerequisites().get(1);
        AnfStatement.Attribute.Measure spliced = prerequisite.statement().orElseThrow().root().circumstance()
                .map(c -> ((AnfStatement.Circumstance.Performance) c).result().orElseThrow()).orElseThrow();
        assertEquals(new BigDecimal("10"), spliced.lowerBound().orElseThrow(), "ten minutes or more");

        assertTrue(onFx(control::canUndo));
        fx(control::undo);
        assertEquals(before, onFx(control::getValue), "undo restores the specification");
    }

    @Test
    @DisplayName("Without a search factory the specification is read-only")
    void readOnlyHasNoAdditionsAndDisabledSegments() throws Exception {
        render(nvdScreening(), false);
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ditree-add-button").size()), "no + buttons");
        assertTrue(onFx(() -> segment("OR").isDisabled()), "the conjunction cannot be changed");
    }
}
