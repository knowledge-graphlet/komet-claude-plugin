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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.adaptor.axiom.LogicalAxiom;
import dev.ikm.tinkar.entity.graph.adaptor.axiom.LogicalExpression;
import dev.ikm.tinkar.terms.KernelConcept;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The attributes of one concept, as an attribute refinement tests them: read from the concept's
 * inferred EL++ definition (IKE-Network/ike-issues#1445).
 *
 * <p>An attribute is an existential restriction, the only kind ECL's refinement speaks of, or a
 * concrete value stated with equal to. An attribute in a role group belongs to its group; the
 * others stand alone. A universal restriction, an interval and a property chain are not
 * attributes here.
 *
 * @param ungrouped the attributes outside any role group
 * @param groups    the role groups, each with its attributes
 */
record ConceptDefinition(List<Attribute> ungrouped, List<List<Attribute>> groups) {

    /** The definition of a concept that has none under the view. */
    static final ConceptDefinition NONE = new ConceptDefinition(List.of(), List.of());

    /**
     * One attribute of a concept.
     *
     * @param typeNid the attribute's name
     * @param values  the concepts it has as its value; empty for a concrete value
     * @param literal the concrete value, a number, text, or true or false; null for a concept value
     */
    record Attribute(long typeNid, List<Long> values, Object literal) {

        boolean concrete() {
            return literal != null;
        }
    }

    /** @return every attribute, in a group or not */
    List<Attribute> all() {
        if (groups.isEmpty()) {
            return ungrouped;
        }
        List<Attribute> all = new ArrayList<>(ungrouped);
        groups.forEach(all::addAll);
        return all;
    }

    /**
     * Reads a concept's attributes from its definition tree.
     *
     * @param tree an EL++ definition
     * @return the attributes its necessary and sufficient sets state
     */
    static ConceptDefinition read(DiTreeEntity tree) {
        // A concept defined by a sufficient set and a necessary set may state an attribute in both.
        Set<Attribute> ungrouped = new LinkedHashSet<>();
        Set<List<Attribute>> groups = new LinkedHashSet<>();
        for (LogicalAxiom.LogicalSet set : new LogicalExpression(tree).definitionRoot().sets()) {
            if (set instanceof LogicalAxiom.LogicalSet.NecessarySet
                    || set instanceof LogicalAxiom.LogicalSet.SufficientSet) {
                for (LogicalAxiom.Atom.Connective connective : set.elements()) {
                    collect(connective, ungrouped, groups);
                }
            }
        }
        return new ConceptDefinition(List.copyOf(ungrouped), List.copyOf(groups));
    }

    private static void collect(LogicalAxiom.Atom.Connective connective, Set<Attribute> ungrouped,
                                Set<List<Attribute>> groups) {
        for (LogicalAxiom.Atom atom : connective.elements()) {
            switch (atom) {
                case LogicalAxiom.Atom.TypedAtom.Role role when existential(role)
                        && role.type().nid() == KernelConcept.ROLE_GROUP.nid() -> {
                    Set<Attribute> group = new LinkedHashSet<>();
                    if (role.restriction() instanceof LogicalAxiom.Atom.Connective inGroup) {
                        collect(inGroup, group, groups);
                    } else {
                        attribute(role.restriction()).ifPresent(group::add);
                    }
                    if (!group.isEmpty()) {
                        groups.add(List.copyOf(group));
                    }
                }
                case LogicalAxiom.Atom.Connective nested -> collect(nested, ungrouped, groups);
                default -> attribute(atom).ifPresent(ungrouped::add);
            }
        }
    }

    private static Optional<Attribute> attribute(LogicalAxiom.Atom atom) {
        return switch (atom) {
            case LogicalAxiom.Atom.TypedAtom.Role role when existential(role) ->
                    Optional.of(new Attribute(role.type().nid(), values(role.restriction()), null));
            case LogicalAxiom.Atom.TypedAtom.Feature feature when feature.literal() != null
                    && feature.concreteDomainOperator().nid() == KernelConcept.EQUAL_TO.nid() ->
                    Optional.of(new Attribute(feature.type().nid(), List.of(), feature.literal()));
            default -> Optional.empty();
        };
    }

    /** The concepts a restriction names: one, or each concept of a conjunction. */
    private static List<Long> values(LogicalAxiom.Atom restriction) {
        List<Long> values = new ArrayList<>();
        switch (restriction) {
            case LogicalAxiom.Atom.ConceptAxiom concept -> values.add(concept.concept().nid());
            case LogicalAxiom.Atom.Connective connective -> {
                for (LogicalAxiom.Atom element : connective.elements()) {
                    if (element instanceof LogicalAxiom.Atom.ConceptAxiom concept) {
                        values.add(concept.concept().nid());
                    }
                }
            }
            default -> {
            }
        }
        return List.copyOf(values);
    }

    private static boolean existential(LogicalAxiom.Atom.TypedAtom.Role role) {
        return role.roleOperator().nid() == KernelConcept.EXISTENTIAL_RESTRICTION.nid();
    }
}
