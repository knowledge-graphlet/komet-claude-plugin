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
import dev.ikm.komet.kview.controls.KLDiTreeControlFactory;
import dev.ikm.komet.kview.klfields.KlDiTreeEditorFields;
import dev.ikm.komet.kview.klfields.KlFieldHelper;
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
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The concept set specification editor on the starter set (IKE-Network/ike-issues#1445): its
 * operators read by the names of the view or as ECL spells them, the concepts a specification
 * selects are counted and listed, and a specification stored as a semantic of the Concept set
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

        assertEquals("Descendant or self of", plain(ours.getDescriptionTextOrNid(IkeConcept.DESCENDANT_OR_SELF_OF.nid())));
        assertEquals("<<", ecl.getDescriptionTextOrNid(IkeConcept.DESCENDANT_OR_SELF_OF.nid()));
        assertEquals("<!", ecl.getDescriptionTextOrNid(IkeConcept.CHILD_OF.nid()));
        assertEquals("AND", ecl.getDescriptionTextOrNid(IkeConcept.SET_AND.nid()));
        assertEquals("MINUS", ecl.getDescriptionTextOrNid(IkeConcept.SET_DIFFERENCE.nid()));
        assertEquals("*", ecl.getDescriptionTextOrNid(IkeConcept.ANY_CONCEPT.nid()));
        assertEquals(">=", ecl.getDescriptionTextOrNid(IkeConcept.GREATER_THAN_OR_EQUAL_TO.nid()));
        // Every meaning of the tree has a name either way; one ECL does not spell keeps the view's.
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            String byName = ours.getDescriptionTextOrNid(semantic.nid);
            String bySymbol = ecl.getDescriptionTextOrNid(semantic.nid);
            assertFalse(byName.isBlank() || byName.equals(Long.toString(semantic.nid)), semantic + " has a name");
            assertFalse(bySymbol.isBlank() || bySymbol.equals(Long.toString(semantic.nid)), semantic + " reads under the ECL dialect");
        }
        assertEquals(ours.getDescriptionTextOrNid(IkeConcept.CONCEPT_SET_SPECIFICATION_ROOT.nid()),
                ecl.getDescriptionTextOrNid(IkeConcept.CONCEPT_SET_SPECIFICATION_ROOT.nid()),
                "the root is no part of ECL: it reads the same under both");
        // A concept that is no ECL construct reads by its own name under the ECL dialect too.
        assertEquals(ours.getDescriptionTextOrNid(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid()),
                ecl.getDescriptionTextOrNid(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY.nid()));
    }

    @Test
    @DisplayName("The outline shows the operators by the names it is given, and the ECL text either way")
    void theOutlineReadsBySymbolOrByName() throws Exception {
        String ecl = "<< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY)
                + " OR <! " + identifier(IkeConcept.HISTORY_PROFILE_VALUE);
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
    @DisplayName("The concepts a complete specification selects are counted under the view, and listed when asked")
    void theConceptsSelectedAreCountedAndListed() throws Exception {
        DiTreeEntity tree = EclReader.read("<< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY), concepts);
        ConceptSetSpecificationControl control = render(tree, OperatorNames.VIEW);
        await("the count", () -> control.getSelection() != null);
        assertEquals(4, onFx(() -> control.getSelection().size()),
                "Concept set specification property and its three kinds");
        assertEquals("Selects 4 concepts under this view.", onFx(() -> ((Label) control.lookup(".ec-count")).getText()));

        ToggleButton show = onFx(() -> (ToggleButton) control.lookup(".ec-show-selection"));
        @SuppressWarnings("unchecked")
        ListView<String> list = onFx(() -> (ListView<String>) control.lookup(".ec-selection"));
        assertFalse(onFx(list::isVisible), "the concepts are listed only when asked for");
        fx(show::fire);
        await("the names of the concepts selected", () -> list.getItems().size() == 4);
        assertTrue(onFx(list::isVisible));
        assertEquals(List.of("Concept set specification property", "Greatest count", "History profile", "Least count"),
                onFx(() -> list.getItems().stream().map(ConceptSetSpecificationEditorIT::plain).toList()));

        // A specification that is not complete is not counted.
        Hierarchy operator = assertInstanceOf(Hierarchy.class,
                ConceptSetSpecificationExpression.from(tree).root().expression().orElseThrow());
        ConceptSetSpecificationControlSkin skin = onFx(() -> (ConceptSetSpecificationControlSkin) control.getSkin());
        assertTrue(onFx(() -> skin.remove(operator.operand().orElseThrow().vertexUUID())));
        assertNull(onFx(control::getSelection));
        assertEquals("The concepts selected are counted once the specification is complete.",
                onFx(() -> ((Label) control.lookup(".ec-count")).getText()));
        assertFalse(onFx(list::isVisible));
    }

    @Test
    @DisplayName("The editor of a tree field is found by the field's pattern")
    void theEditorOfATreeFieldIsFoundByItsPattern() {
        assertInstanceOf(ConceptSetSpecificationFieldFactory.class,
                KlDiTreeEditorFields.forPattern(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(), view).orElseThrow());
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
        String ecl = "< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        DiTreeEntity stored = EclReader.read(ecl, concepts);
        PublicId specification = PublicIds.of(UuidT5Generator.get(NAMESPACE, "concept-set-specification-editor:specification"));
        StampedWriter semantic = writer("A concept set specification");
        long semanticNid = semantic.semantic(specification, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(),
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
        assertEquals("<< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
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
        assertEquals(identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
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
        String ecl = "< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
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
        assertEquals("<< " + identifier(IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY) + " |Concept set specification property|",
                EclWriter.write(latestTree(semanticNid), concepts));
        assertEquals(2, EntityHandle.getSemanticOrThrow(semanticNid).versions().size());
    }
}
