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

import dev.ikm.komet.framework.observable.ObservableField;
import dev.ikm.komet.framework.observable.ObservableStamp;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.controls.KLDiTreeControlFactory;
import dev.ikm.komet.kview.klfields.BaseDefaultKlField;
import dev.ikm.komet.layout.InlineEditSaver;
import dev.ikm.komet.layout.version.field.KlDirectedTreeField;
import dev.ikm.tinkar.common.util.broadcast.Subscriber;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.State;
import javafx.application.Platform;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationWrites;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import org.eclipse.collections.api.factory.Lists;

/**
 * The field that edits a concept set specification where its semantic is shown, in the body of a
 * window (IKE-Network/ike-issues#1445): the one tree field of the Concept set specification pattern,
 * drawn as the specification's outline by {@link ConceptSetSpecificationControl}.
 *
 * <p>It persists as the stated definition's field does. Each edit the builder accepts is a new
 * version of the semantic: committed right away, or, in a window with a Publish action of its own,
 * saved uncommitted through the window's {@link InlineEditSaver} with its other changes. A
 * specification under construction is written like any other edit; the control lists under the tree
 * what it still needs. The value is refreshed from the store when another writer updates the
 * semantic. While the version shown is someone else's edit waiting to be published, the
 * assistant's for one, the field is read-only and says whose it is: a change is never made on
 * top of a change nobody has settled.
 */
public class ConceptSetSpecificationField extends BaseDefaultKlField<DiTreeEntity> implements KlDirectedTreeField<DiTreeEntity> {

    private final long semanticNid;
    private final int fieldIndex;
    /** What applied edits are saved uncommitted through until the host window publishes; null to commit them right away. */
    private final InlineEditSaver inlineEditSaver;
    /** Strong reference: the entity provider holds its subscribers weakly. */
    private final Subscriber<Long> entityChangeSubscriber;

    /**
     * @param observableField the specification's tree field
     * @param viewProperties  the view the field is shown under
     * @param stamp4field     the stamp of the version shown
     * @param inlineEditSaver what applied edits are saved uncommitted through until the host
     *                        window publishes them; null to commit each applied edit right away
     */
    public ConceptSetSpecificationField(ObservableField<DiTreeEntity> observableField, ViewProperties viewProperties,
                                     ObservableStamp stamp4field, InlineEditSaver inlineEditSaver) {
        ViewCalculator view = viewProperties.calculator();
        ConceptSetSpecificationControl control = KLDiTreeControlFactory.configure(new ConceptSetSpecificationControl(), view);
        // The view's names, with a public identifier and never a nid where a component has none.
        control.setDescriptionResolver(OperatorNames.VIEW.resolver(view));
        control.setEclConcepts(new ViewEclConcepts(view));
        control.setEvaluator(new ConceptSetSpecificationEvaluator(view));
        super(observableField, viewProperties.nodeView(), stamp4field, control);

        this.semanticNid = observableField.field().nid();
        this.fieldIndex = observableField.indexInPattern();
        this.inlineEditSaver = inlineEditSaver;
        control.setTitle(getTitle());
        control.setValue(observableField.editableValueProperty().get());
        guard(control);
        // The control's value changes only when an edit is applied in the tree, or it is refreshed
        // from the store; persist() skips a specification the store already has.
        control.valueProperty().subscribe((oldTree, newTree) -> {
            if (newTree != null && !newTree.equals(oldTree) && control.getReadOnlyReason() == null) {
                persist(newTree);
            }
        });
        // Another writer persists straight to the store; mirror its writes back into the control.
        entityChangeSubscriber = changedNid -> {
            if (changedNid == semanticNid) {
                Platform.runLater(() -> refreshFromStore(control));
            }
        };
        Entity.provider().addSubscriberWithWeakReference(entityChangeSubscriber);
    }

    /**
     * The latest version of the specification the view sees, as the store has it now. Not from the
     * view's cache of latest versions, which may not be emptied yet when a change is announced, so
     * a publish or a discard is shown as it is. A specification whose every version was discarded
     * has no version left, and none is seen.
     */
    private Latest<SemanticEntityVersion> latestInStore() {
        if (!(EntityHandle.get(semanticNid).orNull() instanceof SemanticEntity<?> semantic)
                || semantic.versions().isEmpty()) {
            return Latest.empty();
        }
        return observableView.calculator().latestNoCache(semanticNid);
    }

    private void refreshFromStore(ConceptSetSpecificationControl control) {
        Latest<SemanticEntityVersion> latestVersion = latestInStore();
        latestVersion.ifPresent(version -> control.setValue((DiTreeEntity) version.fieldValues().get(fieldIndex)));
        guard(control);
    }

    /** Read-only, with whose it is, while the version shown is someone else's edit waiting to be published. */
    private void guard(ConceptSetSpecificationControl control) {
        ViewCalculator view = observableView.calculator();
        Latest<SemanticEntityVersion> latestVersion = latestInStore();
        control.setReadOnlyReason(latestVersion.isPresent()
                ? ConceptSetSpecificationWrites.waitingOn(latestVersion.get(),
                        view.viewCoordinateRecord().getAuthorNidForChanges(), view).orElse(null)
                : null);
    }

    /** Persists an edit applied in the tree as a new version of the specification's semantic. */
    private void persist(DiTreeEntity newTree) {
        ViewCalculator viewCalculator = observableView.calculator();
        Latest<SemanticEntityVersion> latestVersion = latestInStore();
        if (latestVersion.isPresent() && newTree.equals(latestVersion.get().fieldValues().get(fieldIndex))) {
            // The store already has this specification: the value was refreshed after another writer
            // persisted it.
            return;
        }
        if (inlineEditSaver != null) {
            // The host window publishes: the edit stays uncommitted with the window's other
            // changes, and the value now comes from a version not published yet.
            inlineEditSaver.saveUncommittedFieldValue(semanticNid, fieldIndex, newTree);
            ((ConceptSetSpecificationControl) fxObject()).setUnpublished(true);
            return;
        }
        Transaction transaction = Transaction.make();
        StampEntity<?> stamp = transaction.getStamp(State.ACTIVE,
                viewCalculator.viewCoordinateRecord().getAuthorNidForChanges(),
                viewCalculator.viewCoordinateRecord().getDefaultModuleNid(),
                viewCalculator.viewCoordinateRecord().getDefaultPathNid());
        transaction.addComponent(semanticNid);
        SemanticRecord updated = viewCalculator.updateFields(semanticNid, Lists.immutable.of(newTree), stamp.nid());
        EntityService.get().putEntity(updated);
        transaction.commit();
    }
}
