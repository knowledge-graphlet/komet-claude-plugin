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
package network.ike.komet.claude.conceptset.text;

import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeGroup;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Difference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Extreme;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Membership;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Projection;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ValueFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Writes the tree of a concept set specification as an expression constraint, in the brief syntax
 * of SNOMED CT's Expression Constraint Language, version 2.3 (IKE-Network/ike-issues#1445; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}). The inverse of {@link EclReader}: what the
 * reader made of a text is written as a text the reader makes the same tree of.
 *
 * <p>The tree is freer than the text, so the text's levels are found again from the tree:
 * <ul>
 *   <li>A Set AND with attribute tests among its operands is written with a colon: the other
 *       operands are the focus, the tests the refinement. With no other operand the focus is an
 *       asterisk, and the text reads back with Any concept joined to the tests.
 *   <li>An attribute test standing where a concept set is wanted is written the same way, after
 *       an asterisk and a colon.
 *   <li>A vertex is written with brackets around it wherever the text's own order of operator,
 *       focus, filters and history supplement would otherwise read it another way.
 * </ul>
 *
 * <p>Refused, with the reason: a specification that still needs something
 * ({@link ConceptSetSpecificationBuilder#completeness()}), a status filter on other than active,
 * inactive or any status, and a time filter whose time is not the start of a day by universal
 * time, since ECL's effective time is a date. The path filter is written as {@code pathId}, our
 * proposal for a part ECL does not have.
 *
 * <p>A concept is written by a public identifier from {@link EclConcepts}, never a nid. Nothing
 * here uses JavaFX.
 */
public final class EclWriter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuuMMdd").withZone(ZoneOffset.UTC);

    private final EclConcepts concepts;

    private EclWriter(EclConcepts concepts) {
        this.concepts = concepts;
    }

    /**
     * Writes a concept set specification as an expression constraint.
     *
     * @param tree     the specification's tree
     * @param concepts the identifiers and the terms of its concepts
     * @return the expression constraint, in the brief syntax of ECL 2.3
     * @throws EclRefusal if the tree is not a complete concept set specification, or has a part with
     *                    no ECL spelling
     */
    public static String write(DiTreeEntity tree, EclConcepts concepts) {
        if (concepts == null) {
            throw new IllegalArgumentException("concepts are needed");
        }
        List<String> broken = ConceptSetSpecificationBuilder.wellFormedness(tree);
        if (!broken.isEmpty()) {
            throw new EclRefusal("Not a concept set specification: " + String.join("; ", broken));
        }
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder(tree);
        List<String> needed = builder.completeness();
        if (!needed.isEmpty()) {
            throw new EclRefusal("A specification that is not complete has no ECL text. It still needs "
                    + String.join("; ", needed));
        }
        ConceptSetSpecificationExpression expression = ConceptSetSpecificationExpression.from(tree);
        return new EclWriter(concepts).expression(expression.root().expression().orElseThrow());
    }

    // ── Expression constraints ────────────────────────────────────────────────

    /** A vertex as a whole constraint: what may stand alone or inside brackets. */
    private String expression(ConceptSetSpecification vertex) {
        return switch (vertex) {
            case SetOperation set when !set.and() && pureTest(set) -> "* : " + refinement(List.of(set));
            case SetOperation set when set.and() -> conjunction(set);
            case SetOperation set -> joined(set.operands(), " OR ", this::operand);
            case Difference difference -> operand(difference.from().orElseThrow()) + " MINUS "
                    + operand(difference.without().orElseThrow());
            case Projection projection -> dotted(projection);
            case AttributeRefinement _, AttributeCount _, AttributeGroup _ -> "* : " + test(vertex);
            case ConceptReference _, ConceptSetSpecification.AnyConcept _, Hierarchy _, Extreme _, Membership _,
                 ValueFilter _, TimeFilter _, HistoryExtension _ -> sub(vertex);
            case ConceptSetSpecification.Root _ -> throw new IllegalStateException("the root is not written");
        };
    }

    /** A vertex as one operand: a sub-expression as it is, anything else in brackets. */
    private String operand(ConceptSetSpecification vertex) {
        return subLike(vertex) ? sub(vertex) : "(" + expression(vertex) + ")";
    }

    private static boolean subLike(ConceptSetSpecification vertex) {
        return switch (vertex.semantic().shape) {
            case CONCEPT, ANY, HIERARCHY, EXTREME, MEMBERSHIP, VALUE_FILTER, TIME_FILTER, HISTORY -> true;
            case ROOT, SET, DIFFERENCE, ATTRIBUTE, GROUP, COUNT, PROJECTION -> false;
        };
    }

    /** A Set AND: a refined constraint when it has attribute tests, else its operands joined by AND. */
    private String conjunction(SetOperation and) {
        List<ConceptSetSpecification> tests = new ArrayList<>();
        List<ConceptSetSpecification> others = new ArrayList<>();
        for (ConceptSetSpecification operand : and.operands()) {
            (pureTest(operand) ? tests : others).add(operand);
        }
        if (tests.isEmpty()) {
            return joined(others, " AND ", this::operand);
        }
        String focus;
        if (others.isEmpty()) {
            focus = "*";
        } else if (others.size() > 1) {
            focus = "(" + joined(others, " AND ", this::operand) + ")";
        } else if (others.get(0) instanceof SetOperation nested && nested.and()) {
            // The reader gives a focus in one pair of brackets to the Set AND it refines; a
            // second pair keeps a Set AND of its own.
            focus = "((" + expression(nested) + "))";
        } else {
            focus = operand(others.get(0));
        }
        return focus + " : " + refinement(tests);
    }

    /** A dotted constraint: the source, then each attribute after a dot. */
    private String dotted(Projection projection) {
        ConceptSetSpecification source = projection.source().orElseThrow();
        String before = source instanceof Projection inner ? dotted(inner) : operand(source);
        return before + " . " + operand(projection.attribute().orElseThrow());
    }

    /**
     * A sub-expression, in the text's own order: a constraint operator, a reference set
     * operator, a focus, concept filters, a history supplement. A vertex out of that order is a
     * focus in brackets.
     */
    private String sub(ConceptSetSpecification vertex) {
        ConceptSetSpecification at = vertex;
        String history = "";
        if (at instanceof HistoryExtension extension) {
            history = " {{ + HISTORY" + extension.profile().map(EclWriter::profileSuffix).orElse("") + " }}";
            at = extension.operand().orElseThrow();
        }
        StringBuilder filters = new StringBuilder();
        while (at instanceof ValueFilter || at instanceof TimeFilter) {
            if (at instanceof ValueFilter filter) {
                filters.insert(0, " {{ C " + valueFilter(filter) + " }}");
                at = filter.filtered().orElseThrow();
            } else {
                TimeFilter filter = (TimeFilter) at;
                filters.insert(0, " {{ C " + timeFilter(filter) + " }}");
                at = filter.operand().orElseThrow();
            }
        }
        StringBuilder text = new StringBuilder();
        if (at instanceof Hierarchy || at instanceof Extreme) {
            text.append(EclSymbols.operator(at.semantic())).append(' ');
            at = ((ConceptSetSpecification.Unary) at).operand().orElseThrow();
        }
        if (at instanceof Membership membership) {
            text.append(membership.yieldsReferenceSets() ? "^R " : "^ ");
            at = membership.operand().orElseThrow();
        }
        if (at instanceof ConceptReference reference) {
            text.append(reference(reference));
        } else if (at instanceof ConceptSetSpecification.AnyConcept) {
            text.append('*');
        } else {
            text.append('(').append(expression(at)).append(')');
        }
        return text.append(filters).append(history).toString();
    }

    private String reference(ConceptReference reference) {
        ConceptFacade concept = reference.concept().orElseThrow();
        Optional<String> term = concepts.term(concept).filter(text -> text.indexOf('|') < 0 && !text.isBlank());
        return identifier(concepts.identifier(concept)) + term.map(text -> " |" + text.strip() + "|").orElse("");
    }

    /** An identifier as the text takes it: an alternate identifier in quotation marks when its code needs them. */
    private static String identifier(String identifier) {
        int sign = identifier.indexOf('#');
        if (sign < 0) {
            return identifier;
        }
        String code = identifier.substring(sign + 1);
        if (code.indexOf('"') >= 0) {
            throw new EclRefusal("An alternate identifier with a quotation mark in its code has no ECL spelling");
        }
        boolean plain = !code.isEmpty() && code.chars().allMatch(c -> (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_');
        return plain ? identifier : "\"" + identifier + "\"";
    }

    private static String profileSuffix(ConceptFacade profile) {
        if (profile.nid() == IkeConcept.MINIMUM_HISTORY_PROFILE.nid()) {
            return "-MIN";
        }
        if (profile.nid() == IkeConcept.MODERATE_HISTORY_PROFILE.nid()) {
            return "-MOD";
        }
        if (profile.nid() == IkeConcept.MAXIMUM_HISTORY_PROFILE.nid()) {
            return "-MAX";
        }
        throw new EclRefusal("A history profile other than the minimum, the moderate and the maximum has no ECL spelling");
    }

    private String valueFilter(ValueFilter filter) {
        ConceptSetSpecification allowed = filter.allowed().orElseThrow();
        ConceptSetSpecificationSemantic meaning = filter.semantic();
        if (meaning == ConceptSetSpecificationSemantic.STATUS_FILTER) {
            return "active = " + status(allowed);
        }
        if (meaning == ConceptSetSpecificationSemantic.MODULE_FILTER) {
            return "moduleId = " + operand(allowed);
        }
        if (meaning == ConceptSetSpecificationSemantic.PATH_FILTER) {
            return "pathId = " + operand(allowed);
        }
        throw new IllegalStateException(meaning.describe() + " has no spelling as a concept filter");
    }

    private static String status(ConceptSetSpecification allowed) {
        if (allowed instanceof ConceptSetSpecification.AnyConcept) {
            return "*";
        }
        if (allowed instanceof ConceptReference reference) {
            long status = reference.concept().orElseThrow().nid();
            if (status == KernelConcept.ACTIVE_STATE.nid()) {
                return "true";
            }
            if (status == KernelConcept.INACTIVE_STATE.nid()) {
                return "false";
            }
        }
        throw new EclRefusal("A status filter on other than active, inactive or any status has no ECL spelling");
    }

    private static String timeFilter(TimeFilter filter) {
        Instant time = filter.time().orElseThrow();
        if (!time.truncatedTo(ChronoUnit.DAYS).equals(time)) {
            throw new EclRefusal("A time filter on a time of day has no ECL spelling: ECL's effective time is a date");
        }
        return "effectiveTime " + EclSymbols.comparison(filter.comparison().orElseThrow()) + " \"" + DATE.format(time)
                + "\"";
    }

    // ── Refinements ───────────────────────────────────────────────────────────

    /** Whether a vertex is an attribute test, or a set of nothing but attribute tests. */
    private static boolean pureTest(ConceptSetSpecification vertex) {
        return switch (vertex.semantic().shape) {
            case ATTRIBUTE, COUNT, GROUP -> true;
            case SET -> !vertex.children().isEmpty() && vertex.children().allSatisfy(EclWriter::pureTest);
            case ROOT, CONCEPT, ANY, HIERARCHY, EXTREME, MEMBERSHIP, DIFFERENCE, PROJECTION, HISTORY, VALUE_FILTER,
                 TIME_FILTER -> false;
        };
    }

    /** The refinement after a colon: its tests joined by commas, or one Set OR written without brackets. */
    private String refinement(List<ConceptSetSpecification> tests) {
        if (tests.size() == 1 && tests.get(0) instanceof SetOperation set && !set.and()) {
            return joined(set.operands(), " OR ", this::testOperand);
        }
        return joined(tests, ", ", this::testOperand);
    }

    /** A test as one of several: a set in brackets, anything else as it is. */
    private String testOperand(ConceptSetSpecification test) {
        return test instanceof SetOperation set ? "(" + testSet(set) + ")" : test(test);
    }

    private String testSet(SetOperation set) {
        return joined(set.operands(), set.and() ? ", " : " OR ", this::testOperand);
    }

    /** One attribute, one count over an attribute, or one group. */
    private String test(ConceptSetSpecification test) {
        return switch (test) {
            case AttributeRefinement attribute -> attribute(attribute);
            case AttributeCount count -> "[" + count.least().orElseThrow() + ".."
                    + (count.greatest().isPresent() ? String.valueOf(count.greatest().getAsInt()) : "*") + "] "
                    + attribute((AttributeRefinement) count.operand().orElseThrow());
            case AttributeGroup group -> {
                ConceptSetSpecification content = group.operand().orElseThrow();
                yield "{ " + (content instanceof SetOperation set ? testSet(set) : test(content)) + " }";
            }
            case ConceptReference _, ConceptSetSpecification.AnyConcept _, Hierarchy _, Extreme _, Membership _,
                 ValueFilter _, TimeFilter _, HistoryExtension _, SetOperation _, Difference _, Projection _,
                 ConceptSetSpecification.Root _ ->
                    throw new IllegalStateException(test.semantic().describe() + " is not an attribute test");
        };
    }

    private String attribute(AttributeRefinement attribute) {
        String name = operand(attribute.attribute().orElseThrow());
        Optional<Object> literal = attribute.literal();
        if (literal.isEmpty()) {
            return name + " = " + operand(attribute.value().orElseThrow());
        }
        return name + " " + EclSymbols.comparison(attribute.comparison().orElseThrow()) + " " + literal(literal.get());
    }

    private static String literal(Object literal) {
        return switch (literal) {
            case Integer number -> "#" + number;
            case BigDecimal number -> "#" + number.toPlainString();
            case Boolean truth -> truth ? "true" : "false";
            case String text -> "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("*", "\\*") + "\"";
            default -> throw new EclRefusal("A literal that is not a number, text, or true or false has no ECL spelling");
        };
    }

    private static <T> String joined(Iterable<? extends T> items, String separator, Function<T, String> written) {
        List<String> texts = new ArrayList<>();
        for (T item : items) {
            texts.add(written.apply(item));
        }
        return texts.stream().collect(Collectors.joining(separator));
    }
}
