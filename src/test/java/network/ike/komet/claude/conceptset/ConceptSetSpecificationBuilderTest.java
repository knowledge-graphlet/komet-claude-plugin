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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.entity.graph.VertexIdentityTable;
import dev.ikm.tinkar.entity.graph.VertexIdentityWrite;
import dev.ikm.tinkar.entity.graph.adaptor.axiom.IdentityRule;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeGroup;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Difference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Membership;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Projection;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ValueFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationIdentityTable;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic.Shape;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The concept set specification adaptor layer (IKE-Network/ike-issues#1312), built on the example of
 * the plan {@code notes/plan-2026-12-09-ecl-editor.adoc}: clinical findings with a pulmonary valve
 * finding site and a stenosis morphology in one group.
 */
class ConceptSetSpecificationBuilderTest {

    private static final UUID NAMESPACE = UUID.fromString("9a4e2d61-7c3b-5f08-b1d6-3e5a7c9b0d24");

    @BeforeAll
    static void startStore() {
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
    }

    @AfterAll
    static void stopStore() {
        PrimitiveData.stop();
    }

    private static EntityProxy.Concept concept(String name) {
        return EntityProxy.Concept.make(name, UuidT5Generator.get(NAMESPACE, "concept-set-specification:" + name));
    }

    /** One attribute refinement under a parent: the attribute, and the descendants or self of a value. */
    private static AttributeRefinement refinement(ConceptSetSpecificationBuilder builder, ConceptSetSpecification parent,
                                                  String attribute, String value) {
        AttributeRefinement refinement = builder.attribute(parent);
        builder.concept(refinement, concept(attribute));
        builder.concept(builder.hierarchy(refinement, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), concept(value));
        return refinement;
    }

    /**
     * The plan's example:
     * {@code < Clinical finding : { Finding site = << Pulmonary valve structure, Associated morphology = << Stenosis }}.
     */
    private static ConceptSetSpecificationBuilder pulmonaryValveStenosis() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());
        builder.concept(builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF), concept("Clinical finding"));
        SetOperation inGroup = builder.and(builder.group(and));
        refinement(builder, inGroup, "Finding site", "Pulmonary valve structure");
        refinement(builder, inGroup, "Associated morphology", "Stenosis");
        return builder;
    }

    private static void refused(String expectedPart, Executable edit) {
        ConceptSetSpecificationRefusal refusal = assertThrows(ConceptSetSpecificationRefusal.class, edit);
        assertTrue(refusal.getMessage().contains(expectedPart),
                "expected the refusal to say \"" + expectedPart + "\", and it said: " + refusal.getMessage());
        assertFalse(refusal.getMessage().matches(".*-?\\d{6,}.*"), "a refusal names no nid: " + refusal.getMessage());
    }

    // ── Construction ──────────────────────────────────────────────────────────

    @Test
    void theExampleIsBuiltAndReadBackThroughItsAdaptors() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        assertEquals(List.of(), builder.completeness());
        DiTreeEntity tree = builder.asDiTree();
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(tree));
        assertEquals(14, tree.vertexMap().size(), "the fourteen vertices of the plan's tree");

        ConceptSetSpecification.Root root = ConceptSetSpecificationExpression.from(tree).root();
        SetOperation and = assertInstanceOf(SetOperation.class, root.expression().orElseThrow());
        assertTrue(and.and());
        assertEquals(2, and.operands().size());

        Hierarchy focus = assertInstanceOf(Hierarchy.class, and.operands().get(0));
        assertEquals(ConceptSetSpecificationSemantic.DESCENDANT_OF, focus.semantic());
        assertFalse(focus.upward());
        assertFalse(focus.oneLevel());
        assertFalse(focus.orSelf());
        ConceptReference finding = assertInstanceOf(ConceptReference.class, focus.operand().orElseThrow());
        assertEquals(concept("Clinical finding").nid(), finding.concept().orElseThrow().nid());

        AttributeGroup group = assertInstanceOf(AttributeGroup.class, and.operands().get(1));
        SetOperation inGroup = assertInstanceOf(SetOperation.class, group.operand().orElseThrow());
        assertEquals(2, inGroup.operands().size());
        AttributeRefinement site = assertInstanceOf(AttributeRefinement.class, inGroup.operands().get(0));
        ConceptReference attribute = assertInstanceOf(ConceptReference.class, site.attribute().orElseThrow());
        assertEquals(concept("Finding site").nid(), attribute.concept().orElseThrow().nid());
        Hierarchy value = assertInstanceOf(Hierarchy.class, site.value().orElseThrow());
        assertTrue(value.orSelf());
        assertEquals(concept("Pulmonary valve structure").nid(),
                ((ConceptReference) value.operand().orElseThrow()).concept().orElseThrow().nid());
        assertTrue(site.comparison().isEmpty());
        assertTrue(site.literal().isEmpty());
    }

    @Test
    void everyOtherKindOfVertexIsBuiltAndReadBack() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation or = builder.or(builder.root());
        assertFalse(or.and());

        Difference difference = builder.difference(or);
        builder.anyConcept(difference);
        builder.concept(builder.memberOf(difference), concept("Example reference set"));
        assertInstanceOf(ConceptSetSpecification.AnyConcept.class, difference.from().orElseThrow());
        Membership members = assertInstanceOf(Membership.class, difference.without().orElseThrow());
        assertFalse(members.yieldsReferenceSets());

        Membership containing = builder.referenceSetContaining(or);
        builder.concept(containing, concept("Asthma"));
        assertTrue(containing.yieldsReferenceSets());

        builder.concept(builder.topOf(or), concept("Lung disorder"));
        ConceptSetSpecification.Extreme bottom = builder.bottomOf(or);
        builder.concept(builder.hierarchy(bottom, ConceptSetSpecificationSemantic.PARENT_OR_SELF_OF), concept("Asthma"));
        assertFalse(bottom.top());
        Hierarchy parents = (Hierarchy) bottom.operand().orElseThrow();
        assertTrue(parents.upward() && parents.oneLevel() && parents.orSelf());

        AttributeRefinement strength = builder.attribute(or, KometConcept.GREATER_THAN_OR_EQUAL_TO, new BigDecimal("2.5"));
        builder.concept(strength, concept("Strength"));
        assertEquals(KometConcept.GREATER_THAN_OR_EQUAL_TO.nid(), strength.comparison().orElseThrow().nid());
        assertEquals(new BigDecimal("2.5"), strength.literal().orElseThrow());
        assertTrue(strength.value().isEmpty());

        AttributeCount count = builder.count(or, 1, 3);
        refinement(builder, count, "Finding site", "Lung structure");
        assertEquals(1, count.least().orElseThrow());
        assertEquals(3, count.greatest().orElseThrow());
        assertInstanceOf(AttributeRefinement.class, count.operand().orElseThrow());

        Projection projection = builder.projection(or);
        builder.concept(builder.hierarchy(projection, ConceptSetSpecificationSemantic.DESCENDANT_OF), concept("Fracture"));
        builder.concept(projection, concept("Finding site"));
        assertInstanceOf(Hierarchy.class, projection.source().orElseThrow());
        assertInstanceOf(ConceptReference.class, projection.attribute().orElseThrow());

        HistoryExtension history = builder.history(or, KometConcept.MINIMUM_HISTORY_PROFILE);
        builder.concept(history, concept("Asthma"));
        assertEquals(KometConcept.MINIMUM_HISTORY_PROFILE.nid(), history.profile().orElseThrow().nid());

        ValueFilter path = builder.filter(or, ConceptSetSpecificationSemantic.PATH_FILTER);
        builder.concept(builder.hierarchy(path, ConceptSetSpecificationSemantic.DESCENDANT_OF), concept("Clinical finding"));
        builder.concept(path, KernelConcept.DEVELOPMENT_PATH);
        assertInstanceOf(Hierarchy.class, path.filtered().orElseThrow());
        assertEquals(KernelConcept.DEVELOPMENT_PATH.nid(),
                ((ConceptReference) path.allowed().orElseThrow()).concept().orElseThrow().nid());

        Instant time = Instant.parse("2026-01-31T00:00:00Z");
        TimeFilter after = builder.timeFilter(or, KometConcept.GREATER_THAN, time);
        builder.anyConcept(after);
        assertEquals(KometConcept.GREATER_THAN.nid(), after.comparison().orElseThrow().nid());
        assertEquals(time, after.time().orElseThrow());

        assertEquals(List.of(), builder.completeness());
        DiTreeEntity tree = builder.asDiTree();
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(tree));
        assertEquals(10, ConceptSetSpecificationExpression.from(tree).root().expression().orElseThrow().children().size());
    }

    @Test
    void aBuiltTreeIsEditedAgainWithEveryIdentityKept() {
        DiTreeEntity first = pulmonaryValveStenosis().asDiTree();
        ConceptSetSpecificationBuilder again = new ConceptSetSpecificationBuilder(first);
        SetOperation and = (SetOperation) again.root().expression().orElseThrow();
        refinement(again, and, "Severity", "Severe");
        DiTreeEntity second = again.asDiTree();
        assertEquals(14, first.vertexMap().size(), "the tree handed in is left as it was");
        assertEquals(18, second.vertexMap().size());
        for (EntityVertex vertex : first.vertexMap()) {
            assertNotNull(second.vertex(vertex.asUuid()), "an earlier vertex is still there under its identity");
        }
    }

    // ── What a specification still needs ─────────────────────────────────────────

    @Test
    void aSpecificationUnderConstructionSaysWhatItStillNeeds() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        assertEquals(List.of("an expression"), builder.completeness());

        SetOperation and = builder.and(builder.root());
        assertEquals(List.of("at least two operands for Set AND"), builder.completeness());

        builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF);
        AttributeRefinement refinement = builder.attribute(and);
        assertEquals(List.of("the operand of Descendant of", "the attribute of an attribute refinement",
                "the value of an attribute refinement"), builder.completeness());

        builder.concept(refinement, concept("Finding site"));
        builder.setComparison(refinement, KometConcept.EQUAL_TO, 3);
        assertEquals(List.of("the operand of Descendant of"), builder.completeness(),
                "a compared literal stands where the value set would");

        builder.add(and, ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT);
        builder.add(and, ConceptSetSpecificationSemantic.TIME_FILTER);
        builder.difference(and);
        builder.filter(and, ConceptSetSpecificationSemantic.MODULE_FILTER);
        assertEquals(List.of("the operand of Descendant of",
                "the attribute refinement a count is over", "the least count of an attribute count refinement",
                "the set that Concept time filter filters", "the comparison and the time of Concept time filter",
                "the first set of Set difference, the one taken from",
                "the second set of Set difference, the one taken away",
                "the set that Concept module filter filters", "the values that Concept module filter allows"),
                builder.completeness());
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(builder.asDiTree()),
                "a specification under construction breaks no rule");
        assertNull(VertexIdentityWrite.shapeBreak(builder.asDiTree(), new ConceptSetSpecificationIdentityTable()),
                "and the write path takes it as an uncommitted version");
    }

    // ── Refusals ──────────────────────────────────────────────────────────────

    @Test
    void aVertexTakesNoMoreChildrenThanItsShapeAllows() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        refused("A specification has one expression", () -> builder.anyConcept(builder.root()));

        Hierarchy focus = (Hierarchy) and.operands().get(0);
        refused("Descendant of takes one operand", () -> builder.anyConcept(focus));
        ConceptReference finding = (ConceptReference) focus.operand().orElseThrow();
        refused("does not sit under Concept reference", () -> builder.anyConcept(finding));
        refused("does not sit under Any concept", () -> builder.concept(builder.anyConcept(and), concept("Asthma")));

        AttributeGroup group = (AttributeGroup) and.operands().get(1);
        SetOperation inGroup = (SetOperation) group.operand().orElseThrow();
        AttributeRefinement site = (AttributeRefinement) inGroup.operands().get(0);
        refused("An attribute refinement takes its attribute, then its value", () -> builder.anyConcept(site));

        Difference difference = builder.difference(and);
        builder.anyConcept(difference);
        builder.anyConcept(difference);
        refused("Set difference takes two sets", () -> builder.anyConcept(difference));

        ValueFilter status = builder.filter(and, ConceptSetSpecificationSemantic.STATUS_FILTER);
        builder.anyConcept(status);
        builder.concept(status, KernelConcept.INACTIVE_STATE);
        refused("Concept status filter takes the set it filters, then the values it allows",
                () -> builder.anyConcept(status));

        refused("A specification has one root", () -> builder.add(and, ConceptSetSpecificationSemantic.ROOT));
        refused("names its concept", () -> builder.add(and, ConceptSetSpecificationSemantic.CONCEPT_REFERENCE));
        refused("Set AND is not a hierarchy operator", () -> builder.hierarchy(and, ConceptSetSpecificationSemantic.SET_AND));
        refused("is not a filter on status, module or path",
                () -> builder.filter(and, ConceptSetSpecificationSemantic.TIME_FILTER));
    }

    @Test
    void onlyAttributeTestsStandInsideAGroup() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        AttributeGroup group = (AttributeGroup) and.operands().get(1);
        SetOperation inGroup = (SetOperation) group.operand().orElseThrow();

        refused("Inside an attribute group", () -> builder.concept(inGroup, concept("Asthma")));
        refused("Inside an attribute group", () -> builder.hierarchy(inGroup, ConceptSetSpecificationSemantic.DESCENDANT_OF));
        refused("Inside an attribute group", () -> builder.group(inGroup));
        SetOperation nested = builder.or(inGroup);
        refused("Inside an attribute group", () -> builder.group(nested));
        refused("Inside an attribute group", () -> builder.anyConcept(nested));
        builder.attribute(nested);
        builder.count(nested, 0, 0);

        AttributeGroup empty = builder.group(and);
        refused("Inside an attribute group", () -> builder.concept(empty, concept("Asthma")));
        refused("Inside an attribute group", () -> builder.group(empty));

        // A vertex moved or wrapped into a group is checked with everything beneath it.
        SetOperation outside = builder.or(and);
        builder.attribute(outside);
        builder.concept(outside, concept("Asthma"));
        refused("Inside an attribute group", () -> builder.move(outside, empty));
        refused("Inside an attribute group", () -> builder.wrap(outside, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP));
    }

    @Test
    void aCountIsOverOneAttributeRefinement() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        AttributeCount count = builder.count(builder.root(), 0, null);
        assertTrue(count.greatest().isEmpty(), "no greatest count is any number");
        refused("a count on an attribute group has no construct yet", () -> builder.group(count));
        refused("A count is over one attribute refinement", () -> builder.concept(count, concept("Asthma")));
        builder.attribute(count);
        refused("A count is over one attribute refinement", () -> builder.attribute(count));

        refused("A least count is zero or more", () -> builder.setCounts(count, -1, null));
        refused("A greatest count is not below the least count", () -> builder.setCounts(count, 2, 1));
        builder.setCounts(count, 2, 4);
        assertEquals(4, count.greatest().orElseThrow());
        builder.setCounts(count, 1, null);
        assertEquals(1, count.least().orElseThrow());
        assertTrue(count.greatest().isEmpty(), "the greatest count is taken away again");
    }

    @Test
    void anAttributeRefinementHasAValueSetOrAComparedLiteralNotBoth() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());

        AttributeRefinement withValue = refinement(builder, and, "Finding site", "Lung structure");
        refused("a value set or a compared literal, not both",
                () -> builder.setComparison(withValue, KometConcept.EQUAL_TO, 1));

        AttributeRefinement withLiteral = builder.attribute(and, KometConcept.EQUAL_TO, "PANADOL");
        builder.concept(withLiteral, concept("Trade name"));
        refused("a value set or a compared literal, not both", () -> builder.anyConcept(withLiteral));
        builder.clearComparison(withLiteral);
        assertTrue(withLiteral.comparison().isEmpty());
        assertTrue(withLiteral.literal().isEmpty());
        builder.anyConcept(withLiteral);
        assertTrue(withLiteral.value().isPresent(), "with the comparison gone it takes a value set");

        refused("A comparison is equal to", () -> builder.attribute(and, KometConcept.SET_AND, 1));
        refused("A comparison is equal to", () -> builder.attribute(and, null, 1));
        refused("A literal is an integer, a decimal, text, or true or false",
                () -> builder.attribute(and, KometConcept.EQUAL_TO, 2.5d));
        refused("A literal is an integer", () -> builder.attribute(and, KometConcept.EQUAL_TO, null));
        refused("Text and true or false compare by equal to only",
                () -> builder.attribute(and, KometConcept.LESS_THAN, "PANADOL"));
        refused("Text and true or false compare by equal to only",
                () -> builder.attribute(and, KometConcept.GREATER_THAN, Boolean.TRUE));
        builder.attribute(and, KometConcept.EQUAL_TO, Boolean.FALSE);
        builder.attribute(and, KometConcept.LESS_THAN, 250);
    }

    @Test
    void aProfileATimeAndAMeaningKeepToTheirKinds() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());

        refused("A history profile is the minimum", () -> builder.history(and, KometConcept.EQUAL_TO));
        HistoryExtension history = builder.history(and, null);
        assertTrue(history.profile().isEmpty());
        refused("A history profile is the minimum", () -> builder.setProfile(history, concept("Asthma")));
        builder.setProfile(history, KometConcept.MAXIMUM_HISTORY_PROFILE);
        assertEquals(KometConcept.MAXIMUM_HISTORY_PROFILE.nid(), history.profile().orElseThrow().nid());
        builder.setProfile(history, null);
        assertTrue(history.profile().isEmpty());

        refused("A filter on time compares with a time", () -> builder.timeFilter(and, KometConcept.EQUAL_TO, null));
        refused("A comparison is equal to", () -> builder.timeFilter(and, KometConcept.SET_OR, Instant.EPOCH));
        TimeFilter filter = builder.timeFilter(and, KometConcept.LESS_THAN, Instant.EPOCH);
        builder.setTime(filter, KometConcept.GREATER_THAN_OR_EQUAL_TO, Instant.parse("2021-01-31T00:00:00Z"));
        assertEquals(KometConcept.GREATER_THAN_OR_EQUAL_TO.nid(), filter.comparison().orElseThrow().nid());

        Hierarchy hierarchy = builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF);
        refused("Descendant of cannot become Set OR", () -> builder.changeMeaning(hierarchy, ConceptSetSpecificationSemantic.SET_OR));
    }

    @Test
    void anAdaptorOfAnotherTreeOrOfAReplacedViewIsRefused() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        ConceptSetSpecificationBuilder other = pulmonaryValveStenosis();
        refused("belongs to another tree", () -> builder.anyConcept(other.root()));

        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        ConceptSetSpecification group = and.operands().get(1);
        builder.remove(group);
        refused("a view this builder has since replaced", () -> builder.anyConcept(and));
    }

    // ── Edits ─────────────────────────────────────────────────────────────────

    @Test
    void changingAnOperatorOrAConceptIsAnUpdateOfOneVertex() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        Hierarchy focus = (Hierarchy) and.operands().get(0);
        ConceptReference finding = (ConceptReference) focus.operand().orElseThrow();
        UUID operator = focus.vertexUUID();
        UUID reference = finding.vertexUUID();

        builder.changeMeaning(focus, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF);
        builder.setConcept(finding, concept("Disease"));
        builder.changeMeaning(and, ConceptSetSpecificationSemantic.SET_OR);

        ConceptSetSpecificationExpression built = builder.build();
        Hierarchy changed = assertInstanceOf(Hierarchy.class, built.vertex(operator));
        assertEquals(ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF, changed.semantic());
        assertTrue(changed.orSelf());
        assertEquals(concept("Disease").nid(),
                assertInstanceOf(ConceptReference.class, built.vertex(reference)).concept().orElseThrow().nid());
        assertFalse(((SetOperation) built.root().expression().orElseThrow()).and());
        assertEquals(14, built.sourceGraph().vertexMap().size());
    }

    @Test
    void aVertexIsWrappedAndUnwrappedWithEveryIdentityKept() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        ConceptReference asthma = builder.concept(builder.root(), concept("Asthma"));
        UUID reference = asthma.vertexUUID();

        ConceptSetSpecification descendants = builder.wrap(asthma, ConceptSetSpecificationSemantic.DESCENDANT_OF);
        Hierarchy hierarchy = assertInstanceOf(Hierarchy.class, descendants);
        assertEquals(reference, hierarchy.operand().orElseThrow().vertexUUID(), "the concept stands beneath its operator");
        assertEquals(descendants.vertexUUID(), builder.root().expression().orElseThrow().vertexUUID());

        ConceptSetSpecification filtered = builder.wrap(descendants, ConceptSetSpecificationSemantic.STATUS_FILTER);
        builder.concept(filtered, KernelConcept.INACTIVE_STATE);
        ValueFilter filter = assertInstanceOf(ValueFilter.class, builder.root().expression().orElseThrow());
        assertEquals(descendants.vertexUUID(), filter.filtered().orElseThrow().vertexUUID());
        assertEquals(List.of(), builder.completeness());
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(builder.asDiTree()));

        refused("can be taken away only when one vertex stands beneath it", () -> builder.unwrap(filter));
        ConceptSetSpecification again = builder.unwrap(builder.expression().vertex(descendants.vertexUUID()));
        assertEquals(reference, again.vertexUUID(), "the operator is gone and the concept stands in its place");
        assertEquals(ConceptSetSpecificationSemantic.CONCEPT_REFERENCE,
                ((ValueFilter) builder.root().expression().orElseThrow()).filtered().orElseThrow().semantic());

        refused("takes nothing beneath it", () -> builder.wrap(again, ConceptSetSpecificationSemantic.ANY_CONCEPT));
        refused("stands under nothing", () -> builder.wrap(builder.root(), ConceptSetSpecificationSemantic.SET_AND));
        refused("cannot be taken away", () -> builder.unwrap(builder.root()));
    }

    @Test
    void anAttributeRefinementBecomesAGroupOfOneAndMovesBetweenSets() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        AttributeRefinement severity = refinement(builder, and, "Severity", "Severe");
        UUID moved = severity.vertexUUID();
        UUID target = ((AttributeGroup) and.operands().get(1)).operand().orElseThrow().vertexUUID();

        ConceptSetSpecification inPlace = builder.move(severity, builder.expression().vertex(target));
        assertEquals(moved, inPlace.vertexUUID());
        SetOperation inGroup = (SetOperation) builder.expression().vertex(target);
        assertEquals(3, inGroup.operands().size());
        assertEquals(moved, inGroup.operands().get(2).vertexUUID(), "a moved vertex is the last child of its new parent");
        assertEquals(2, ((SetOperation) builder.root().expression().orElseThrow()).operands().size());

        refused("cannot be moved beneath itself",
                () -> builder.move(builder.expression().vertex(target), builder.expression().vertex(moved)));
        refused("cannot be moved", () -> builder.move(builder.root(), builder.expression().vertex(target)));

        ConceptSetSpecification outside = builder.move(builder.expression().vertex(moved),
                builder.root().expression().orElseThrow());
        ConceptSetSpecification group = builder.wrap(outside, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP);
        assertEquals(moved, assertInstanceOf(AttributeGroup.class, group).operand().orElseThrow().vertexUUID());
        assertEquals(List.of(), builder.completeness());
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(builder.asDiTree()));
    }

    @Test
    void aVertexIsRemovedWithEverythingBeneathIt() {
        ConceptSetSpecificationBuilder builder = pulmonaryValveStenosis();
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        UUID focus = and.operands().get(0).vertexUUID();
        ConceptSetSpecification.Root root = builder.remove(and.operands().get(1));
        DiTreeEntity tree = builder.asDiTree();
        assertEquals(4, tree.vertexMap().size(), "the root, the Set AND, the descendant of and its concept");
        assertEquals(focus, ((SetOperation) root.expression().orElseThrow()).operands().get(0).vertexUUID());
        assertEquals(List.of("at least two operands for Set AND"), builder.completeness());
        refused("cannot be removed from its own tree", () -> builder.remove(builder.root()));
    }

    // ── Whole trees, and identity ─────────────────────────────────────────────

    @Test
    void aTreeThisBuilderDidNotBuildIsCheckedWhole() {
        assertEquals(List.of("A concept set specification tree has a root"), ConceptSetSpecificationBuilder.wellFormedness(null));

        DiTreeEntity.Builder notOurs = DiTreeEntity.builder();
        EntityVertex and = EntityVertex.make(UUID.randomUUID(), ConceptSetSpecificationSemantic.SET_AND.nid);
        notOurs.addVertex(and);
        notOurs.setRoot(and);
        assertEquals(List.of("A concept set specification tree's root is a concept set specification root"),
                ConceptSetSpecificationBuilder.wellFormedness(notOurs.build()));

        // A root with two expressions, a group with a concept in it, a count over a group, a
        // concept reference that names nothing, and a comparison with no literal.
        DiTreeEntity.Builder broken = DiTreeEntity.builder();
        EntityVertex root = vertex(broken, ConceptSetSpecificationSemantic.ROOT, -1);
        broken.setRoot(root);
        EntityVertex group = vertex(broken, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP, root.vertexIndex());
        vertex(broken, ConceptSetSpecificationSemantic.CONCEPT_REFERENCE, group.vertexIndex());
        EntityVertex count = vertex(broken, ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT, root.vertexIndex());
        count.putUncommittedProperty(KometConcept.LEAST_COUNT.nid(), 3);
        count.putUncommittedProperty(KometConcept.GREATEST_COUNT.nid(), 2);
        count.commitProperties();
        vertex(broken, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP, count.vertexIndex());
        EntityVertex refinement = vertex(broken, ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT, root.vertexIndex());
        refinement.putUncommittedProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(),
                EntityProxy.Concept.make(KometConcept.EQUAL_TO));
        refinement.commitProperties();

        List<String> rules = ConceptSetSpecificationBuilder.wellFormedness(broken.build());
        assertEquals(6, rules.size(), rules.toString());
        assertTrue(rules.get(0).startsWith("A specification has one expression"), rules.get(0));
        assertTrue(rules.get(0).endsWith("this one has 3"), rules.get(0));
        assertTrue(rules.get(1).startsWith("Inside an attribute group"), rules.get(1));
        assertEquals("A concept reference names its concept", rules.get(2));
        assertTrue(rules.get(3).contains("a count on an attribute group has no construct yet"), rules.get(3));
        assertEquals("A greatest count is not below the least count", rules.get(4));
        assertEquals("An attribute refinement that compares has both a comparison and a literal", rules.get(5));
        for (String rule : rules) {
            assertFalse(rule.matches(".*-?\\d{6,}.*"), "a broken rule names no nid: " + rule);
        }
    }

    private static EntityVertex vertex(DiTreeEntity.Builder builder, ConceptSetSpecificationSemantic semantic, int parentIndex) {
        EntityVertex vertex = EntityVertex.make(UUID.randomUUID(), semantic.nid);
        builder.addVertex(vertex);
        if (parentIndex >= 0) {
            builder.addEdge(vertex.vertexIndex(), parentIndex);
        }
        return vertex;
    }

    @Test
    void theIdentityTableCoversEveryMeaningAndIsFoundForASpecificationTree() {
        ConceptSetSpecificationIdentityTable table = new ConceptSetSpecificationIdentityTable();
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            assertTrue(table.covers(semantic.nid), semantic.name());
            IdentityRule rule = table.rule(semantic.nid);
            assertNotNull(rule, semantic.name());
            assertEquals(semantic.shape.ordered(), rule.successors() == IdentityRule.Successors.ORDERED, semantic.name());
            assertEquals(semantic.isLeaf(), rule.successors() == IdentityRule.Successors.NONE, semantic.name());
            assertEquals(semantic.shape == Shape.SET, rule.successors() == IdentityRule.Successors.OPERANDS, semantic.name());
        }
        assertFalse(table.covers(KernelConcept.DEFINITION_ROOT.nid()), "an EL++ definition is not this table's");
        DiTreeEntity tree = pulmonaryValveStenosis().asDiTree();
        assertInstanceOf(ConceptSetSpecificationIdentityTable.class, VertexIdentityTable.forTree(tree).orElseThrow(),
                "the specification's own root keeps its trees apart from an EL++ definition's");
        assertNull(VertexIdentityWrite.shapeBreak(tree, table), "the write path takes the tree's shape");
    }

    @Test
    void everyMeaningIsAVertexMeaningOnceAndAHierarchyOperatorIsFoundByWhatItDoes() {
        long distinct = java.util.Arrays.stream(ConceptSetSpecificationSemantic.values()).mapToLong(s -> s.nid).distinct().count();
        assertEquals(ConceptSetSpecificationSemantic.values().length, distinct, "no two meanings share a concept");
        assertEquals(27, ConceptSetSpecificationSemantic.values().length,
                "the starter set's twenty-six vertex meanings, twenty-four of them bound to ECL, and the kernel's"
                        + " concept reference");
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            assertEquals(semantic, ConceptSetSpecificationSemantic.get(semantic.nid));
            assertFalse(semantic.describe().contains("("), semantic.describe());
            if (semantic.shape == Shape.HIERARCHY) {
                assertEquals(semantic, ConceptSetSpecificationSemantic.hierarchy(semantic.upward, semantic.oneLevel, semantic.orSelf));
            }
        }
        assertNotEquals(ConceptSetSpecificationSemantic.CHILD_OF,
                ConceptSetSpecificationSemantic.hierarchy(false, false, false), "a child is one level, a descendant any");
        assertFalse(ConceptSetSpecificationSemantic.covers(KernelConcept.DEFINITION_ROOT.nid()));
    }
}
