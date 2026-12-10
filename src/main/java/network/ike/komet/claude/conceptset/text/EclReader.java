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
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reads an expression constraint, in the brief syntax of SNOMED CT's Expression Constraint
 * Language, version 2.3, as the tree of a concept set specification (IKE-Network/ike-issues#1445; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}). Written by hand, with no parser generator.
 *
 * <p><b>How text becomes the tree.</b> Every vertex yields a concept set, so the text's own
 * levels, the focus, the refinement, the attribute set, are not vertices:
 * <ul>
 *   <li>A colon is how the text joins a focus to its refinement. The tree has one Set AND of the
 *       focus and each attribute test; a focus that is a bracketed conjunction gives its operands
 *       to the same Set AND, and one bracketed twice stays a Set AND of its own.
 *   <li>Brackets group and are not kept, except where they keep a set from joining the set it
 *       stands in.
 *   <li>A dot is an attribute value projection, and so is a reversed attribute: the values of the
 *       attribute on the concepts of the value set, joined to the focus by the Set AND.
 *   <li>A cardinality before an attribute is an attribute count refinement over it.
 *   <li>Not equal to before a concept set is the set of every other concept: any concept, less
 *       the set. Before a number it is less than, or greater than.
 *   <li>A concept filter and a history supplement wrap the sub-expression they follow, in the
 *       order written.
 * </ul>
 *
 * <p><b>What is left out</b> is read far enough to name it and refused at its place
 * ({@link EclRefusal#leftOut()}): description filters, the definition status filter, member
 * filters and the selection of reference set fields, a history supplement with reference sets of
 * its own, a cardinality on an attribute group or on a reversed attribute, a reversed attribute
 * inside a group, a set of text values, text compared by not equal to or written with a wild
 * card, and an effective time that is a set, is empty, or is compared by not equal to.
 *
 * <p><b>One spelling is ours.</b> ECL has no paths, so the concept filter {@code pathId} is read
 * and written as {@code moduleId} is: a proposal, until KEC settles how a path is spelled.
 *
 * <p>An identifier is a public one, resolved through {@link EclConcepts}; a term between pipes
 * is read past and not checked. Nothing here uses JavaFX.
 */
public final class EclReader {

    private static final String LEFT_OUT = " is left out of the concept set specification";
    private static final String MIXED = "AND and OR are not mixed in a refinement without brackets";

    /** One vertex to be, with where its text starts. Brackets count the pairs written around it. */
    private record Node(int at, ConceptSetSpecificationSemantic meaning, List<Node> children, ConceptFacade concept,
                        ConceptFacade comparison, Object literal, Integer least, Integer greatest, int brackets) {

        static Node of(int at, ConceptSetSpecificationSemantic meaning, List<Node> children) {
            return new Node(at, meaning, List.copyOf(children), null, null, null, null, null, 0);
        }

        static Node of(int at, ConceptSetSpecificationSemantic meaning, Node... children) {
            return of(at, meaning, List.of(children));
        }

        static Node reference(int at, ConceptFacade concept) {
            return new Node(at, ConceptSetSpecificationSemantic.CONCEPT_REFERENCE, List.of(), concept, null, null, null,
                    null, 0);
        }

        Node bracketed() {
            return new Node(at, meaning, children, concept, comparison, literal, least, greatest, brackets + 1);
        }

        boolean joins(ConceptSetSpecificationSemantic set) {
            return meaning == set && brackets == 0;
        }
    }

    private enum Joiner { AND, OR, MINUS, NONE }

    private final String text;
    private final EclConcepts concepts;
    private int pos;
    private EclRefusal furthest;

    private EclReader(String text, EclConcepts concepts) {
        this.text = text;
        this.concepts = concepts;
    }

    /**
     * Reads an expression constraint as a concept set specification.
     *
     * @param text     the expression constraint, in the brief syntax of ECL 2.3
     * @param concepts the concepts behind the identifiers
     * @return the specification's tree
     * @throws EclRefusal if the text is not ECL, uses a part that is left out, or names a
     *                    concept that is not here
     */
    public static DiTreeEntity read(String text, EclConcepts concepts) {
        return builder(text, concepts).asDiTree();
    }

    /**
     * Reads an expression constraint into a builder, to go on editing the specification.
     *
     * @param text     the expression constraint, in the brief syntax of ECL 2.3
     * @param concepts the concepts behind the identifiers
     * @return a builder over the specification's tree
     * @throws EclRefusal if the text is not ECL, uses a part that is left out, or names a
     *                    concept that is not here
     */
    public static ConceptSetSpecificationBuilder builder(String text, EclConcepts concepts) {
        if (text == null || concepts == null) {
            throw new IllegalArgumentException("text and concepts are both needed");
        }
        return new EclReader(text, concepts).parse();
    }

    private ConceptSetSpecificationBuilder parse() {
        Node node;
        try {
            node = expression();
            ws();
            if (pos < text.length()) {
                throw fail("Expected AND, OR, MINUS, a colon, a dot or the end of the text, and found " + found());
            }
        } catch (EclRefusal refusal) {
            // An alternative that was tried and given up may have read further into the text
            // than the one that failed last; the furthest fault is the one to show.
            throw refusal.leftOut() || furthest == null || furthest.offset() <= refusal.offset() ? refusal : furthest;
        }
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        emit(builder, builder.root(), node);
        return builder;
    }

    // ── From nodes to the tree ────────────────────────────────────────────────

    private void emit(ConceptSetSpecificationBuilder builder, ConceptSetSpecification parent, Node node) {
        ConceptSetSpecification vertex;
        try {
            vertex = switch (node.meaning.shape) {
                case CONCEPT -> builder.concept(parent, node.concept);
                case ANY -> builder.anyConcept(parent);
                case COUNT -> builder.count(parent, node.least, node.greatest);
                case ATTRIBUTE -> node.comparison == null
                        ? builder.attribute(parent)
                        : builder.attribute(parent, node.comparison, node.literal);
                case HISTORY -> builder.history(parent, node.concept);
                case TIME_FILTER -> builder.timeFilter(parent, node.comparison, (Instant) node.literal);
                case HIERARCHY, EXTREME, MEMBERSHIP, SET, DIFFERENCE, GROUP, PROJECTION, VALUE_FILTER ->
                        builder.add(parent, node.meaning);
                case ROOT -> throw new IllegalStateException("the text has no root of its own");
            };
        } catch (ConceptSetSpecificationRefusal refusal) {
            throw new EclRefusal(refusal.getMessage(), text, node.at, false);
        }
        for (Node child : node.children) {
            emit(builder, vertex, child);
        }
    }

    // ── Expression constraints ────────────────────────────────────────────────

    /** A refined, a compound or a dotted constraint, or one sub-expression. */
    private Node expression() {
        ws();
        int at = pos;
        Node first = sub();
        ws();
        if (peek() == ':') {
            pos++;
            return refined(at, first, refinement());
        }
        Joiner joiner = joinerAhead(true);
        if (joiner == Joiner.NONE) {
            Node node = first;
            while (peek() == '.') {
                pos++;
                Node attribute = sub();
                node = Node.of(at, ConceptSetSpecificationSemantic.ATTRIBUTE_VALUE_PROJECTION, node, attribute);
                ws();
            }
            return node;
        }
        List<Node> operands = new ArrayList<>();
        operands.add(first);
        while (joinerAhead(true) == joiner) {
            take(joiner);
            operands.add(sub());
            ws();
            if (joiner == Joiner.MINUS) {
                break;
            }
        }
        if (joinerAhead(true) != Joiner.NONE) {
            throw fail("AND, OR and MINUS are not mixed without brackets, and MINUS takes two sets");
        }
        return Node.of(at, switch (joiner) {
            case AND -> ConceptSetSpecificationSemantic.SET_AND;
            case OR -> ConceptSetSpecificationSemantic.SET_OR;
            case MINUS -> ConceptSetSpecificationSemantic.SET_DIFFERENCE;
            case NONE -> throw new IllegalStateException();
        }, operands);
    }

    /** The Set AND that joins a focus to its refinement. */
    private static Node refined(int at, Node focus, Node tests) {
        List<Node> operands = new ArrayList<>();
        if (focus.meaning == ConceptSetSpecificationSemantic.SET_AND && focus.brackets == 1) {
            operands.addAll(focus.children);
        } else {
            operands.add(focus);
        }
        if (tests.joins(ConceptSetSpecificationSemantic.SET_AND)) {
            operands.addAll(tests.children);
        } else {
            operands.add(tests);
        }
        return Node.of(at, ConceptSetSpecificationSemantic.SET_AND, operands);
    }

    /**
     * A sub-expression: a constraint operator, a reference set operator, a focus or a bracketed
     * constraint, then concept filters and a history supplement.
     */
    private Node sub() {
        ws();
        int at = pos;
        ConceptSetSpecificationSemantic operator = null;
        for (Map.Entry<String, ConceptSetSpecificationSemantic> entry : EclSymbols.OPERATORS) {
            if (at(entry.getKey())) {
                operator = entry.getValue();
                pos += entry.getKey().length();
                break;
            }
        }
        ws();
        ConceptSetSpecificationSemantic membership = null;
        if (peek() == '^') {
            int caret = pos;
            pos++;
            if (flagAhead()) {
                pos++;
                membership = ConceptSetSpecificationSemantic.REFERENCE_SET_CONTAINING;
            } else {
                membership = ConceptSetSpecificationSemantic.MEMBER_OF;
            }
            ws();
            if (peek() == '[') {
                throw leftOut("A selection of reference set fields, square brackets after the caret," + LEFT_OUT, caret);
            }
        }
        Node node = focus();
        if (membership != null) {
            node = Node.of(at, membership, node);
        }
        if (operator != null) {
            node = Node.of(at, operator, node);
        }
        while (true) {
            ws();
            if (!at("{{")) {
                return node;
            }
            int open = pos;
            pos += 2;
            ws();
            if (peek() == '+') {
                node = history(at, node, open);
                ws();
                if (at("{{")) {
                    throw fail("A history supplement comes last in its sub-expression");
                }
                return node;
            }
            char kind = Character.toLowerCase(peek());
            boolean alone = pos + 1 < text.length() && spaceAt(pos + 1);
            if (kind == 'c' && alone) {
                pos++;
                node = conceptFilters(at, node);
            } else if (kind == 'm' && alone) {
                throw leftOut("A member filter, double braces with M," + LEFT_OUT, open);
            } else {
                throw leftOut("A description filter, double braces with D or with no letter," + LEFT_OUT, open);
            }
        }
    }

    /**
     * Whether an R stands here as a flag, after a caret or before an attribute, and is not the
     * first letter of an alternate identifier.
     */
    private boolean flagAhead() {
        if (peek() != 'R') {
            return false;
        }
        int end = pos;
        while (end < text.length() && (isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '-')) {
            end++;
        }
        return end >= text.length() || text.charAt(end) != '#';
    }

    /** A concept reference, an asterisk, or a constraint in brackets. */
    private Node focus() {
        ws();
        int at = pos;
        char c = peek();
        if (c == '(') {
            pos++;
            Node inner = expression();
            ws();
            expect(')', "a closing bracket");
            return inner.bracketed();
        }
        if (c == '*') {
            pos++;
            return Node.of(at, ConceptSetSpecificationSemantic.ANY_CONCEPT);
        }
        if (isDigit(c) || isLetter(c) || c == '"') {
            return conceptReference();
        }
        throw fail("Expected a concept, an asterisk or an opening bracket, and found " + found());
    }

    /** A SNOMED CT identifier or an alternate identifier, with the term after it read past. */
    private Node conceptReference() {
        int at = pos;
        Optional<ConceptFacade> concept;
        String written;
        if (isDigit(peek())) {
            int end = pos;
            while (end < text.length() && isDigit(text.charAt(end))) {
                end++;
            }
            written = text.substring(pos, end);
            if (written.length() < 6 || written.length() > 18 || written.charAt(0) == '0') {
                throw fail("A SNOMED CT identifier has 6 to 18 digits and does not start with 0");
            }
            pos = end;
            concept = concepts.bySnomedIdentifier(written);
        } else {
            boolean quoted = peek() == '"';
            if (quoted) {
                pos++;
            }
            int schemeStart = pos;
            while (pos < text.length() && (isLetterOrDigit(text.charAt(pos)) || text.charAt(pos) == '-')) {
                pos++;
            }
            if (pos == schemeStart || !isLetter(text.charAt(schemeStart)) || peek() != '#') {
                pos = at;
                throw fail("Expected a concept, an asterisk or an opening bracket, and found " + found());
            }
            String scheme = text.substring(schemeStart, pos);
            pos++;
            int codeStart = pos;
            if (quoted) {
                while (pos < text.length() && text.charAt(pos) != '"') {
                    pos++;
                }
                if (pos >= text.length()) {
                    throw fail("An alternate identifier that opens with a quotation mark closes with one", at);
                }
            } else {
                while (pos < text.length() && (isLetterOrDigit(text.charAt(pos)) || "-._".indexOf(text.charAt(pos)) >= 0)) {
                    pos++;
                }
            }
            String code = text.substring(codeStart, pos);
            if (code.isEmpty()) {
                throw fail("An alternate identifier has a code after its number sign");
            }
            if (quoted) {
                pos++;
            }
            written = scheme + "#" + code;
            concept = concepts.byAlternateIdentifier(scheme, code);
        }
        if (concept.isEmpty()) {
            throw fail("No concept here has the identifier " + written, at);
        }
        ws();
        if (peek() == '|') {
            int close = text.indexOf('|', pos + 1);
            if (close < 0) {
                throw fail("A term that opens with a pipe closes with one");
            }
            pos = close + 1;
        }
        return Node.reference(at, concept.get());
    }

    // ── Concept filters and the history supplement ────────────────────────────

    /** The filters of one pair of double braces after the letter C, each wrapping the one before. */
    private Node conceptFilters(int at, Node filtered) {
        Node node = filtered;
        do {
            ws();
            int start = pos;
            String keyword = word().toLowerCase(Locale.ROOT);
            ws();
            node = switch (keyword) {
                case "definitionstatus", "definitionstatusid" ->
                        throw leftOut("A definition status filter" + LEFT_OUT, start);
                case "active" -> statusFilter(at, node);
                case "moduleid" -> valueFilter(at, node, ConceptSetSpecificationSemantic.MODULE_FILTER);
                case "pathid" -> valueFilter(at, node, ConceptSetSpecificationSemantic.PATH_FILTER);
                case "effectivetime" -> timeFilter(at, node, start);
                default -> throw fail("Expected a concept filter: active, moduleId, effectiveTime or pathId", start);
            };
            ws();
        } while (takeChar(','));
        if (!at("}}")) {
            throw fail("Expected a comma or closing double braces, and found " + found());
        }
        pos += 2;
        return node;
    }

    private Node statusFilter(int at, Node filtered) {
        boolean not = notEqual();
        ws();
        int valueAt = pos;
        Node allowed;
        if (peek() == '*') {
            if (not) {
                throw fail("A status that is not any status allows nothing");
            }
            pos++;
            allowed = Node.of(valueAt, ConceptSetSpecificationSemantic.ANY_CONCEPT);
        } else {
            boolean active;
            if (peek() == '1' || peek() == '0') {
                active = peek() == '1';
                pos++;
            } else {
                String value = word().toLowerCase(Locale.ROOT);
                if (!value.equals("true") && !value.equals("false")) {
                    throw fail("An active filter takes 1, 0, true, false or an asterisk", valueAt);
                }
                active = value.equals("true");
            }
            allowed = Node.reference(valueAt, active != not ? KernelConcept.ACTIVE_STATE : KernelConcept.INACTIVE_STATE);
        }
        return Node.of(at, ConceptSetSpecificationSemantic.STATUS_FILTER, filtered, allowed);
    }

    /** A filter on module or on path: a sub-expression, or concept references in brackets. */
    private Node valueFilter(int at, Node filtered, ConceptSetSpecificationSemantic filter) {
        boolean not = notEqual();
        ws();
        int valueAt = pos;
        Node allowed = null;
        if (peek() == '(') {
            int save = pos;
            try {
                allowed = referenceSet();
            } catch (EclRefusal notReferences) {
                if (notReferences.leftOut()) {
                    throw notReferences;
                }
                pos = save;
            }
        }
        if (allowed == null) {
            allowed = sub();
        }
        if (not) {
            allowed = everyOther(valueAt, allowed);
        }
        return Node.of(at, filter, filtered, allowed);
    }

    /** Two or more concept references in brackets with white space between them: any of them. */
    private Node referenceSet() {
        int at = pos;
        pos++;
        List<Node> references = new ArrayList<>();
        ws();
        while (peek() != ')') {
            if (!isDigit(peek()) && !isLetter(peek()) && peek() != '"') {
                throw fail("Expected a concept reference or a closing bracket, and found " + found());
            }
            references.add(conceptReference());
            ws();
        }
        pos++;
        if (references.size() < 2) {
            throw fail("A set of concept references has two or more", at);
        }
        return Node.of(at, ConceptSetSpecificationSemantic.SET_OR, references).bracketed();
    }

    private Node timeFilter(int at, Node filtered, int start) {
        int operatorAt = pos;
        boolean not = at("!=");
        ConceptFacade comparison = not ? null : comparison();
        if (not) {
            pos += 2;
        }
        ws();
        if (peek() == '(') {
            throw leftOut("A set of effective times" + LEFT_OUT, start);
        }
        int valueAt = pos;
        String date = string(false);
        if (date.isEmpty()) {
            throw leftOut("An effective time filter for what has no effective time" + LEFT_OUT, start);
        }
        if (not) {
            throw leftOut("An effective time compared by not equal to" + LEFT_OUT, operatorAt);
        }
        Instant time;
        try {
            time = LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException notDate) {
            throw fail("An effective time is a date of eight digits: the year, the month and the day", valueAt);
        }
        return new Node(at, ConceptSetSpecificationSemantic.TIME_FILTER, List.of(filtered), null, comparison, time, null,
                null, 0);
    }

    private Node history(int at, Node operand, int open) {
        pos++;
        ws();
        int keywordAt = pos;
        if (!word().toLowerCase(Locale.ROOT).equals("history")) {
            throw fail("Expected HISTORY after the plus sign of a history supplement", keywordAt);
        }
        ConceptFacade profile = null;
        if (peek() == '-' || peek() == '_') {
            pos++;
            int suffixAt = pos;
            profile = switch (word().toLowerCase(Locale.ROOT)) {
                case "min" -> IkeConcept.MINIMUM_HISTORY_PROFILE;
                case "mod" -> IkeConcept.MODERATE_HISTORY_PROFILE;
                case "max" -> IkeConcept.MAXIMUM_HISTORY_PROFILE;
                default -> throw fail("A history profile is MIN, MOD or MAX", suffixAt);
            };
        }
        ws();
        if (peek() == '(') {
            throw leftOut("A history supplement with reference sets of its own" + LEFT_OUT, open);
        }
        if (!at("}}")) {
            throw fail("Expected closing double braces after a history supplement, and found " + found());
        }
        pos += 2;
        return new Node(at, ConceptSetSpecificationSemantic.HISTORY_EXTENSION, List.of(operand), profile, null, null, null,
                null, 0);
    }

    // ── Refinements ───────────────────────────────────────────────────────────

    /** A refinement: attribute sets, groups and bracketed refinements, all joined one way. */
    private Node refinement() {
        ws();
        int at = pos;
        Node first = subRefinement();
        ws();
        Joiner joiner = joinerAhead(false);
        if (joiner == Joiner.NONE) {
            return first;
        }
        List<Node> items = new ArrayList<>();
        items.add(first);
        while (joinerAhead(false) == joiner) {
            take(joiner);
            items.add(subRefinement());
            ws();
        }
        if (joinerAhead(false) != Joiner.NONE) {
            throw fail(MIXED);
        }
        // The grammar reads "a AND b OR c" as an attribute set and one more attribute; it is as
        // mixed as any other, and brackets say which way it is meant.
        ConceptSetSpecificationSemantic other = joiner == Joiner.AND
                ? ConceptSetSpecificationSemantic.SET_OR : ConceptSetSpecificationSemantic.SET_AND;
        for (Node item : items) {
            if (item.joins(other)) {
                throw fail(MIXED, item.at);
            }
        }
        return joined(at, joiner, items);
    }

    private Node subRefinement() {
        ws();
        int save = pos;
        int[] cardinality = cardinality();
        ws();
        if (peek() == '{') {
            if (cardinality != null) {
                throw leftOut("A cardinality on an attribute group" + LEFT_OUT
                        + ": a count on a group has no construct yet", save);
            }
            int at = pos;
            pos++;
            Node content = attributeSet(true);
            ws();
            expect('}', "a closing brace");
            return Node.of(at, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP, content);
        }
        pos = save;
        if (peek() == '(') {
            try {
                return attributeSet(false);
            } catch (EclRefusal notAttributes) {
                if (notAttributes.leftOut()) {
                    throw notAttributes;
                }
                pos = save + 1;
                Node inner = refinement();
                ws();
                expect(')', "a closing bracket");
                return inner.bracketed();
            }
        }
        return attributeSet(false);
    }

    /** Attributes and bracketed attribute sets, all joined one way. */
    private Node attributeSet(boolean inGroup) {
        ws();
        int at = pos;
        Node first = subAttributeSet(inGroup);
        ws();
        Joiner joiner = joinerAhead(false);
        if (joiner == Joiner.NONE) {
            return first;
        }
        List<Node> items = new ArrayList<>();
        items.add(first);
        while (joinerAhead(false) == joiner) {
            int save = pos;
            take(joiner);
            if (inGroup) {
                items.add(subAttributeSet(true));
            } else {
                // What follows may be a group or a bracketed refinement, which belong to the
                // refinement this attribute set stands in: the joiner is then that level's.
                if (groupAhead()) {
                    pos = save;
                    break;
                }
                try {
                    items.add(subAttributeSet(false));
                } catch (EclRefusal notAttribute) {
                    if (notAttribute.leftOut()) {
                        throw notAttribute;
                    }
                    pos = save;
                    break;
                }
            }
            ws();
        }
        if (inGroup && joinerAhead(false) != Joiner.NONE) {
            throw fail("AND and OR are not mixed in an attribute group without brackets");
        }
        return items.size() == 1 ? first : joined(at, joiner, items);
    }

    private Node subAttributeSet(boolean inGroup) {
        ws();
        if (peek() != '(') {
            return attribute(inGroup);
        }
        int save = pos;
        try {
            return attribute(inGroup);
        } catch (EclRefusal notAttribute) {
            if (notAttribute.leftOut()) {
                throw notAttribute;
            }
            pos = save + 1;
            Node inner = attributeSet(inGroup);
            ws();
            expect(')', "a closing bracket");
            return inner.bracketed();
        }
    }

    /** Whether a group stands next, with or without a cardinality before it. Reads nothing. */
    private boolean groupAhead() {
        int save = pos;
        EclRefusal kept = furthest;
        try {
            ws();
            cardinality();
            ws();
            return peek() == '{';
        } catch (EclRefusal notCardinality) {
            return false;
        } finally {
            pos = save;
            furthest = kept;
        }
    }

    /** One attribute: a cardinality, the reverse flag, the name, a comparison and a value. */
    private Node attribute(boolean inGroup) {
        ws();
        int at = pos;
        int[] cardinality = cardinality();
        ws();
        boolean reversed = flagAhead();
        if (reversed) {
            pos++;
        }
        Node name = sub();
        ws();
        int operatorAt = pos;
        boolean not = at("!=");
        ConceptFacade comparison;
        if (not) {
            pos += 2;
            comparison = IkeConcept.EQUAL_TO;
        } else {
            comparison = comparison();
        }
        ws();
        int valueAt = pos;
        Object literal = null;
        Node value = null;
        if (peek() == '#') {
            literal = number();
        } else if (peek() == '"') {
            literal = string(true);
            if (not) {
                throw leftOut("Text compared by not equal to" + LEFT_OUT, operatorAt);
            }
        } else if (peek() == '(' && quoteAfterBracket()) {
            throw leftOut("A set of text values" + LEFT_OUT, valueAt);
        } else if (truthAhead()) {
            literal = word().toLowerCase(Locale.ROOT).equals("true") != not;
        } else {
            if (comparison != IkeConcept.EQUAL_TO) {
                throw fail("A concept set is compared by = or != only", operatorAt);
            }
            value = sub();
            if (not) {
                value = everyOther(valueAt, value);
            }
        }
        if (reversed) {
            if (literal != null) {
                throw fail("A reversed attribute takes a concept set as its value", valueAt);
            }
            if (inGroup) {
                throw leftOut("A reversed attribute inside an attribute group" + LEFT_OUT, at);
            }
            if (cardinality != null) {
                throw leftOut("A cardinality on a reversed attribute" + LEFT_OUT, at);
            }
            return Node.of(at, ConceptSetSpecificationSemantic.ATTRIBUTE_VALUE_PROJECTION, value, name).bracketed();
        }
        Node attribute;
        if (literal == null) {
            attribute = Node.of(at, ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT, name, value);
        } else if (not && !(literal instanceof Boolean)) {
            // Not equal to a number: less than it, or greater than it.
            if (cardinality != null) {
                throw leftOut("A cardinality on a number compared by not equal to" + LEFT_OUT, at);
            }
            return Node.of(at, ConceptSetSpecificationSemantic.SET_OR,
                    compared(at, name, IkeConcept.LESS_THAN, literal),
                    compared(at, name, IkeConcept.GREATER_THAN, literal)).bracketed();
        } else {
            attribute = compared(at, name, comparison, literal);
        }
        if (cardinality == null) {
            return attribute;
        }
        return new Node(at, ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT, List.of(attribute), null, null, null,
                cardinality[0], cardinality[1] < 0 ? null : Integer.valueOf(cardinality[1]), 0);
    }

    private static Node compared(int at, Node name, ConceptFacade comparison, Object literal) {
        return new Node(at, ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT, List.of(name), null, comparison, literal,
                null, null, 0);
    }

    /** Every concept that is not in a set: any concept, less the set. */
    private static Node everyOther(int at, Node set) {
        return Node.of(at, ConceptSetSpecificationSemantic.SET_DIFFERENCE,
                Node.of(at, ConceptSetSpecificationSemantic.ANY_CONCEPT), set).bracketed();
    }

    /** Items joined one way; an item that is the same kind of set, written without brackets, gives its own. */
    private static Node joined(int at, Joiner joiner, List<Node> items) {
        ConceptSetSpecificationSemantic set = joiner == Joiner.AND
                ? ConceptSetSpecificationSemantic.SET_AND : ConceptSetSpecificationSemantic.SET_OR;
        List<Node> flat = new ArrayList<>();
        for (Node item : items) {
            if (item.joins(set)) {
                flat.addAll(item.children);
            } else {
                flat.add(item);
            }
        }
        return Node.of(at, set, flat);
    }

    /** A cardinality in square brackets as least and greatest, the greatest -1 for many; null when none stands here. */
    private int[] cardinality() {
        if (peek() != '[') {
            return null;
        }
        int open = pos;
        pos++;
        ws();
        int least = wholeNumber();
        ws();
        if (!at("..")) {
            throw fail("Expected two dots between the least and the greatest of a cardinality");
        }
        pos += 2;
        ws();
        int greatest = -1;
        if (peek() == '*') {
            pos++;
        } else {
            greatest = wholeNumber();
        }
        ws();
        expect(']', "a closing square bracket");
        if (greatest >= 0 && greatest < least) {
            throw fail("The greatest of a cardinality is not below its least", open);
        }
        return new int[] {least, greatest};
    }

    // ── Words, numbers and text ───────────────────────────────────────────────

    private Joiner joinerAhead(boolean withMinus) {
        if (peek() == ',' || keywordAhead("and")) {
            return Joiner.AND;
        }
        if (keywordAhead("or")) {
            return Joiner.OR;
        }
        if (withMinus && keywordAhead("minus")) {
            return Joiner.MINUS;
        }
        return Joiner.NONE;
    }

    private void take(Joiner joiner) {
        if (peek() == ',') {
            pos++;
            return;
        }
        pos += switch (joiner) {
            case AND -> 3;
            case OR -> 2;
            case MINUS -> 5;
            case NONE -> 0;
        };
    }

    /** A keyword stands here when white space or a comment follows it. */
    private boolean keywordAhead(String keyword) {
        return text.regionMatches(true, pos, keyword, 0, keyword.length())
                && pos + keyword.length() < text.length() && spaceAt(pos + keyword.length());
    }

    /** Reads = or !=. */
    private boolean notEqual() {
        if (at("!=")) {
            pos += 2;
            return true;
        }
        if (peek() == '=') {
            pos++;
            return false;
        }
        throw fail("Expected = or !=, and found " + found());
    }

    private ConceptFacade comparison() {
        for (Map.Entry<String, ConceptFacade> entry : EclSymbols.COMPARISONS) {
            if (at(entry.getKey())) {
                pos += entry.getKey().length();
                return entry.getValue();
            }
        }
        throw fail("Expected a comparison, one of = != < <= > >=, and found " + found());
    }

    /** The letters that stand here; none is a fault. */
    private String word() {
        int start = pos;
        while (pos < text.length() && isLetter(text.charAt(pos))) {
            pos++;
        }
        if (pos == start) {
            throw fail("Expected a word, and found " + found());
        }
        return text.substring(start, pos);
    }

    private boolean truthAhead() {
        for (String word : List.of("true", "false")) {
            int end = pos + word.length();
            if (text.regionMatches(true, pos, word, 0, word.length())
                    && (end >= text.length() || !(isLetterOrDigit(text.charAt(end)) || "#-".indexOf(text.charAt(end)) >= 0))) {
                return true;
            }
        }
        return false;
    }

    private boolean quoteAfterBracket() {
        int save = pos;
        EclRefusal kept = furthest;
        try {
            pos++;
            ws();
            return peek() == '"';
        } catch (EclRefusal unreadable) {
            return false;
        } finally {
            pos = save;
            furthest = kept;
        }
    }

    private int wholeNumber() {
        int start = pos;
        while (pos < text.length() && isDigit(text.charAt(pos))) {
            pos++;
        }
        if (pos == start) {
            throw fail("Expected a whole number, and found " + found());
        }
        try {
            return Integer.parseInt(text.substring(start, pos));
        } catch (NumberFormatException tooLarge) {
            throw fail("A cardinality this large is not read", start);
        }
    }

    /** A number after its number sign: an integer when it is written as one and is small enough, else a decimal. */
    private Object number() {
        pos++;
        int start = pos;
        if (peek() == '-' || peek() == '+') {
            pos++;
        }
        int digits = pos;
        while (pos < text.length() && isDigit(text.charAt(pos))) {
            pos++;
        }
        if (pos == digits) {
            throw fail("Expected a number after the number sign, and found " + found());
        }
        boolean decimal = false;
        if (peek() == '.' && pos + 1 < text.length() && isDigit(text.charAt(pos + 1))) {
            decimal = true;
            pos++;
            while (pos < text.length() && isDigit(text.charAt(pos))) {
                pos++;
            }
        }
        String written = text.substring(text.charAt(start) == '+' ? start + 1 : start, pos);
        if (!decimal) {
            try {
                return Integer.valueOf(written);
            } catch (NumberFormatException tooLarge) {
                // a whole number too large for an integer is kept exactly, as a decimal
            }
        }
        return new BigDecimal(written);
    }

    /** Text between quotation marks, its escapes undone. */
    private String string(boolean wildCardLeftOut) {
        if (peek() != '"') {
            throw fail("Expected text in quotation marks, and found " + found());
        }
        int open = pos;
        pos++;
        StringBuilder value = new StringBuilder();
        while (pos < text.length() && text.charAt(pos) != '"') {
            char c = text.charAt(pos);
            if (c == '\\' && pos + 1 < text.length() && "\"\\*".indexOf(text.charAt(pos + 1)) >= 0) {
                value.append(text.charAt(pos + 1));
                pos += 2;
                continue;
            }
            if (c == '*' && wildCardLeftOut) {
                throw leftOut("Text with a wild card, an asterisk with no backslash before it," + LEFT_OUT, pos);
            }
            value.append(c);
            pos++;
        }
        if (pos >= text.length()) {
            throw fail("Text that opens with a quotation mark closes with one", open);
        }
        pos++;
        return value.toString();
    }

    // ── Characters ────────────────────────────────────────────────────────────

    /** Reads past white space and comments. */
    private void ws() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                pos++;
            } else if (at("/*")) {
                int close = text.indexOf("*/", pos + 2);
                if (close < 0) {
                    throw fail("A comment that opens closes with an asterisk and a slash");
                }
                pos = close + 2;
            } else {
                return;
            }
        }
    }

    private boolean spaceAt(int index) {
        char c = text.charAt(index);
        return c == ' ' || c == '\t' || c == '\r' || c == '\n' || text.startsWith("/*", index);
    }

    private boolean at(String symbol) {
        return text.startsWith(symbol, pos);
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private boolean takeChar(char c) {
        if (peek() == c) {
            pos++;
            return true;
        }
        return false;
    }

    private void expect(char c, String what) {
        if (peek() != c) {
            throw fail("Expected " + what + ", and found " + found());
        }
        pos++;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isLetterOrDigit(char c) {
        return isLetter(c) || isDigit(c);
    }

    /** What stands at the place being read, for a message. */
    private String found() {
        if (pos >= text.length()) {
            return "the end of the text";
        }
        int end = Math.min(text.length(), pos + 12);
        int line = text.indexOf('\n', pos);
        if (line >= 0 && line < end) {
            end = line;
        }
        String next = text.substring(pos, end).strip();
        return next.isEmpty() ? "the end of a line" : "'" + next + "'";
    }

    private EclRefusal fail(String reason) {
        return fail(reason, pos);
    }

    private EclRefusal fail(String reason, int at) {
        EclRefusal refusal = new EclRefusal(reason, text, at, false);
        if (furthest == null || at > furthest.offset()) {
            furthest = refusal;
        }
        return refusal;
    }

    private EclRefusal leftOut(String reason, int at) {
        return new EclRefusal(reason, text, at, true);
    }
}
