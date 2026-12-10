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

import dev.ikm.komet.kview.controls.KLDiTreeControl;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.Skin;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.text.EclConcepts;

import java.util.List;

/**
 * Edits a concept set specification as an outline: the DiTree control with the concept set specification
 * adaptor layer (IKE-Network/ike-issues#1445; plan {@code notes/plan-2026-12-09-ecl-editor.adoc}).
 * Its value is the specification's tree, the one tree field of the Concept set specification pattern; its
 * skin, {@link ConceptSetSpecificationControlSkin}, extends the axiom control's editing skin, so a
 * concept is a chip with the axiom control's search, drop and peek, and structural move and undo
 * come with it.
 *
 * <p>The outline is the main presentation of a specification: one row for each vertex, each operator
 * named by the description resolver, so by the view's language and dialects. With the ECL dialect
 * first an operator reads as ECL spells it; otherwise it reads by its name. SNOMED's own syntax
 * is one more reading, shown under the tree when {@link #eclConceptsProperty()} is set, where it
 * can be copied, and read in again by {@link #readEcl(String)}.
 *
 * <p>Like the axiom control, it edits only when a component search factory and a component item
 * resolver are set; without them it renders the specification read-only.
 */
public class ConceptSetSpecificationControl extends KLDiTreeControl {

    private final ReadOnlyObjectWrapper<String> lastRefusal = new ReadOnlyObjectWrapper<>(this, "lastRefusal");
    private final ObservableList<String> missing = FXCollections.observableArrayList();
    /** One read-only view, kept: a view made for each caller would be collected with its listeners. */
    private final ObservableList<String> missingView = FXCollections.unmodifiableObservableList(missing);
    private final ObjectProperty<EclConcepts> eclConcepts = new SimpleObjectProperty<>(this, "eclConcepts");
    private final ObjectProperty<ConceptSetSpecificationEvaluator> evaluator = new SimpleObjectProperty<>(this, "evaluator");
    private final ObjectProperty<String> readOnlyReason = new SimpleObjectProperty<>(this, "readOnlyReason");
    private final ReadOnlyObjectWrapper<String> eclText = new ReadOnlyObjectWrapper<>(this, "eclText");
    private final ReadOnlyObjectWrapper<ConceptSetSpecificationResult> selection =
            new ReadOnlyObjectWrapper<>(this, "selection");

    /** Creates a concept set specification control with no specification yet. */
    public ConceptSetSpecificationControl() {
        getStyleClass().add("concept-set-specification-control");
    }

    /**
     * A specification with nothing in it yet: the tree to start an editor from.
     *
     * @return a tree with the specification's root alone
     */
    public static DiTreeEntity emptySpecification() {
        return new ConceptSetSpecificationBuilder().asDiTree();
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new ConceptSetSpecificationControlSkin(this);
    }

    /**
     * The message of the last edit the builder or the ECL reader refused, or null since the last
     * edit that was accepted. A refused edit leaves the tree as it was.
     *
     * @return the refusal message property
     */
    public final ReadOnlyObjectProperty<String> lastRefusalProperty() {
        return lastRefusal.getReadOnlyProperty();
    }

    /** @return the message of the last refused edit, or null */
    public final String getLastRefusal() {
        return lastRefusal.get();
    }

    void setLastRefusal(String message) {
        lastRefusal.set(message);
    }

    /**
     * What the specification still needs to be complete: a specification under construction is well
     * formed without these, and the control lists them under the tree.
     *
     * @return the missing parts, live
     */
    public final ObservableList<String> getMissing() {
        return missingView;
    }

    void setMissing(List<String> parts) {
        missing.setAll(parts);
    }

    /**
     * Why the specification cannot be edited here now, shown under the tree; null when it can be.
     * A host sets it while the version shown is someone else's edit waiting to be published, since
     * a change is never made on top of a change nobody has settled.
     *
     * @return the property
     */
    public final ObjectProperty<String> readOnlyReasonProperty() {
        return readOnlyReason;
    }

