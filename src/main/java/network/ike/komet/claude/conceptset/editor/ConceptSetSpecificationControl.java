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
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.Skin;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.text.EclConcepts;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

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
    private final ObjectProperty<BiFunction<Long, String, Node>> memberRowFactory =
            new SimpleObjectProperty<>(this, "memberRowFactory");
    private final ObjectProperty<Function<String, ConceptSetMemberList.Found>> memberSearcher =
            new SimpleObjectProperty<>(this, "memberSearcher");
    private final ObjectProperty<ConceptSetMemberSaver> memberSaver = new SimpleObjectProperty<>(this, "memberSaver");
    private final ObjectProperty<ConceptSetMemberExporter> memberExporter =
            new SimpleObjectProperty<>(this, "memberExporter");
    private final BooleanProperty searchWithin = new SimpleBooleanProperty(this, "searchWithin");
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
     * What works out the members of the set, under its view. While unset the control
     * shows no count.
     *
     * @return the property
     */
    public final ObjectProperty<ConceptSetSpecificationEvaluator> evaluatorProperty() {
        return evaluator;
    }

    /** @return what works out the members of the set, or null */
    public final ConceptSetSpecificationEvaluator getEvaluator() {
        return evaluator.get();
    }

    /** @param evaluator what works out the members of the set, or null to show no count */
    public final void setEvaluator(ConceptSetSpecificationEvaluator evaluator) {
        this.evaluator.set(evaluator);
    }

    /**
     * What a row of the list of members is drawn as: given a member's nid and its name, its node,
     * a concept badge where the host has a view to draw one by. While unset a row is the name.
     *
     * @return the property
     */
    public final ObjectProperty<BiFunction<Long, String, Node>> memberRowFactoryProperty() {
        return memberRowFactory;
    }

    /** @return what a row of the list of members is drawn as, or null */
    public final BiFunction<Long, String, Node> getMemberRowFactory() {
        return memberRowFactory.get();
    }

    /** @param factory what a row of the list of members is drawn as, or null for the name alone */
    public final void setMemberRowFactory(BiFunction<Long, String, Node> factory) {
        memberRowFactory.set(factory);
    }

    /**
     * Asks the knowledge base's text index which concepts it finds for what is typed in the search
     * field of the list of members; called off the application thread. While unset the field
     * searches only the names the rows show.
     *
     * @return the property
     */
    public final ObjectProperty<Function<String, ConceptSetMemberList.Found>> memberSearcherProperty() {
        return memberSearcher;
    }

    /** @return what searches the text index for the list of members, or null */
    public final Function<String, ConceptSetMemberList.Found> getMemberSearcher() {
        return memberSearcher.get();
    }

    /** @param searcher what searches the text index for the list of members, or null */
    public final void setMemberSearcher(Function<String, ConceptSetMemberList.Found> searcher) {
        memberSearcher.set(searcher);
    }

    /**
     * What Save members… saves the members of the set through, as an enumerated set: a membership
     * on each member. While unset the editor offers no save.
     *
     * @return the property
     */
    public final ObjectProperty<ConceptSetMemberSaver> memberSaverProperty() {
        return memberSaver;
    }

    /** @return what saves the members as an enumerated set, or null */
    public final ConceptSetMemberSaver getMemberSaver() {
        return memberSaver.get();
    }

    /** @param saver what saves the members as an enumerated set, or null to offer no save */
    public final void setMemberSaver(ConceptSetMemberSaver saver) {
        memberSaver.set(saver);
    }

    /**
     * What Export… writes the members of the set through, as a file of tab-separated text: a line
     * for each member, under lines that say which specification and view they came from. While
     * unset the editor offers no export.
     *
     * @return the property
     */
    public final ObjectProperty<ConceptSetMemberExporter> memberExporterProperty() {
        return memberExporter;
    }

    /** @return what writes the members as a file, or null */
    public final ConceptSetMemberExporter getMemberExporter() {
        return memberExporter.get();
    }

    /** @param exporter what writes the members as a file, or null to offer no export */
    public final void setMemberExporter(ConceptSetMemberExporter exporter) {
        memberExporter.set(exporter);
    }

    /**
     * True for the editor of an advanced search within the members of a set, the one the list of
     * members shows under Advanced: its clauses say which members the list keeps, and name no set
     * of their own. Such an editor words its lines for a search, and the list it is in says how
     * many members it keeps, so it has no count, list, save or export of its own.
     *
     * @return the property
     */
    public final BooleanProperty searchWithinProperty() {
        return searchWithin;
    }

    /** @return whether this is the editor of a search within the members of a set */
    public final boolean isSearchWithin() {
        return searchWithin.get();
    }

    /** @param within true for the editor of a search within the members of a set */
    public final void setSearchWithin(boolean within) {
        searchWithin.set(within);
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
     * The members of the set, the concepts the specification matches under the evaluator's view, or
     * null while they are not worked out: the specification is not complete, no
     * {@link #evaluatorProperty() evaluator} is set, or the count for the tree now shown is still
     * running.
     *
     * @return the property of the members; it keeps the name it was first given
     */
    public final ReadOnlyObjectProperty<ConceptSetSpecificationResult> selectionProperty() {
        return selection.getReadOnlyProperty();
    }

    /** @return the members of the set under the view, or null while not worked out */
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
     * Writes the members of the set to a file of tab-separated text, off the application thread,
     * through the {@link #memberExporterProperty() exporter}. What was written, or why nothing
     * was, is said under the count once the export ends. This is what Export… does once a person
     * has said where the file goes.
     *
     * @param file the file to write; one that is there already is replaced
     * @return true when an export was started; false when there are no members worked out, no
     *         exporter is set or an export is still running, and before the skin exists
     */
    public boolean exportMembers(Path file) {
        return getSkin() instanceof ConceptSetSpecificationControlSkin skin && skin.exportTo(file);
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
