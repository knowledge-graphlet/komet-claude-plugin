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

import dev.ikm.komet.framework.observable.ObservableEntityHandle;
import dev.ikm.komet.framework.observable.ObservableField;
import dev.ikm.komet.framework.view.ObservableViewNoOverride;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.controls.ControlSceneStylesheets;
import dev.ikm.komet.kview.controls.KLComponentControl;
import dev.ikm.komet.kview.controls.KLDiTreeControlFactory;
import dev.ikm.komet.kview.klfields.KlDiTreeEditorFields;
import dev.ikm.komet.kview.klfields.KlFieldHelper;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.komet.terms.KometPattern;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.FieldRecord;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationTools;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationWrites;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.text.EclConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclWriter;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The concept set specification editor on the starter set (IKE-Network/ike-issues#1445): its
 * operators read by the names of the view or as ECL spells them, the members of the set a
 * specification gives are counted and listed, and a specification stored as a semantic of the Concept set
 * specification pattern is edited where the semantic is shown, through the lookup by pattern that
 * the field helper makes for a tree field.
 *
 * <p>Controls are rendered in a scene that is never shown, so no window opens.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationEditorIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("7e2a94c6-3b1d-5f08-a6e4-9c0d2b5f7a13");

    private EditCoordinateRecord edit;
    private ViewCalculator view;
    private ViewProperties viewProperties;
    private EclConcepts concepts;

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
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
        concepts = new ViewEclConcepts(view);
        viewProperties = onFx(() ->
                new ObservableViewNoOverride(Coordinates.View.DefaultView()).makeOverridableViewProperties());
    }

    @AfterAll
    void stop() {
        PrimitiveData.stop();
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

    private static String identifier(ConceptFacade concept) {
        return EclConcepts.UUID_SCHEME + "#" + concept.publicId().asUuidArray()[0];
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

    /** A control as a tool area sets it up: the view's names, concepts by public identifier, the count. */
    private ConceptSetSpecificationControl render(DiTreeEntity tree, OperatorNames names) throws Exception {
        return onFx(() -> {
            ConceptSetSpecificationControl control = KLDiTreeControlFactory.configure(new ConceptSetSpecificationControl(), view);
            control.setDescriptionResolver(names.resolver(view));
            control.setEclConcepts(concepts);
            control.setEvaluator(new ConceptSetSpecificationEvaluator(view));
            control.setValue(tree);
            sceneOf(control);
            control.applyCss();
            control.layout();
            return control;
        });
    }

    private static List<String> operators(ConceptSetSpecificationControl control) throws Exception {
        return onFx(() -> control.lookupAll(".ec-operator").stream().map(Label.class::cast).map(Label::getText).toList());
    }

    private static String plain(String name) {
        return name.replaceFirst("\\s*\\([^()]*\\)\\s*$", "");
    }

    @Test
    @DisplayName("An operator reads by the view's names, or as ECL spells it where ECL has a spelling")
    void operatorsReadByNameOrAsEclSpellsThem() {
        ViewCalculator ours = OperatorNames.VIEW.calculator(view);
        ViewCalculator ecl = OperatorNames.ECL.calculator(view);
        assertSame(view, ours, "our names are the view's own");

        assertEquals("Descendant or self of", plain(ours.getDescriptionTextOrNid(KometConcept.DESCENDANT_OR_SELF_OF.nid())));
        assertEquals("<<", ecl.getDescriptionTextOrNid(KometConcept.DESCENDANT_OR_SELF_OF.nid()));
        assertEquals("<!", ecl.getDescriptionTextOrNid(KometConcept.CHILD_OF.nid()));
        assertEquals("AND", ecl.getDescriptionTextOrNid(KometConcept.SET_AND.nid()));
        assertEquals("MINUS", ecl.getDescriptionTextOrNid(KometConcept.SET_DIFFERENCE.nid()));
        assertEquals("*", ecl.getDescriptionTextOrNid(KometConcept.ANY_CONCEPT.nid()));
        assertEquals(">=", ecl.getDescriptionTextOrNid(KometConcept.GREATER_THAN_OR_EQUAL_TO.nid()));
        // Every meaning of the tree has a name either way; one ECL does not spell keeps the view's.
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            String byName = ours.getDescriptionTextOrNid(semantic.nid);
            String bySymbol = ecl.getDescriptionTextOrNid(semantic.nid);
            assertFalse(byName.isBlank() || byName.equals(Long.toString(semantic.nid)), semantic + " has a name");
            assertFalse(bySymbol.isBlank() || bySymbol.equals(Long.toString(semantic.nid)), semantic + " reads under the ECL dialect");
        }
        assertEquals(ours.getDescriptionTextOrNid(KometConcept.CONCEPT_SET_SPECIFICATION_ROOT.nid()),
                ecl.getDescriptionTextOrNid(KometConcept.CONCEPT_SET_SPECIFICATION_ROOT.nid()),
                "the root is no part of ECL: it reads the same under both");
        // A concept that is no ECL construct reads by its own name under the ECL dialect too.
        assertEquals(ours.getDescriptionTextOrNid(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid()),
                ecl.getDescriptionTextOrNid(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid()));
    }

    @Test
    @DisplayName("The outline shows the operators by the names it is given, and the ECL text either way")
    void theOutlineReadsBySymbolOrByName() throws Exception {
        String ecl = "<< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY)
                + " OR <! " + identifier(KometConcept.HISTORY_PROFILE_VALUE);
        DiTreeEntity tree = EclReader.read(ecl, concepts);

        ConceptSetSpecificationControl byName = render(tree, OperatorNames.VIEW);
        assertEquals(List.of("Descendant or self of", "Child of"), operators(byName));
        ConceptSetSpecificationControl bySymbol = render(tree, OperatorNames.ECL);
        assertEquals(List.of("<<", "<!"), operators(bySymbol));
        assertEquals(EclWriter.write(tree, concepts), onFx(bySymbol::getEclText));
        assertEquals(onFx(byName::getEclText), onFx(bySymbol::getEclText), "the ECL text does not depend on the names");

        // The names are the control's to change while it is shown.
        fx(() -> byName.setDescriptionResolver(OperatorNames.ECL.resolver(view)));
        assertEquals(List.of("<<", "<!"), operators(byName));
    }

    @Test
    @DisplayName("The members a complete specification gives are counted under the view, which is named, and listed when asked")
    void theMembersAreCountedUnderTheViewAndListed() throws Exception {
        DiTreeEntity tree = EclReader.read("<< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY), concepts);
        ConceptSetSpecificationControl control = render(tree, OperatorNames.VIEW);
        await("the count", () -> control.getSelection() != null);
        assertEquals(4, onFx(() -> control.getSelection().size()),
                "Concept set specification property and its three kinds");
        // with when they were counted, to the minute, as the view's STAMP line writes a time
        assertEquals("4 members · counted " + onFx(() -> control.getSelection().countedAtShown()),
                onFx(() -> ((Label) control.lookup(".ec-count")).getText()));
        // The count is of the members under a view, so the view's STAMP is said with it.
        Label stamp = onFx(() -> (Label) control.lookup(".ec-view-stamp"));
        assertTrue(onFx(stamp::isVisible));
        // It reads as the STAMP coordinate menu of the view does: the same names of its parts, in its order.
        assertEquals("Path: Development path · Position on path: Latest · Modules: all · Allowed states: Active, Inactive",
                onFx(stamp::getText));

        ToggleButton show = onFx(() -> (ToggleButton) control.lookup(".ec-show-selection"));
        assertEquals("List", onFx(show::getText));
        ConceptSetMemberList list = onFx(() -> (ConceptSetMemberList) control.lookup(".ec-members"));
        assertFalse(onFx(list::isVisible), "the concepts are listed only when asked for");
        fx(show::fire);
        await("the names of the members", () -> list.getShown().size() == 4);
        assertTrue(onFx(list::isVisible));
        assertEquals(List.of("Concept set specification property", "Greatest count", "History profile", "Least count"),
                onFx(() -> list.getShown().stream().map(member -> plain(member.name())).toList()));
        // With no host to draw a badge, a row is the member's name.
        fx(() -> {
            // The scene is never shown, so nothing gives its root a size or lays it out but this.
            Parent root = control.getScene().getRoot();
            root.resize(control.getScene().getWidth(), control.getScene().getHeight());
            for (int pass = 0; pass < 2; pass++) {
                root.applyCss();
                root.layout();
            }
        });
        assertEquals(List.of("Concept set specification property", "Greatest count", "History profile", "Least count"),
                onFx(() -> control.lookupAll(".ec-member").stream().map(ListCell.class::cast)
                        .filter(cell -> !cell.isEmpty()).sorted(Comparator.comparingInt(ListCell::getIndex))
                        .map(cell -> plain(((Label) cell.getGraphic()).getText())).toList()));

        // A specification that is not complete is not counted.
        Hierarchy operator = assertInstanceOf(Hierarchy.class,
                ConceptSetSpecificationExpression.from(tree).root().expression().orElseThrow());
        ConceptSetSpecificationControlSkin skin = onFx(() -> (ConceptSetSpecificationControlSkin) control.getSkin());
        assertTrue(onFx(() -> skin.remove(operator.operand().orElseThrow().vertexUUID())));
        assertNull(onFx(control::getSelection));
        assertEquals("The members are counted once the specification is complete.",
                onFx(() -> ((Label) control.lookup(".ec-count")).getText()));
        assertFalse(onFx(stamp::isVisible), "no view is named while nothing is counted under it");
        assertFalse(onFx(list::isVisible));
    }

    /** Whether the line that says where the ECL text will be is shown. */
    private static boolean eclWaitingShown(ConceptSetSpecificationControl control) throws Exception {
        return onFx(() -> control.lookupAll(".ec-missing").stream().map(Label.class::cast)
                .anyMatch(label -> label.getText().equals(ConceptSetSpecificationControlSkin.ECL_WAITING)
                        && label.isVisible() && label.getParent().isVisible()));
    }

    /** The next step said under the top. */
    private static String next(ConceptSetSpecificationControl control) throws Exception {
        return onFx(() -> ((Label) control.lookup(".ec-next")).getText());
    }

    /** The segments of the Set AND or Set OR at the top: held, or the set that joins the clauses. */
    private static List<ToggleButton> top(ConceptSetSpecificationControl control, String styleClass) throws Exception {
        return onFx(() -> ((HBox) control.lookup("." + styleClass)).getChildren().stream()
                .map(ToggleButton.class::cast).toList());
    }

    private static String selected(List<ToggleButton> segments) {
        return segments.stream().filter(ToggleButton::isSelected).map(ToggleButton::getText).findFirst().orElseThrow();
    }

    private static List<String> clauseNumbers(ConceptSetSpecificationControl control) throws Exception {
        return onFx(() -> control.lookupAll(".ec-clause-number").stream().map(Label.class::cast)
                .map(Label::getText).toList());
    }

    /** Picks a concept in the search of the clause that is open, as a person picks one from its list. */
    private static void pickInOpenClause(ConceptSetSpecificationControl control, ConceptFacade concept)
            throws Exception {
        fx(() -> ((KLComponentControl) control.lookup(".ec-open-clause")).setEntity(concept));
    }

    @Test
    @DisplayName("A set is built from concepts clause by clause, under Set AND or Set OR at the top; its ECL text waits until it is complete")
    void aSetIsBuiltClauseByClause() throws Exception {
        ConceptSetSpecificationControl control = render(ConceptSetSpecificationControl.emptySpecification(),
                OperatorNames.VIEW);
        ConceptSetSpecificationControlSkin skin = onFx(() -> (ConceptSetSpecificationControlSkin) control.getSkin());
        String and = plain(view.getDescriptionTextOrNid(ConceptSetSpecificationSemantic.SET_AND.nid));
        String or = plain(view.getDescriptionTextOrNid(ConceptSetSpecificationSemantic.SET_OR.nid));

        // Empty: Set AND or Set OR at the top, named as the view names them, with what the choice does;
        // the next step; clause 1 open, with Self and a search; and the buttons that add a clause.
        List<ToggleButton> held = top(control, "ec-held-join");
        assertEquals(List.of(and, or), held.stream().map(ToggleButton::getText).toList());
        assertEquals(and, selected(held));
        assertEquals(ConceptSetSpecificationControlSkin.joinSentence(ConceptSetSpecificationSemantic.SET_AND),
                onFx(() -> ((Label) control.lookup(".ec-join-sentence")).getText()));
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(1), next(control));
        assertEquals(List.of("1"), clauseNumbers(control));
        assertNotNull(onFx(() -> control.lookup(".ec-open-clause")), "clause 1 is open, with its search");
        assertEquals("+ " + ConceptSetSpecificationControlSkin.ADD_CLAUSE,
                onFx(() -> ((Button) control.lookup(".ec-add-clause")).getText()));
        assertEquals(ConceptSetSpecificationControlSkin.OTHER_CLAUSE + " ▾",
                onFx(() -> ((Button) control.lookup(".ec-other-clause")).getText()));

        // Under the tree: nothing it still needs and no count, since the next step says where to start;
        // the ECL text under its heading is a line that says where it will be, and the way to paste some in.
        assertFalse(onFx(() -> control.lookup(".ec-missing").isVisible()));
        assertFalse(onFx(() -> control.lookup(".ec-count").getParent().isVisible()));
        assertEquals("ECL text", onFx(() -> ((Label) control.lookup(".ec-heading")).getText()));
        TextArea ecl = onFx(() -> (TextArea) control.lookup(".ec-ecl-text"));
        Button paste = onFx(() -> (Button) control.lookup(".ec-paste-button"));
        assertFalse(onFx(() -> ecl.getParent().isVisible()), "the box of ECL text is not where a set is started");
        assertTrue(eclWaitingShown(control));
        assertTrue(onFx(paste::isVisible));
        assertEquals("Paste ECL text…", onFx(paste::getText));

        // Clause 1: a concept picked in its search is the set, complete as it is, and reads Self.
        pickInOpenClause(control, KometConcept.HISTORY_PROFILE_VALUE);
        String written = onFx(control::getEclText);
        assertNotNull(written);
        assertTrue(written.contains(identifier(KometConcept.HISTORY_PROFILE_VALUE)), written);
        assertTrue(onFx(() -> ecl.getParent().isVisible()));
        assertEquals(written, onFx(ecl::getText));
        assertFalse(eclWaitingShown(control));
        assertFalse(onFx(paste::isVisible));
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next(control));
        assertEquals(1L, (long) onFx(() -> control.lookupAll(".ec-choosable").stream().map(Label.class::cast)
                .filter(label -> label.getText().equals(ConceptSetSpecificationControlSkin.SELF)).count()));
        await("the count", () -> control.getSelection() != null);
        assertEquals(1, onFx(() -> control.getSelection().size()));

        // Its operator, chosen from Self: the concepts below it as well.
        UUID first = onFx(() -> ConceptSetSpecificationExpression.from(control.getValue()).root().expression()
                .orElseThrow().vertexUUID());
        assertTrue(onFx(() -> skin.chooseOperator(first, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)));
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next(control));

        // Set OR at the top, then Add clause: clause 2 opens; a concept picked there joins it by Set OR.
        List<ToggleButton> heldNow = top(control, "ec-held-join");
        fx(() -> heldNow.stream().filter(segment -> segment.getText().equals(or)).findFirst().orElseThrow().fire());
        assertEquals(or, selected(top(control, "ec-held-join")), "one clause: the choice is held until the second");
        fx(() -> ((Button) control.lookup(".ec-add-clause")).fire());
        assertEquals(List.of("1", "2"), clauseNumbers(control));
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(2), next(control));
        pickInOpenClause(control, KometConcept.MINIMUM_HISTORY_PROFILE);
        assertEquals(or, selected(top(control, "ec-and-or")), "the set that joins the clauses is a Set OR");
        assertEquals(0, (int) onFx(() -> control.lookupAll(".ec-held-join").size()));
        String joined = onFx(control::getEclText);
        assertTrue(joined.contains(" OR ") && joined.contains(identifier(KometConcept.MINIMUM_HISTORY_PROFILE)), joined);
        assertEquals(ConceptSetSpecificationControlSkin.NEXT_WHEN_COMPLETE, next(control));

        // Start again: clause 1 open under Set AND, and the box of ECL text closed.
        assertTrue(onFx(skin::clear));
        assertEquals(and, selected(top(control, "ec-held-join")));
        assertEquals(ConceptSetSpecificationControlSkin.searchStep(1), next(control));
        assertFalse(onFx(() -> ecl.getParent().isVisible()));
        assertTrue(eclWaitingShown(control));

        // Paste ECL text… opens the box for text a person has; once read in, the text is the one written.
        fx(paste::fire);
        assertTrue(onFx(() -> ecl.getParent().isVisible()));
        assertFalse(onFx(paste::isVisible));
        assertFalse(eclWaitingShown(control), "the box is open: the line that says it will be is not needed");
        String pasted = "<< " + identifier(KometConcept.HISTORY_PROFILE_VALUE);
        fx(() -> ecl.setText(pasted));
        fx(() -> ((Button) control.lookup(".ec-read-button")).fire());
        assertNull(onFx(control::getLastRefusal));
        assertTrue(onFx(() -> ecl.getParent().isVisible()));
        assertEquals(onFx(control::getEclText), onFx(ecl::getText));

        // Read-only, one clause stands as it is: no top, no next step, no way to add or to paste.
        fx(() -> control.setReadOnlyReason("Shown read-only for this test"));
        assertNull(onFx(() -> control.lookup(".ec-held-join")));
        assertNull(onFx(() -> control.lookup(".ec-next")));
        assertNull(onFx(() -> control.lookup(".ec-add-clause")));
        assertFalse(onFx(paste::isVisible));
    }

    @Test
    @DisplayName("The editor of a tree field is found by the field's pattern")
    void theEditorOfATreeFieldIsFoundByItsPattern() {
        assertInstanceOf(ConceptSetSpecificationFieldFactory.class,
                KlDiTreeEditorFields.forPattern(KometPattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(), view).orElseThrow());
        // By name: kview does not export the package of the stated definition's factory.
        assertEquals("KlStatedAxiomDiTreeFieldFactory",
                KlDiTreeEditorFields.forPattern(view.viewCoordinateRecord().logicCoordinate().statedAxiomsPatternNid(),
                        view).orElseThrow().getClass().getSimpleName(), "the stated definition keeps its own editor");
        assertTrue(KlDiTreeEditorFields.forPattern(
                view.viewCoordinateRecord().logicCoordinate().inferredAxiomsPatternNid(), view).isEmpty(),
                "a tree no editor claims is shown read-only, as before");
        assertTrue(KlDiTreeEditorFields.forPattern(KernelPattern.DESCRIPTION_PATTERN.nid(), view).isEmpty());
    }

    private StampedWriter writer(String name) {
        return StampedWriter.open(name, State.ACTIVE, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    private static Set<UUID> identities(DiTreeEntity tree) {
        Set<UUID> identities = new HashSet<>();
        for (EntityVertex vertex : tree.vertexMap()) {
            identities.add(vertex.asUuid());
        }
        return identities;
    }

    private DiTreeEntity latestTree(long semantic) {
        Latest<SemanticEntityVersion> latest = view.latest(semantic);
        assertTrue(latest.isPresent(), "the specification has a latest version");
        return assertInstanceOf(DiTreeEntity.class, latest.get().fieldValues().get(0));
    }

    @Test
    @DisplayName("A stored specification is edited where its semantic is shown, each edit a new version")
    void aStoredSpecificationIsEditedWhereItsSemanticIsShown() throws Exception {
        // A concept that names a set, and the specification that says what is in it.
        EntityProxy.Concept named = EntityProxy.Concept.make("Kinds of concept set specification property",
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-editor:named set"));
        StampedWriter concept = writer("A concept that names a set");
        concept.concept(named.publicId());
        concept.commit();
        String ecl = "< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        DiTreeEntity stored = EclReader.read(ecl, concepts);
        PublicId specification = PublicIds.of(UuidT5Generator.get(NAMESPACE, "concept-set-specification-editor:specification"));
        StampedWriter semantic = writer("A concept set specification");
        long semanticNid = semantic.semantic(specification, KometPattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(),
                named.publicId(), stored);
        semantic.commit();
        DiTreeEntity first = latestTree(semanticNid);
        assertEquals(1, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());

        // The field helper is asked for the field's control, as a window that shows the semantic asks.
        Region shown = onFx(() -> {
            ObservableField<?> field = ObservableEntityHandle.getSemanticSnapshotOrThrow(semanticNid, view)
                    .getLatestFields().get().get(0);
            Region region = KlFieldHelper.createReadOnlyKlField((FieldRecord<?>) field.field(), field, viewProperties,
                    null, UUID.randomUUID());
            sceneOf(region);
            region.applyCss();
            region.layout();
            return region;
        });
        ConceptSetSpecificationControl control = assertInstanceOf(ConceptSetSpecificationControl.class, shown,
                "the specification's own editor, not the read-only tree");
        assertEquals(first, onFx(control::getValue));
        // Under a view the ECL text names each concept by its public identifier and its term.
        assertEquals(ecl + " |Concept set specification property|", onFx(control::getEclText));
        assertEquals(List.of("Descendant of"), operators(control));
        await("the count", () -> control.getSelection() != null);
        assertEquals(3, onFx(() -> control.getSelection().size()));

        // An edit in the outline is a new version of the semantic.
        Hierarchy operator = assertInstanceOf(Hierarchy.class,
                ConceptSetSpecificationExpression.from(first).root().expression().orElseThrow());
        ConceptSetSpecificationControlSkin skin = onFx(() -> (ConceptSetSpecificationControlSkin) control.getSkin());
        assertTrue(onFx(() -> skin.chooseOperator(operator.vertexUUID(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)));
        DiTreeEntity second = latestTree(semanticNid);
        assertEquals(2, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());
        assertEquals("<< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
                EclWriter.write(second, concepts));
        assertEquals(EclWriter.write(second, concepts), onFx(control::getEclText));
        // The write path decides what each stored vertex is (IKE-Network/ike-issues#1310): the root and
        // the concept are the vertices they were. What an operator whose meaning changed is, the same
        // vertex or a new one, is the write path's to say, as for a set of a definition that changes
        // kind; the control then shows the store's tree.
        Hierarchy stored2 = assertInstanceOf(Hierarchy.class,
                ConceptSetSpecificationExpression.from(second).root().expression().orElseThrow());
        assertEquals(first.root().asUuid(), second.root().asUuid());
        assertEquals(operator.operand().orElseThrow().vertexUUID(), stored2.operand().orElseThrow().vertexUUID());
        assertEquals(identities(first).size(), identities(second).size());
        await("the store's version in the control", () -> second.equals(control.getValue()));
        await("the count of the edited specification", () -> control.getSelection() != null);
        assertEquals(4, onFx(() -> control.getSelection().size()));
        // The refresh from the store writes nothing more.
        assertEquals(2, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());

        // A second edit, of the version the store gave back, is a third version.
        assertTrue(onFx(() -> skin.chooseOperator(stored2.vertexUUID(), null)), "the operator is taken away");
        DiTreeEntity third = latestTree(semanticNid);
        assertEquals(3, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());
        assertEquals(identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
                EclWriter.write(third, concepts));
        await("the count of the concept alone", () -> control.getSelection() != null
                && control.getSelection().size() == 1);
    }

    @Test
    @DisplayName("Where its semantic is shown, someone else's edit waiting to be published is read-only")
    void anEditWaitingToBePublishedIsReadOnlyWhereTheSemanticIsShown() throws Exception {
        // The assistant proposes a specification: an uncommitted version under its own author.
        EntityProxy.Concept named = EntityProxy.Concept.make("A set the assistant specifies",
                UuidT5Generator.get(NAMESPACE, "concept-set-specification-editor:proposed set"));
        StampedWriter concept = writer("A concept that names a proposed set");
        concept.concept(named.publicId());
        concept.commit();
        String ecl = "< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        String proposed = new ConceptSetSpecificationTools(() -> viewProperties).tools().stream()
                .filter(tool -> tool.name().equals("propose_concept_set_specification")).findFirst().orElseThrow()
                .execute(Map.of("concept", named.publicId().asUuidArray()[0].toString(), "ecl", ecl));
        assertTrue(proposed.startsWith("Proposed for "), proposed);
        SemanticEntityVersion waiting = ConceptSetSpecificationWrites.specificationOf(named.nid(), view).orElseThrow();
        long semanticNid = waiting.nid();
        assertTrue(waiting.uncommitted());

        // A window that shows the semantic shows the proposal, and says whose it is.
        ConceptSetSpecificationControl control = onFx(() -> {
            ObservableField<?> field = ObservableEntityHandle.getSemanticSnapshotOrThrow(semanticNid, view)
                    .getLatestFields().get().get(0);
            Region region = KlFieldHelper.createReadOnlyKlField((FieldRecord<?>) field.field(), field, viewProperties,
                    null, UUID.randomUUID());
            sceneOf(region);
            region.applyCss();
            region.layout();
            return (ConceptSetSpecificationControl) region;
        });
        String reason = onFx(control::getReadOnlyReason);
        assertTrue(reason != null && reason.contains("waiting to be published"), String.valueOf(reason));
        assertEquals(List.of(reason), onFx(() -> control.lookupAll(".ec-read-only").stream()
                .map(Label.class::cast).filter(Label::isVisible).map(Label::getText).toList()));

        // Nothing is edited while it waits.
        Hierarchy operator = assertInstanceOf(Hierarchy.class, ConceptSetSpecificationExpression
                .from(ConceptSetSpecificationWrites.treeOf(waiting)).root().expression().orElseThrow());
        ConceptSetSpecificationControlSkin skin = onFx(() -> (ConceptSetSpecificationControlSkin) control.getSkin());
        assertFalse(onFx(() -> skin.chooseOperator(operator.vertexUUID(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)));
        assertFalse(onFx(control::undo));
        assertEquals(ecl + " |Concept set specification property|", EclWriter.write(latestTree(semanticNid), concepts));
        assertEquals(1, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());

        // Published, it is edited as any stored specification is.
        Transaction.forVersion(waiting).orElseThrow().commit();
        await("the published specification is editable", () -> control.getReadOnlyReason() == null);
        Hierarchy published = assertInstanceOf(Hierarchy.class, ConceptSetSpecificationExpression
                .from(latestTree(semanticNid)).root().expression().orElseThrow());
        assertTrue(onFx(() -> skin.chooseOperator(published.vertexUUID(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF)));
        assertEquals("<< " + identifier(KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
                EclWriter.write(latestTree(semanticNid), concepts));
        assertEquals(2, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());
    }
}
