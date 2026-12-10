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
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import network.ike.komet.claude.authoring.BlockConcepts;
import org.eclipse.collections.api.factory.Lists;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The starter set's {@code Add concept set name} action: gives a set a further name, as a new
 * description of the concept that names the set (IKE-Network/ike-issues#1445; ruled 2026-12-10).
 * The names of a set are its concept's descriptions, so a second name is a second regular name,
 * acceptable in US English, and the names the set has stay as they are.
 *
 * <p>The input takes the {@code Concept set name input pattern}: the subject is the concept that
 * names the set, and the one further field is the name. The result takes the
 * {@code Version change result pattern}: the STAMP of the description written, under the edit
 * coordinate and left uncommitted. A name added to a set that is not yet published joins the
 * change that makes the set, so one commit publishes the set with all its names.
 *
 * <p>Refused, with nothing written: a subject that is not a concept, that the view does not see,
 * or that names no set, having no concept set specification and not being a kind of
 * {@code Concept set}; a blank name; a name the set already has; and a set that is unpublished in
 * a change this one cannot join.
 */
public final class AddConceptSetName implements KometAction {

    /** For the service loader. */
    public AddConceptSetName() { }

    @Override
    public ConceptFacade concept() {
        return KometConcept.ADD_CONCEPT_SET_NAME;
    }

    /**
     * @param concept the nid of the concept that names the set
     * @param name    the further name
     * @return a new input asking for the name to be added
     */
    public static KometActionInput input(long concept, String name) {
        return new KometActionInput(PublicIds.newRandom(), KometConcept.ADD_CONCEPT_SET_NAME,
                EntityProxy.Concept.make(concept), Lists.immutable.of(name));
    }

    @Override
    public KometActionResult perform(KometActionInput input, ViewCalculator view, EditCoordinate edit) {
        if (!EntityFacade.same(input.action(), concept())) {
            return KometActionResult.refused(input, "This input asks for " + input.action().description()
                    + ", not " + concept().description() + ".");
        }
        if (input.fields().size() != 1 || !(input.fields().getFirst() instanceof String given) || given.isBlank()) {
            return KometActionResult.refused(input, "Naming a concept set takes one field, the name.");
        }
        long named = input.subject().nid();
        if (!(EntityHandle.get(named).orNull() instanceof ConceptEntity<?> entity)) {
            return KometActionResult.refused(input, "The subject is not a concept.");
        }
        if (!view.latest(named).isPresent()) {
            return KometActionResult.refused(input, "No version of the concept is visible in this view.");
        }
        Optional<SemanticEntityVersion> specification = ConceptSetSpecificationWrites.specificationOf(named, view);
        if (specification.isEmpty() && !ConceptSetSpecificationWrites.isConceptSet(named, view)) {
            return KometActionResult.refused(input, "The subject names no set: it has no concept set specification"
                    + " and is not a kind of Concept set.");
        }
        String name = given.strip();
        ConceptFacade concept = EntityProxy.Concept.make(named);
        if (ConceptSetSpecificationWrites.names(concept, view).stream().anyMatch(name::equalsIgnoreCase)) {
            return KometActionResult.refused(input, "The set already has the name “" + name + "”.");
        }

        BlockConcepts writer = new BlockConcepts(concept().description() + ": " + name, view,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        // A set that is not yet published: its name publishes with it, and never before it.
        List<EntityFacade> unpublished = new ArrayList<>();
        if (entity.uncommitted()) {
            unpublished.add(concept);
        }
        specification.filter(SemanticEntityVersion::uncommitted)
                .ifPresent(version -> unpublished.add(EntityProxy.Semantic.make(version.nid())));
        if (!unpublished.isEmpty() && !writer.continuePendingWorkOf(unpublished.toArray(EntityFacade[]::new))) {
            return KometActionResult.refused(input, "The set is unpublished in a change this one cannot join"
                    + " (another author's, module's or path's, or more than one); publish or discard it first, so"
                    + " the name never publishes before the set it names.");
        }
        try {
            StampEntity<?> written = writer.regularName(concept, name);
            return KometActionResult.completed(input, written, "Added the name “" + name + "” to the set, in an"
                    + " uncommitted version; commit to keep it."
                    + (unpublished.isEmpty() ? "" : " It is in the unpublished change that writes the set, so one"
                    + " commit publishes both."));
        } catch (RuntimeException e) {
            if (unpublished.isEmpty()) {
                writer.rollback();
            }
            return KometActionResult.failed(input, "Could not add the name: " + e.getMessage());
        }
    }
}
