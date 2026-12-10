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
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.authoring.BlockConcepts;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.SemanticVersions;
import org.eclipse.collections.api.factory.Lists;

import java.util.List;
import java.util.Optional;

/**
 * The starter set's {@code Add concept set} action: makes a set from its name and the tree of its
 * specification, as one uncommitted change (IKE-Network/ike-issues#1445; ruled 2026-12-10). A
 * person names a set by typing its name, and the concept that carries the name is made here: a
 * kind of {@code Concept set}, and primitive, since what is in the set is said by the
 * specification and a definition would say it a second time. The name is the concept's fully
 * qualified name and its regular name; a further name is a further description
 * ({@link AddConceptSetName}).
 *
 * <p>The input takes the {@code Concept set input pattern}: the subject is {@code Concept set},
 * which the concept made is a kind of, and the two further fields are the set's name and the
 * specification's tree. The result takes the {@code Version change result pattern}: the STAMP of
 * the specification's first version, written with the concept in one transaction under the edit
 * coordinate and left uncommitted, so one commit publishes both and one discard leaves neither.
 * Which concept a name means is {@link LocalConcepts}'s to settle, and the concept is written the
 * way every new concept is, through {@link BlockConcepts}.
 *
 * <p>Refused, with nothing written: a subject that is not {@code Concept set}; a blank name; a
 * tree that is not a well-formed specification, with every rule it breaks named; a name whose
 * concept already has a specification, which is edited; a name that is the name of a concept that
 * is not a concept set, since this action makes a concept and that one is made already: it is
 * given a specification where it is, by {@link AddConceptSetSpecification}, or the new set is
 * given a name of its own; and a name whose concept is unpublished in a change this one
 * cannot join. A set whose concept is there with no specification, one whose specification was
 * retired for instance, is given the specification and no second concept.
 */
public final class AddConceptSet implements KometAction {

    /** For the service loader. */
    public AddConceptSet() { }

    @Override
    public ConceptFacade concept() {
        return KometConcept.ADD_CONCEPT_SET;
    }

    /**
     * @param name the set's name
     * @param tree the specification's tree
     * @return a new input asking for the set to be made
     */
    public static KometActionInput input(String name, DiTreeEntity tree) {
        return new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET,
                IkeConcept.CONCEPT_SET, Lists.immutable.of(name, tree));
    }

    /**
     * The concept a name would be the set of, when the knowledge base has it.
     *
     * @param name the set's name
     * @param view the view
     * @return the nid of the concept the store has under that name, empty when it has none
     */
    public static Optional<Long> named(String name, ViewCalculator view) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        PublicId identity = LocalConcepts.identity(name.strip(), view);
        if (!SemanticVersions.exists(identity, view)) {
            return Optional.empty();
        }
        return Optional.of(PrimitiveData.nid(identity));
    }

    @Override
    public KometActionResult perform(KometActionInput input, ViewCalculator view, EditCoordinate edit) {
        if (!EntityFacade.same(input.action(), concept())) {
            return KometActionResult.refused(input, "This input asks for " + input.action().description()
                    + ", not " + concept().description() + ".");
        }
        if (input.fields().size() != 2 || !(input.fields().get(0) instanceof String given) || given.isBlank()
                || !(input.fields().get(1) instanceof DiTreeEntity tree)) {
            return KometActionResult.refused(input, "Making a concept set takes two fields, the set's name and the"
                    + " tree of its specification.");
        }
        if (!EntityFacade.same(input.subject(), IkeConcept.CONCEPT_SET)) {
            return KometActionResult.refused(input, "The subject is not Concept set, which the concept made is a kind of.");
        }
        Optional<String> broken = ConceptSetSpecificationWrites.notWellFormed(tree);
        if (broken.isPresent()) {
            return KometActionResult.refused(input, broken.get());
        }

        String name = given.strip();
        PublicId identity = LocalConcepts.identity(name, view);
        boolean lacking = !SemanticVersions.exists(identity, view);
        ConceptFacade named = EntityProxy.Concept.make(name, identity);
        if (!lacking) {
            if (ConceptSetSpecificationWrites.specificationOf(named.nid(), view).isPresent()) {
                return KometActionResult.refused(input, "“" + name + "” already names a concept set that has a"
                        + " specification; it is edited, not made again.");
            }
            if (!ConceptSetSpecificationWrites.isConceptSet(named.nid(), view)) {
                return KometActionResult.refused(input, "“" + name + "” is the fully qualified name of a concept"
                        + " the knowledge base has already, one that is not a concept set, so no concept is made"
                        + " under it. To put the specification on that concept, add a concept set specification"
                        + " to it; for a set of its own, give the set another name.");
            }
        }

        BlockConcepts writer = new BlockConcepts(concept().description() + ": " + name, view,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        boolean joined = !lacking && EntityHandle.get(named.nid()).expectEntity().uncommitted();
        if (joined && !writer.continuePendingWorkOf(named)) {
            return KometActionResult.refused(input, "“" + name + "” is unpublished in a change this one cannot join"
                    + " (another author's, module's or path's, or more than one); publish or discard it first, so"
                    + " the specification never publishes before the concept it is on.");
        }
        PublicId specification = ConceptSetSpecificationWrites.specificationId(identity);
        try {
            if (lacking) {
                writer.concept(identity, name, List.of(), BlockConcepts.primitiveBelow(IkeConcept.CONCEPT_SET));
            }
            StampEntity<?> written = writer.semanticIn(ConceptFacade.make(edit.getDefaultModuleNid()), specification,
                    IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN, named, tree);
            return KometActionResult.completed(input, written, (lacking ? "Made the concept set " : "Gave the concept set ")
                    + name + ", " + identity.idString() + (lacking ? ", with" : ",") + " its specification "
                    + specification.idString() + ", in one uncommitted change; commit to keep it."
                    + ConceptSetSpecificationWrites.stillNeeds(tree));
        } catch (RuntimeException e) {
            if (joined) {
                // The change is the concept's too: take back only what this run wrote.
                if (PrimitiveData.get().hasPublicId(specification)) {
                    writer.withdraw(PrimitiveData.nid(specification));
                }
            } else {
                writer.rollback();
            }
            return KometActionResult.failed(input, "Could not make the concept set: " + e.getMessage());
        }
    }
}
