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
package network.ike.komet.claude.anf;

import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.anf.model.AnfExpression;
import network.ike.komet.claude.anf.model.AnfExpressionBuilder;
import network.ike.komet.claude.anf.model.AnfProvisional;
import network.ike.komet.claude.anf.model.AnfRefusal;
import network.ike.komet.claude.anf.model.AnfSemantic;
import network.ike.komet.claude.anf.model.AnfStatement.Attribute;
import network.ike.komet.claude.anf.model.AnfStatement.Context;
import network.ike.komet.claude.anf.model.AnfStatement.Root;
import network.ike.komet.claude.tools.GraphTools;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The {@link AnfStatement} record as a projection of the statement tree, in both directions
 * (IKE-Network/ike-issues#1312): {@link #toTree} writes a record through the
 * {@link AnfExpressionBuilder}, so every rule the tree holds is checked, and {@link #fromTree}
 * reads a tree back into the record the narrative lift, its card and the {@code [anf]} codec
 * already know. The lift's {@code emit_anf} sink passes each statement through both, so what it
 * records is what the tree holds.
 *
 * <p><b>What the record cannot say is refused, never dropped.</b> The record carries every axis
 * the structural definition names but one: the envelope (topic, subject of information, subject of
 * record, authors, statement time), the circumstance with all its attributes, and a measure's
 * resolution. It has no identity for another statement, so a tree holding associated statements
 * is refused by {@link #fromTree} with that named, as is a composed topic or author role (the
 * record's topic is one concept, and the editor's promotion to a complex concept is the path back
 * to one), so a lossy read never masquerades as a round trip. Participants and roles have no
 * provisional form in the tree, so {@link #toTree} refuses one that is not grounded.
 *
 * <p>A grounded attribute value becomes a concept reference by its public id; reading back needs
 * a {@link Grounding} that answers a concept's identifier and label from the live store, which
 * {@link #grounding(ViewCalculator)} supplies from a view. Candidates and clarifications travel as
 * the tree's provisional properties, verbatim.
 */
public final class AnfProjection {

    private AnfProjection() {
    }

    /**
     * Answers the grounded value of a concept the tree references: its identifier and label from
     * the live store, the record's view-derived parts.
     */
    @FunctionalInterface
    public interface Grounding {
        /**
         * @param concept a concept a tree vertex references
         * @return its grounded value, or null when the store does not know it
         */
        AnfValue.Grounded ground(ConceptFacade concept);
    }

    /**
     * The grounding a view supplies.
     *
     * @param view the view calculator
     * @return a grounding through {@link GraphTools#groundedOf}
     */
    public static Grounding grounding(ViewCalculator view) {
        Objects.requireNonNull(view, "view");
        return concept -> GraphTools.groundedOf(view, concept.nid());
    }

    /**
     * Passes a record through the tree and back: what the lift records is what the tree holds.
     *
     * @param statement the record
     * @param grounding the grounding for reading back
     * @return the record as the tree holds it
     * @throws AnfRefusal if the builder refuses the statement
     */
    public static AnfStatement through(AnfStatement statement, Grounding grounding) {
        return fromTree(toTree(statement), grounding);
    }

    // ── Record to tree ────────────────────────────────────────────────────────

    /**
     * Writes a record as a statement tree through the builder.
     *
     * @param statement the record
     * @return the tree, for the ANF statement pattern's field
     * @throws AnfRefusal if the builder refuses the statement
     */
    public static DiTreeEntity toTree(AnfStatement statement) {
        Objects.requireNonNull(statement, "statement");
        ConceptFacade kind = kindOf(statement.statementType());
        AnfExpressionBuilder builder = new AnfExpressionBuilder(kind);
        Context context = builder.context();
        builder.conceptReference(context, AnfSemantic.STATEMENT_TYPE, kind);
        expressionAttribute(builder, context, AnfSemantic.TOPIC, statement.topic());
        expressionAttribute(builder, context, AnfSemantic.SUBJECT_OF_INFORMATION, statement.subjectOfInformation());
        if (statement.subjectOfRecord() != null) {
            participantAttribute(builder, context, AnfSemantic.SUBJECT_OF_RECORD, statement.subjectOfRecord());
        }
        for (AnfStatement.Participant author : statement.authors()) {
            builder.author(context, grounded(author.participant(), AnfSemantic.AUTHOR),
                    author.role() == null ? null
                            : AnfExpressionBuilder.singleConceptExpression(grounded(author.role(), AnfSemantic.AUTHOR)));
        }
        measureAttribute(builder, context, AnfSemantic.STATEMENT_TIME, statement.statementTime());

        switch (statement.circumstance()) {
            case Circumstance.Performance p -> {
                var performance = (network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Performance)
                        builder.circumstance();
                measureAttribute(builder, performance, AnfSemantic.TIMING, p.timing());
                for (AnfValue purpose : p.purpose()) {
                    expressionAttribute(builder, performance, AnfSemantic.PURPOSE, purpose);
                }
                conceptAttribute(builder, performance, AnfSemantic.DISPOSITION, p.disposition());
                measureAttribute(builder, performance, AnfSemantic.RESULT, p.result());
                conceptAttribute(builder, performance, AnfSemantic.HEALTH_RISK, p.healthRisk());
                measureAttribute(builder, performance, AnfSemantic.NORMAL_RANGE, p.normalRange());
                conceptAttribute(builder, performance, AnfSemantic.BODY_SITE, p.bodySite());
                conceptAttribute(builder, performance, AnfSemantic.METHOD, p.method());
                conceptAttribute(builder, performance, AnfSemantic.LATERALITY, p.laterality());
                conceptAttribute(builder, performance, AnfSemantic.DEVICE, p.device());
                conceptAttribute(builder, performance, AnfSemantic.APPROACH, p.approach());
                conceptAttribute(builder, performance, AnfSemantic.SPECIMEN_TYPE, p.specimenType());
                conceptAttribute(builder, performance, AnfSemantic.SPECIMEN_SOURCE_SITE, p.specimenSourceSite());
                conceptAttribute(builder, performance, AnfSemantic.PLACE_OF_SERVICE, p.placeOfService());
                for (AnfStatement.Participant participant : p.participants()) {
                    participantAttribute(builder, performance, AnfSemantic.PARTICIPANT, participant);
                }
            }
            case Circumstance.Request r -> {
                var request = (network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Request)
                        builder.circumstance();
                measureAttribute(builder, request, AnfSemantic.TIMING, r.timing());
                for (AnfValue purpose : r.purpose()) {
                    expressionAttribute(builder, request, AnfSemantic.PURPOSE, purpose);
                }
                conceptAttribute(builder, request, AnfSemantic.PRIORITY, r.priority());
                measureAttribute(builder, request, AnfSemantic.REQUESTED_RESULT, r.requestedResult());
                if (r.repetition() != null) {
                    Attribute.Repetition repetition = builder.repetition(request);
                    measureAttribute(builder, repetition, AnfSemantic.PERIOD_START, r.repetition().periodStart());
                    measureAttribute(builder, repetition, AnfSemantic.PERIOD_DURATION, r.repetition().periodDuration());
                    measureAttribute(builder, repetition, AnfSemantic.EVENT_SEPARATION, r.repetition().eventSeparation());
                    measureAttribute(builder, repetition, AnfSemantic.EVENT_DURATION, r.repetition().eventDuration());
                    measureAttribute(builder, repetition, AnfSemantic.EVENT_FREQUENCY, r.repetition().eventFrequency());
                }
                for (AnfValue trigger : r.conditionalTrigger()) {
                    conceptAttribute(builder, request, AnfSemantic.CONDITIONAL_TRIGGER, trigger);
                }
                conceptAttribute(builder, request, AnfSemantic.METHOD, r.method());
                conceptAttribute(builder, request, AnfSemantic.DISPOSITION, r.disposition());
                conceptAttribute(builder, request, AnfSemantic.DEVICE, r.device());
                conceptAttribute(builder, request, AnfSemantic.BODY_SITE, r.bodySite());
                conceptAttribute(builder, request, AnfSemantic.LATERALITY, r.laterality());
                conceptAttribute(builder, request, AnfSemantic.PLACE_OF_SERVICE, r.placeOfService());
                conceptAttribute(builder, request, AnfSemantic.SPECIMEN_TYPE, r.specimenType());
                conceptAttribute(builder, request, AnfSemantic.SPECIMEN_SOURCE_SITE, r.specimenSourceSite());
                for (AnfStatement.Participant participant : r.participants()) {
                    participantAttribute(builder, request, AnfSemantic.PARTICIPANT, participant);
                }
            }
            case Circumstance.Narrative n -> {
                var narrative = (network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Narrative)
                        builder.circumstance();
                measureAttribute(builder, narrative, AnfSemantic.TIMING, n.timing());
                for (AnfValue purpose : n.purpose()) {
                    expressionAttribute(builder, narrative, AnfSemantic.PURPOSE, purpose);
                }
                builder.narrativeText(narrative, n.text());
                conceptAttribute(builder, narrative, AnfSemantic.PLACE_OF_SERVICE, n.placeOfService());
            }
        }
        return builder.asDiTree();
    }

    private static ConceptFacade kindOf(AnfStatement.Type type) {
        return switch (type) {
            case PERFORMANCE -> IkeConcept.PERFORMANCE_CIRCUMSTANCE;
            case REQUEST -> IkeConcept.REQUEST_CIRCUMSTANCE;
            case NARRATIVE -> IkeConcept.NARRATIVE_CIRCUMSTANCE;
        };
    }

    /** A grounded attribute value as the concept the tree references, by its public id. */
    static ConceptFacade concept(AnfValue.Grounded grounded) {
        return EntityProxy.Concept.make(grounded.label(), PublicIds.of(grounded.publicId().split(",")));
    }

    private static AnfProvisional provisional(AnfValue value) {
        return switch (value) {
            case AnfValue.Grounded grounded -> throw new IllegalArgumentException("A grounded value is not provisional");
            case AnfValue.Candidate c -> new AnfProvisional.Candidate(c.provisionalLabel(), c.text(),
                    c.disposition().name(), c.nearestMatches());
            case AnfValue.Clarify c -> new AnfProvisional.Clarification(c.field(), c.question());
        };
    }

    private static void conceptAttribute(AnfExpressionBuilder builder, network.ike.komet.claude.anf.model.AnfStatement parent,
                                    AnfSemantic attribute, AnfValue value) {
        if (value == null) {
            return;
        }
        if (value instanceof AnfValue.Grounded grounded) {
            builder.conceptReference(parent, attribute, concept(grounded));
        } else {
            builder.provisionalConceptReference(parent, attribute, provisional(value));
        }
    }

    private static void participantAttribute(AnfExpressionBuilder builder,
                                             network.ike.komet.claude.anf.model.AnfStatement parent,
                                             AnfSemantic attribute, AnfStatement.Participant participant) {
        builder.participant(parent, attribute, grounded(participant.participant(), attribute),
                participant.role() == null ? null : grounded(participant.role(), attribute));
    }

    /** A participant or role as the concept the tree references; the tree has no provisional participant. */
    private static ConceptFacade grounded(AnfValue value, AnfSemantic attribute) {
        if (value instanceof AnfValue.Grounded grounded) {
            return concept(grounded);
        }
        throw new AnfRefusal("The " + attribute.describe()
                + " names a participant or role with no concept yet; ground it before it can be recorded");
    }

    private static void expressionAttribute(AnfExpressionBuilder builder, network.ike.komet.claude.anf.model.AnfStatement parent,
                                       AnfSemantic attribute, AnfValue value) {
        if (value == null) {
            return;
        }
        if (value instanceof AnfValue.Grounded grounded) {
            builder.expression(parent, attribute, concept(grounded));
        } else {
            builder.provisionalExpression(parent, attribute, provisional(value));
        }
    }

    private static void measureAttribute(AnfExpressionBuilder builder, network.ike.komet.claude.anf.model.AnfStatement parent,
                                    AnfSemantic attribute, AnfStatement.Result result) {
        if (result == null) {
            return;
        }
        BigDecimal lower = result.lowerBound() == null ? null : BigDecimal.valueOf(result.lowerBound());
        BigDecimal upper = result.upperBound() == null ? null : BigDecimal.valueOf(result.upperBound());
        BigDecimal resolution = result.resolution() == null ? null : BigDecimal.valueOf(result.resolution());
        if (result.measureSemantic() instanceof AnfValue.Grounded grounded) {
            builder.measure(parent, attribute, lower, upper, result.includeLowerBound(), result.includeUpperBound(),
                    resolution, concept(grounded));
        } else {
            builder.provisionalMeasure(parent, attribute, lower, upper, result.includeLowerBound(),
                    result.includeUpperBound(), resolution, provisional(result.measureSemantic()));
        }
    }

    // ── Tree to record ────────────────────────────────────────────────────────

    /**
     * Reads a statement tree back into the record.
     *
     * @param tree      the statement tree
     * @param grounding answers a referenced concept's identifier and label
     * @return the record
     * @throws AnfRefusal if the tree holds what the record cannot say, or references a concept
     *                    the grounding does not know
     */
    public static AnfStatement fromTree(DiTreeEntity tree, Grounding grounding) {
        Objects.requireNonNull(tree, "tree");
        Objects.requireNonNull(grounding, "grounding");
        Root root = AnfExpression.from(tree).root();
        AnfStatement.Type type = switch (root.kindSemantic()) {
            case PERFORMANCE -> AnfStatement.Type.PERFORMANCE;
            case REQUEST -> AnfStatement.Type.REQUEST;
            case NARRATIVE -> AnfStatement.Type.NARRATIVE;
            default -> throw new AnfRefusal("Not a statement kind: " + root.kindSemantic().describe());
        };
        List<String> beyond = new ArrayList<>();
        if (!root.associatedStatements().isEmpty()) {
            beyond.add("associated statements");
        }

        AnfValue topic = null;
        AnfValue subjectOfInformation = null;
        AnfStatement.Participant subjectOfRecord = null;
        List<AnfStatement.Participant> authors = new ArrayList<>();
        AnfStatement.Result statementTime = null;
        if (root.context().isPresent()) {
            Context context = root.context().get();
            subjectOfRecord = context.subjectOfRecord().map(p -> participantOf(p, grounding)).orElse(null);
            for (Attribute.Author author : context.authors()) {
                authors.add(authorOf(author, grounding));
            }
            statementTime = measure(context.statementTime(), grounding, beyond);
            topic = context.topic().map(expression -> valueOf(expression, grounding)).orElse(null);
            subjectOfInformation = context.subjectOfInformation()
                    .map(expression -> valueOf(expression, grounding)).orElse(null);
        }

        var circumstanceVertex = root.circumstance()
                .orElseThrow(() -> new AnfRefusal("The statement has no circumstance yet; the record needs one"));
        Circumstance circumstance = switch (circumstanceVertex) {
            case network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Performance p -> {
                yield new Circumstance.Performance(
                        measure(p.timing(), grounding, beyond),
                        valuesOf(p.purposes(), grounding),
                        chip(p.disposition(), grounding),
                        measure(p.result(), grounding, beyond),
                        chip(p.healthRisk(), grounding),
                        measure(p.normalRange(), grounding, beyond),
                        chip(p.bodySite(), grounding),
                        chip(p.method(), grounding),
                        chip(p.laterality(), grounding),
                        chip(p.device(), grounding),
                        chip(p.approach(), grounding),
                        chip(p.specimenType(), grounding),
                        chip(p.specimenSourceSite(), grounding),
                        chip(p.placeOfService(), grounding),
                        participantsOf(p.participants(), grounding));
            }
            case network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Request r -> {
                Circumstance.Repetition repetition = r.repetition().map(rep -> new Circumstance.Repetition(
                        measure(rep.periodStart(), grounding, beyond),
                        measure(rep.periodDuration(), grounding, beyond),
                        measure(rep.eventSeparation(), grounding, beyond),
                        measure(rep.eventDuration(), grounding, beyond),
                        measure(rep.eventFrequency(), grounding, beyond))).orElse(null);
                List<AnfValue> triggers = new ArrayList<>();
                for (Attribute.ConceptReference trigger : r.conditionalTriggers()) {
                    triggers.add(valueOf(trigger, grounding));
                }
                yield new Circumstance.Request(
                        measure(r.timing(), grounding, beyond),
                        valuesOf(r.purposes(), grounding),
                        chip(r.priority(), grounding),
                        measure(r.requestedResult(), grounding, beyond),
                        repetition,
                        triggers,
                        chip(r.method(), grounding),
                        chip(r.disposition(), grounding),
                        chip(r.device(), grounding),
                        chip(r.bodySite(), grounding),
                        chip(r.laterality(), grounding),
                        chip(r.placeOfService(), grounding),
                        chip(r.specimenType(), grounding),
                        chip(r.specimenSourceSite(), grounding),
                        participantsOf(r.participants(), grounding));
            }
            case network.ike.komet.claude.anf.model.AnfStatement.Circumstance.Narrative n -> new Circumstance.Narrative(
                    measure(n.timing(), grounding, beyond),
                    valuesOf(n.purposes(), grounding),
                    n.text().map(Attribute.NarrativeText::text).orElse(""),
                    chip(n.placeOfService(), grounding));
        };
        if (!beyond.isEmpty()) {
            throw new AnfRefusal("The statement record does not carry " + String.join(", ", beyond)
                    + " yet; the tree holds them, and the record is the lift's and the [anf] codec's form");
        }
        return new AnfStatement(type, topic, subjectOfInformation, circumstance, subjectOfRecord, authors,
                statementTime);
    }

    private static AnfStatement.Participant participantOf(Attribute.Participant participant, Grounding grounding) {
        ConceptFacade who = participant.participant()
                .orElseThrow(() -> new AnfRefusal("The " + participant.semantic().describe() + " references no one yet"));
        return new AnfStatement.Participant(ground(who, participant.semantic(), grounding),
                participant.role().map(role -> ground(role, participant.semantic(), grounding)).orElse(null));
    }

    private static List<AnfStatement.Participant> participantsOf(Iterable<Attribute.Participant> participants,
                                                                 Grounding grounding) {
        List<AnfStatement.Participant> all = new ArrayList<>();
        for (Attribute.Participant participant : participants) {
            all.add(participantOf(participant, grounding));
        }
        return all;
    }

    private static AnfStatement.Participant authorOf(Attribute.Author author, Grounding grounding) {
        ConceptFacade who = author.participant()
                .orElseThrow(() -> new AnfRefusal("An author references no one yet"));
        AnfValue role = null;
        if (author.roleTree().isPresent()) {
            ConceptFacade single = author.singleRole().orElseThrow(() -> new AnfRefusal(
                    "An author's role is a composed expression, which the record cannot carry"));
            role = ground(single, author.semantic(), grounding);
        }
        return new AnfStatement.Participant(ground(who, author.semantic(), grounding), role);
    }

    private static AnfValue chip(Optional<Attribute.ConceptReference> chip, Grounding grounding) {
        return chip.map(reference -> valueOf(reference, grounding)).orElse(null);
    }

    private static AnfValue valueOf(Attribute.ConceptReference chip, Grounding grounding) {
        if (chip.concept().isPresent()) {
            return ground(chip.concept().get(), chip.semantic(), grounding);
        }
        return chip.provisional().map(AnfProjection::valueOf)
                .orElseThrow(() -> new AnfRefusal("The " + chip.semantic().describe() + " references nothing yet"));
    }

    private static AnfValue valueOf(Attribute.Expression expression, Grounding grounding) {
        Optional<ConceptFacade> single = expression.singleConcept();
        if (single.isPresent()) {
            return ground(single.get(), expression.semantic(), grounding);
        }
        if (expression.expressionTree().isPresent()) {
            throw new AnfRefusal("The " + expression.semantic().describe()
                    + " is a composed expression, which the record cannot carry: promote it to a complex concept first");
        }
        return expression.provisional().map(AnfProjection::valueOf)
                .orElseThrow(() -> new AnfRefusal("The " + expression.semantic().describe() + " holds nothing yet"));
    }

    private static List<AnfValue> valuesOf(Iterable<Attribute.Expression> expressions, Grounding grounding) {
        List<AnfValue> values = new ArrayList<>();
        for (Attribute.Expression expression : expressions) {
            values.add(valueOf(expression, grounding));
        }
        return values;
    }

    private static AnfStatement.Result measure(Optional<Attribute.Measure> measure, Grounding grounding,
                                               List<String> beyond) {
        if (measure.isEmpty()) {
            return null;
        }
        Attribute.Measure m = measure.get();
        AnfValue unit;
        if (m.unit().isPresent()) {
            unit = ground(m.unit().get(), m.semantic(), grounding);
        } else {
            unit = m.provisional().map(AnfProjection::valueOf)
                    .orElseThrow(() -> new AnfRefusal("The " + m.semantic().describe() + " has no measure semantic yet"));
        }
        return new AnfStatement.Result(
                m.lowerBound().map(BigDecimal::doubleValue).orElse(null),
                m.upperBound().map(BigDecimal::doubleValue).orElse(null),
                m.includeLowerBound(), m.includeUpperBound(), unit,
                m.resolution().map(BigDecimal::doubleValue).orElse(null));
    }

    private static AnfValue ground(ConceptFacade concept, AnfSemantic attribute, Grounding grounding) {
        AnfValue.Grounded grounded = grounding.ground(concept);
        if (grounded == null) {
            throw new AnfRefusal("The " + attribute.describe() + " references a concept the knowledge base does not know");
        }
        return grounded;
    }

    private static AnfValue valueOf(AnfProvisional provisional) {
        return switch (provisional) {
            case AnfProvisional.Candidate c -> new AnfValue.Candidate(c.text(), c.label(), c.nearestMatches(),
                    disposition(c.disposition()));
            case AnfProvisional.Clarification c -> new AnfValue.Clarify(c.field(), c.question());
        };
    }

    private static AnfValue.Disposition disposition(String name) {
        try {
            return AnfValue.Disposition.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return AnfValue.Disposition.PENDING;
        }
    }
}
