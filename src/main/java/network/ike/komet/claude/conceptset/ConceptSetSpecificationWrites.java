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

import dev.ikm.komet.actions.KometActionInput;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.StampNames;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What the actions that write a concept set share, and what their callers ask before a run:
 * reading the tree an input carries, refusing a tree that is not a well-formed specification,
 * finding the specification a concept has, and saying which concepts name a set and what each is
 * called (IKE-Network/ike-issues#1445).
 */
public final class ConceptSetSpecificationWrites {

    private ConceptSetSpecificationWrites() {
    }

    /**
     * @param input a run's input
     * @return the specification's tree, when the input's one further field is one
     */
    static Optional<DiTreeEntity> tree(KometActionInput input) {
        if (input.fields().size() == 1 && input.fields().getFirst() instanceof DiTreeEntity tree) {
            return Optional.of(tree);
        }
        return Optional.empty();
    }

    /**
     * @param tree a specification's tree
     * @return why the tree is not a well-formed specification, as one message naming every rule
     *         it breaks; empty when it is well formed
     */
    static Optional<String> notWellFormed(DiTreeEntity tree) {
        List<String> broken = ConceptSetSpecificationBuilder.wellFormedness(tree);
        if (broken.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("The tree is not a well-formed concept set specification: " + String.join("; ", broken) + ".");
    }

    /**
     * @param tree a well-formed specification's tree
     * @return what the specification still needs before it selects concepts, as the end of a
     *         message; empty when it is complete
     */
    static String stillNeeds(DiTreeEntity tree) {
        List<String> missing = new ConceptSetSpecificationBuilder(tree).completeness();
        return missing.isEmpty() ? "" : " It is not complete yet. It still needs: " + String.join("; ", missing) + ".";
    }

    /**
     * @param semantic a specification's semantic
     * @param view     the view
     * @return the latest version the view sees, empty when it sees none, and when the semantic has
     *         no version left: a discarded version is withdrawn, so a specification whose only
     *         version was discarded has none
     */
    static Optional<SemanticEntityVersion> head(SemanticEntity<?> semantic, ViewCalculator view) {
        if (semantic.versions().isEmpty()) {
            return Optional.empty();
        }
        // Not from the view's cache of latest versions: a subscriber of the store empties that, no
        // sooner than any other subscriber hears of a change, and a specification is read here right
        // after its edit is published or discarded.
        Latest<SemanticEntityVersion> latest = view.latestNoCache(semantic.nid());
        return latest.isPresent() ? Optional.of(latest.get()) : Optional.empty();
    }

    /**
     * The specification of the set a concept names. A concept has one; were a knowledge base to
     * have more, from a source that wrote its own, the first the view sees is the one read.
     *
     * @param concept the nid of the concept that names the set
     * @param view    the view
     * @return the latest version of the concept's specification that the view sees, empty when
     *         the concept has none there
     */
    public static Optional<SemanticEntityVersion> specificationOf(long concept, ViewCalculator view) {
        return EntityService.get()
                .semanticsForComponentOfPattern(concept, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid())
                .toList().stream()
                .map(semantic -> head(semantic, view))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /**
     * @param head   the latest version of a specification the view sees
     * @param author the nid of the author who would edit it
     * @param view   the view, for the name of whoever's edit is waiting
     * @return why the author cannot edit the specification now, when the version is someone
     *         else's edit waiting to be published; empty when it is published or the author's own
     */
    public static Optional<String> waitingOn(SemanticEntityVersion head, long author, ViewCalculator view) {
        if (!head.uncommitted() || head.stamp().authorNid() == author) {
            return Optional.empty();
        }
        return Optional.of("An edit of this specification by " + StampNames.name(view, head.stamp().authorNid())
                + " is waiting to be published; it is published or discarded in Unpublished Changes before anyone"
                + " else edits the specification.");
    }

    /**
     * @param version a version of a specification's semantic
     * @return the specification's tree, the pattern's one field
     */
    public static DiTreeEntity treeOf(SemanticEntityVersion version) {
        return (DiTreeEntity) version.fieldValues().get(0);
    }

    /**
     * The identity of a concept's specification, derived from the concept's as a starter-set
     * component's is: one specification for each concept.
     *
     * @param concept the concept that names the set
     * @return the public id of its specification's semantic
     */
    static PublicId specificationId(PublicId concept) {
        return LocalConcepts.derived(concept, "concept-set-specification");
    }

    /**
     * Whether a concept was made to name a set: its stated definition says it is a kind of
     * Concept set. The stated definition is read, so a concept just written is found before the
     * reasoner has run.
     *
     * @param concept the nid of a concept
     * @param view    the view
     * @return true when the concept's stated definition gives Concept set as what it is a kind of
     */
    public static boolean isConceptSet(long concept, ViewCalculator view) {
        if (!PrimitiveData.get().hasPublicId(IkeConcept.CONCEPT_SET.publicId())) {
            // a knowledge base made before the starter set had Concept set
            return false;
        }
        Latest<DiTreeEntity> stated = view.getAxiomTreeForEntity(concept, PremiseType.STATED);
        if (!stated.isPresent()) {
            return false;
        }
        DiTreeEntity tree = stated.get();
        long conceptSet = IkeConcept.CONCEPT_SET.nid();
        for (EntityVertex set : conjuncts(tree, tree.root())) {
            long meaning = set.getMeaningNid();
            if (meaning != KernelConcept.NECESSARY_SET.nid() && meaning != KernelConcept.SUFFICIENT_SET.nid()) {
                continue;
            }
            for (EntityVertex conjunct : conjuncts(tree, set)) {
                if (conjunct.getMeaningNid() == KernelConcept.CONCEPT_REFERENCE.nid()) {
                    ConceptFacade parent = conjunct.propertyFast(KernelConcept.CONCEPT_REFERENCE);
                    if (parent.nid() == conceptSet) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** The vertices under a vertex, with the vertices under an And in place of the And. */
    private static List<EntityVertex> conjuncts(DiTreeEntity tree, EntityVertex vertex) {
        List<EntityVertex> out = new ArrayList<>();
        for (EntityVertex child : tree.successors(vertex)) {
            if (child.getMeaningNid() == KernelConcept.AND.nid()) {
                out.addAll(tree.successors(child).castToList());
            } else {
                out.add(child);
            }
        }
        return out;
    }

    /**
     * Whether a concept names a set: it has a concept set specification under the view, or it was
     * made to name one.
     *
     * @param concept the nid of a concept
     * @param view    the view
     * @return true when the concept names a set
     */
    public static boolean namesASet(long concept, ViewCalculator view) {
        return specificationOf(concept, view).isPresent() || isConceptSet(concept, view);
    }

    /**
     * The concepts that name a set under the view: every concept with a concept set
     * specification the view sees, published or waiting to be published. The specifications are
     * read from the store and not from the hierarchy, so a set made a moment ago is here before
     * the reasoner has run.
     *
     * @param view the view
     * @return the nids of the concepts, in no order
     */
    public static Set<Long> sets(ViewCalculator view) {
        Set<Long> named = new LinkedHashSet<>();
        if (!PrimitiveData.get().hasPublicId(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId())) {
            return named;
        }
        List<SemanticEntity<?>> specifications = new ArrayList<>();
        EntityService.get().forEachSemanticOfPattern(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(), specifications::add);
        for (SemanticEntity<?> specification : specifications) {
            long concept = specification.referencedComponentNid();
            if (head(specification, view).filter(version -> version.state() == State.ACTIVE).isPresent()
                    && EntityHandle.get(concept).orNull() instanceof ConceptEntity<?>) {
                named.add(concept);
            }
        }
        return named;
    }

    /**
     * The set a name is the name of, among the concepts that name a set under the view. A name
     * is compared without regard to case, against every name of each set.
     *
     * @param name a name
     * @param view the view
     * @return the nids of the concepts that name a set and go by that name: none, one, or, when
     *         two sets share a name, more
     */
    public static List<Long> setsNamed(String name, ViewCalculator view) {
        if (name == null || name.isBlank()) {
            return List.of();
        }
        String wanted = name.strip();
        List<Long> found = new ArrayList<>();
        for (long concept : sets(view)) {
            if (names(EntityProxy.Concept.make(concept), view).stream().anyMatch(wanted::equalsIgnoreCase)) {
                found.add(concept);
            }
        }
        return found;
    }

    /**
     * What a concept is called under the view: the texts of its active fully qualified name and
     * regular names, each once. The fully qualified name is first, and the regular names follow in
     * the order of the alphabet, so the order is the same however the store keeps them.
     *
     * @param concept the concept
     * @param view    the view
     * @return the names
     */
    public static List<String> names(EntityFacade concept, ViewCalculator view) {
        Latest<PatternEntityVersion> description = view.latest(KernelPattern.DESCRIPTION_PATTERN.nid());
        if (!description.isPresent()) {
            return List.of();
        }
        int text = description.get().indexForMeaning(KernelConcept.TEXT_FOR_DESCRIPTION.nid());
        int type = description.get().indexForMeaning(KernelConcept.DESCRIPTION_TYPE.nid());
        List<String> qualified = new ArrayList<>();
        List<String> regular = new ArrayList<>();
        for (SemanticEntity<SemanticEntityVersion> semantic : EntityService.get()
                .semanticsForComponentOfPattern(concept.nid(), KernelPattern.DESCRIPTION_PATTERN.nid()).toList()) {
            Optional<SemanticEntityVersion> head = head(semantic, view);
            if (head.isEmpty() || head.get().state() != State.ACTIVE) {
                continue;
            }
            if (!(head.get().fieldValues().get(type) instanceof EntityFacade kind)) {
                continue;
            }
            String name = String.valueOf(head.get().fieldValues().get(text));
            if (kind.nid() == KernelConcept.FULLY_QUALIFIED_NAME_DESCRIPTION_TYPE.nid()) {
                qualified.add(name);
            } else if (kind.nid() == KernelConcept.REGULAR_NAME_DESCRIPTION_TYPE.nid()) {
                regular.add(name);
            }
        }
        Comparator<String> alphabet = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());
        qualified.sort(alphabet);
        regular.sort(alphabet);
        Set<String> names = new LinkedHashSet<>(qualified);
        names.addAll(regular);
        return List.copyOf(names);
    }
}