    /** @return why the specification cannot be edited here now, or null when it can be */
    public final String getReadOnlyReason() {
        return readOnlyReason.get();
    }

    /** @param reason why the specification cannot be edited here now, or null when it can be */
    public final void setReadOnlyReason(String reason) {
        readOnlyReason.set(reason);
    }

    /**
     * The identifiers and the terms the specification's ECL text is written and read by. While unset
     * the control shows no ECL text and reads none.
     *
     * @return the property
     */
    public final ObjectProperty<EclConcepts> eclConceptsProperty() {
        return eclConcepts;
    }

    /** @return the identifiers and the terms of the ECL text, or null */
    public final EclConcepts getEclConcepts() {
        return eclConcepts.get();
    }

    /** @param concepts the identifiers and the terms of the ECL text, or null to show none */
    public final void setEclConcepts(EclConcepts concepts) {
        eclConcepts.set(concepts);
    }

    /**
     * What works out the concepts the specification selects, under its view. While unset the control
     * shows no count.
     *
     * @return the property
     */
    public final ObjectProperty<ConceptSetSpecificationEvaluator> evaluatorProperty() {
        return evaluator;
    }

    /** @return what works out the concepts the specification selects, or null */
    public final ConceptSetSpecificationEvaluator getEvaluator() {
        return evaluator.get();
    }

    /** @param evaluator what works out the concepts the specification selects, or null to show no count */
    public final void setEvaluator(ConceptSetSpecificationEvaluator evaluator) {
        this.evaluator.set(evaluator);
    }

    /**
     * The specification in the brief syntax of ECL 2.3, or null while the specification is not complete,
     * has a part ECL cannot spell, or no {@link #eclConceptsProperty() concepts} are set.
     *
     * @return the ECL text property
     */
    public final ReadOnlyObjectProperty<String> eclTextProperty() {
        return eclText.getReadOnlyProperty();
    }

    /** @return the specification's ECL text, or null */
    public final String getEclText() {
        return eclText.get();
    }

    void setEclText(String text) {
        eclText.set(text);
    }

    /**
     * The concepts the specification selects under the evaluator's view, or null while it is not
     * worked out: the specification is not complete, no {@link #evaluatorProperty() evaluator} is
     * set, or the count for the tree now shown is still running.
     *
     * @return the selection property
     */
    public final ReadOnlyObjectProperty<ConceptSetSpecificationResult> selectionProperty() {
        return selection.getReadOnlyProperty();
    }

    /** @return the concepts the specification selects, or null while not worked out */
    public final ConceptSetSpecificationResult getSelection() {
        return selection.get();
    }

    void setSelection(ConceptSetSpecificationResult result) {
        selection.set(result);
    }

    /**
     * Takes everything out of the specification, leaving its root; the edit can be undone.
     *
     * @return true when the specification had an expression and it was taken out; false otherwise,
     *         and before the skin exists
     */
    public boolean clear() {
        return getSkin() instanceof ConceptSetSpecificationControlSkin skin && skin.clear();
    }

    /**
     * Puts a specification in place of the tree shown; the edit can be undone, which brings the
     * earlier tree back.
     *
     * @param tree the specification's tree
     * @return true when the tree is the specification now; false when the control is not editing,
     *         and before the skin exists
     */
    public boolean replace(DiTreeEntity tree) {
        return getSkin() instanceof ConceptSetSpecificationControlSkin skin && skin.replace(tree);
    }

    /**
     * Reads ECL text in as the specification, in place of the tree shown; the edit can be undone.
     * Text with a part that is left out, or that is not ECL, is refused: the tree stays as it was
     * and {@link #lastRefusalProperty()} names the part and where it is.
     *
     * @param text a specification in the syntax of ECL 2.3
     * @return true when the text was read and is the specification now; false when it was refused,
     *         and before the skin exists
     */
    public boolean readEcl(String text) {
        return getSkin() instanceof ConceptSetSpecificationControlSkin skin && skin.readEcl(text);
    }
}
