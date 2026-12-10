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
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.SemanticVersionRecord;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkePattern;
import org.eclipse.collections.api.factory.Lists;

import java.util.Optional;

/**
 * The starter set's {@code Edit concept set specification} action: replaces the tree of one
 * concept set specification with a new tree, as a new version of the specification's semantic
 * (IKE-Network/ike-issues#1445; ike-lab-documents topic {@code dev-ditree-editor-skin-family}).
 * A person and the assistant edit a specification through this one action.
 *
 * <p>The input takes the {@code Concept set specification tree input pattern}: the subject is the
 * specification's semantic, and the one further field is its new tree. The result takes the
 * {@code Version change result pattern}: the STAMP of the version written, in the specification's
 * module under the edit coordinate's author and path, left uncommitted. A second edit by the same
 * author joins their pending transaction and replaces their pending version, so a run of edits is
 * one uncommitted change, not a stack of them; vertices the new tree keeps keep their identities.
 *
 * <p>Refused, with nothing written: a subject that is not a concept set specification, an input
 * whose field is not a tree, a tree that is not a well-formed specification, with every rule it
 * breaks named, and a specification whose pending edit is someone else's, since a change is never
 * made on top of a change nobody has settled. An unchanged tree completes with nothing written.
 */
public final class EditConceptSetSpecification implements KometAction {

    /** For the service loader. */
    public EditConceptSetSpecification() { }

    @Override
    public ConceptFacade concept() {
        return KometConcept.EDIT_CONCEPT_SET_SPECIFICATION;
    }

    /**
     * @param specification the nid of the specification's semantic
     * @param tree          the specification's new tree
     * @return a new input asking for the edit
     */
    public static KometActionInput input(long specification, DiTreeEntity tree) {
        return new KometActionInput(PublicIds.newRandom(), KometConcept.EDIT_CONCEPT_SET_SPECIFICATION,
                EntityProxy.Semantic.make(specification), Lists.immutable.of(tree));
    }

    @Override
    public KometActionResult perform(KometActionInput input, ViewCalculator view, EditCoordinate edit) {
        if (!EntityFacade.same(input.action(), concept())) {
            return KometActionResult.refused(input, "This input asks for " + input.action().description()
                    + ", not " + concept().description() + ".");
        }
        Optional<DiTreeEntity> tree = ConceptSetSpecificationWrites.tree(input);
        if (tree.isEmpty()) {
            return KometActionResult.refused(input, "Editing a specification takes one field, the specification's new tree.");
        }
        long specification = input.subject().nid();
        if (!(EntityHandle.get(specification).orNull() instanceof SemanticRecord record)
                || record.patternNid() != IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()) {
            return KometActionResult.refused(input, "The subject is not a concept set specification.");
        }
        Optional<String> broken = ConceptSetSpecificationWrites.notWellFormed(tree.get());
        if (broken.isPresent()) {
            return KometActionResult.refused(input, broken.get());
        }
        Optional<SemanticEntityVersion> latest = ConceptSetSpecificationWrites.head(record, view);
        if (latest.isEmpty()) {
            return KometActionResult.refused(input, "No version of the specification is visible in this view.");
        }
        SemanticEntityVersion head = latest.get();
        Optional<String> waiting = ConceptSetSpecificationWrites.waitingOn(head, edit.getAuthorNidForChanges(), view);
        if (waiting.isPresent()) {
            return KometActionResult.refused(input, waiting.get());
        }
        Optional<Transaction> pending = head.uncommitted() ? Transaction.forVersion(head) : Optional.empty();
        if (tree.get().equals(ConceptSetSpecificationWrites.treeOf(head))) {
            return new KometActionResult(input.id(), KometConcept.ACTION_COMPLETED, Optional.empty(),
                    "The tree is unchanged; nothing was written.");
        }

        Transaction transaction = pending.orElseGet(() -> {
            Transaction made = Transaction.make(concept().description() + " " + record.publicId().idString());
            // left for the person to publish or discard: a later edit by the same author joins it
            made.leavePending();
            return made;
        });
        try {
            // the author's own pending version is replaced, so a run of edits is one change
            StampEntity<?> stamp = head.uncommitted() ? head.stamp() : transaction.getStamp(State.ACTIVE,
                    edit.getAuthorNidForChanges(), head.moduleNid(), edit.getDefaultPathNid());
            SemanticRecord updated = record.with(new SemanticVersionRecord(record, stamp.nid(),
                    Lists.immutable.of(tree.get()))).build();
            transaction.addComponent(updated);
            EntityService.get().putEntity(updated);
            return KometActionResult.completed(input, stamp, "The specification's tree is replaced in an uncommitted"
                    + " version; commit to keep it." + ConceptSetSpecificationWrites.stillNeeds(tree.get()));
        } catch (RuntimeException e) {
            if (pending.isEmpty()) {
                transaction.cancel();
            }
            return KometActionResult.failed(input, "Could not edit the specification: " + e.getMessage());
        }
    }
}
