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
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PublicIdentifierRecord;
import dev.ikm.tinkar.entity.RecordListBuilder;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.SemanticRecordBuilder;
import dev.ikm.tinkar.entity.SemanticVersionRecord;
import dev.ikm.tinkar.entity.SemanticVersionRecordBuilder;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.Lists;

import java.util.Optional;

/**
 * The starter set's {@code Add concept set specification} action: gives the concept that names a
 * set its specification, as a new semantic of the {@code Concept set specification pattern} whose
 * referenced component is the concept (IKE-Network/ike-issues#1445; ike-lab-documents topic
 * {@code dev-ditree-editor-skin-family}). A person and the assistant write a specification through
 * this one action.
 *
 * <p>The input takes the {@code Concept set specification tree input pattern}: the subject is the
 * concept, and the one further field is the specification's tree. The result takes the
 * {@code Version change result pattern}: the STAMP of the specification's first version, written
 * in the edit coordinate's module under its author and path and left uncommitted, and a message
 * naming the new specification's public id. The specification's identity is derived from the
 * concept's, so a concept has one.
 *
 * <p>Refused, with nothing written: a subject that is not a concept or that the view does not see,
 * an input whose field is not a tree, a tree that is not a well-formed specification, with every
 * rule it breaks named, and a concept that already has a specification under the view, which is
 * edited. A specification may still be under construction;
 * {@link network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder#completeness}
 * lists what it needs, the message says so, and editing the specification adds it.
 */
public final class AddConceptSetSpecification implements KometAction {

    /** For the service loader. */
    public AddConceptSetSpecification() { }

    @Override
    public ConceptFacade concept() {
        return KometConcept.ADD_CONCEPT_SET_SPECIFICATION;
    }

    /**
     * @param concept the nid of the concept that names the set
     * @param tree    the specification's tree
     * @return a new input asking for the specification to be added
     */
    public static KometActionInput input(long concept, DiTreeEntity tree) {
        return new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET_SPECIFICATION,
                EntityProxy.Concept.make(concept), Lists.immutable.of(tree));
    }

    @Override
    public KometActionResult perform(KometActionInput input, ViewCalculator view, EditCoordinate edit) {
        if (!EntityFacade.same(input.action(), concept())) {
            return KometActionResult.refused(input, "This input asks for " + input.action().description()
                    + ", not " + concept().description() + ".");
        }
        Optional<DiTreeEntity> tree = ConceptSetSpecificationWrites.tree(input);
        if (tree.isEmpty()) {
            return KometActionResult.refused(input, "Adding a specification takes one field, the specification's tree.");
        }
        long named = input.subject().nid();
        if (!(EntityHandle.get(named).orNull() instanceof ConceptEntity<?> concept)) {
            return KometActionResult.refused(input, "The subject is not a concept.");
        }
        if (!view.latest(named).isPresent()) {
            return KometActionResult.refused(input, "No version of the concept is visible in this view.");
        }
        Optional<String> broken = ConceptSetSpecificationWrites.notWellFormed(tree.get());
        if (broken.isPresent()) {
            return KometActionResult.refused(input, broken.get());
        }
        if (ConceptSetSpecificationWrites.specificationOf(named, view).isPresent()) {
            return KometActionResult.refused(input, "The concept already has a concept set specification; it is"
                    + " edited, not added again.");
        }

        // derived, as a starter-set component is: one specification for each concept
        PublicId specification = LocalConcepts.derived(concept.publicId(), "concept-set-specification");
        Transaction transaction = Transaction.make(concept().description() + " " + specification.idString());
        // left for the person to publish or discard: a later edit by the same author joins it
        transaction.leavePending();
        try {
            StampEntity<?> stamp = transaction.getStamp(State.ACTIVE, edit.getAuthorNidForChanges(),
                    edit.getDefaultModuleNid(), edit.getDefaultPathNid());
            SemanticRecord written = write(specification, named, stamp, tree.get());
            transaction.addComponent(written);
            EntityService.get().putEntity(written);
            return KometActionResult.completed(input, stamp, "Added concept set specification " + specification.idString()
                    + " to the concept in an uncommitted version; commit to keep it."
                    + ConceptSetSpecificationWrites.stillNeeds(tree.get()));
        } catch (RuntimeException e) {
            transaction.cancel();
            return KometActionResult.failed(input, "Could not add the specification: " + e.getMessage());
        }
    }

    /**
     * The specification's semantic with the new version: a new semantic, or, when the concept had
     * a specification the view no longer sees, a retired one for instance, that semantic with one
     * more version.
     */
    private static SemanticRecord write(PublicId specification, long named, StampEntity<?> stamp, DiTreeEntity tree) {
        PublicId pattern = IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId();
        long nid = EntityService.get().nidForSemantic(pattern, specification);
        if (EntityHandle.get(nid).orNull() instanceof SemanticRecord existing) {
            return existing.with(new SemanticVersionRecord(existing, stamp.nid(), Lists.immutable.of(tree))).build();
        }
        PublicIdentifierRecord identifier = PublicIdentifierRecord.make(specification);
        RecordListBuilder<SemanticVersionRecord> versions = RecordListBuilder.make();
        SemanticRecord semantic = SemanticRecordBuilder.builder()
                .nid(nid)
                .mostSignificantBits(identifier.mostSignificantBits())
                .leastSignificantBits(identifier.leastSignificantBits())
                .additionalUuidLongs(identifier.additionalUuidLongs())
                .patternNid(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid())
                .referencedComponentNid(named)
                .versions(versions)
                .build();
        versions.add(SemanticVersionRecordBuilder.builder().chronology(semantic).stampNid(stamp.nid())
                .fieldValues(Lists.immutable.of(tree)).build());
        return SemanticRecordBuilder.builder(semantic).versions(versions.toImmutable()).build();
    }
}
