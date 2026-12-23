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
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.common.util.uuid.UuidUtil;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.text.EclConcepts;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * What the tests of the ECL reader and writer share: concepts for the identifiers a text names,
 * a tree written as one line so two trees are compared by what they say and not by their vertex
 * identities, and the examples of SNOMED's repository.
 */
final class EclTestSupport {

    private static final UUID NAMESPACE = UUID.fromString("5b0d3f72-8e14-5c69-a2f7-4d9c1e6b8a03");
    private static final String EXAMPLES = "ecl-examples-from-snomed-repository.txt";

    private EclTestSupport() {
    }

    /**
     * Concepts minted from identifiers: every SNOMED CT identifier and every alternate identifier
     * a text names is a concept, unless the test says the identifier is not known.
     */
    static final class Minted implements EclConcepts {

        private final Map<Long, String> identifiers = new HashMap<>();
        private final Map<Long, String> terms = new HashMap<>();
        private final Set<String> unknown = new HashSet<>();

        /** Says that no concept has an identifier. */
        Minted unknown(String identifier) {
            unknown.add(identifier);
            return this;
        }

        /** Gives the concept of an identifier a term to be written with it. */
        Minted term(String identifier, String term) {
            terms.put(concept(identifier).nid(), term);
            return this;
        }

        /** The concept of an identifier, as a text that names the identifier is read. */
        ConceptFacade concept(String identifier) {
            UUID uuid = identifier.indexOf('#') < 0
                    ? UuidUtil.fromSNOMED(identifier) : UuidT5Generator.get(NAMESPACE, identifier);
            EntityProxy.Concept concept = EntityProxy.Concept.make(identifier, uuid);
            identifiers.put(concept.nid(), identifier);
            return concept;
        }

        @Override
        public Optional<ConceptFacade> bySnomedIdentifier(String identifier) {
            return unknown.contains(identifier) ? Optional.empty() : Optional.of(concept(identifier));
        }

        @Override
        public Optional<ConceptFacade> byAlternateIdentifier(String scheme, String code) {
            String identifier = scheme + "#" + code;
            return unknown.contains(identifier) ? Optional.empty() : Optional.of(concept(identifier));
        }

        @Override
        public String identifier(ConceptFacade concept) {
            String identifier = identifiers.get(concept.nid());
            if (identifier == null) {
                throw new IllegalStateException("a concept this test did not mint");
            }
            return identifier;
        }

        @Override
        public Optional<String> term(ConceptFacade concept) {
            return Optional.ofNullable(terms.get(concept.nid()));
        }
    }

    /**
     * A specification's tree on one line: each vertex as its meaning, what it is set to in square
     * brackets, and its children in round ones; a concept reference as its identifier, Any
     * concept as an asterisk.
     */
    static String outline(DiTreeEntity tree, EclConcepts concepts) {
        return outline(ConceptSetSpecificationExpression.from(tree).root().expression().orElseThrow(), concepts);
    }

    static String outline(ConceptSetSpecification vertex, EclConcepts concepts) {
        if (vertex instanceof ConceptReference reference) {
            return reference.concept().map(concept -> name(concept, concepts)).orElse("?");
        }
        if (vertex instanceof ConceptSetSpecification.AnyConcept) {
            return "*";
        }
        StringBuilder text = new StringBuilder(vertex.semantic().name());
        if (vertex instanceof AttributeRefinement attribute && attribute.literal().isPresent()) {
            text.append('[').append(comparison(attribute.comparison().orElseThrow())).append(' ')
                    .append(literal(attribute.literal().get())).append(']');
        }
        if (vertex instanceof AttributeCount count) {
            text.append('[').append(count.least().orElseThrow()).append("..")
                    .append(count.greatest().isPresent() ? String.valueOf(count.greatest().getAsInt()) : "*")
                    .append(']');
        }
        if (vertex instanceof HistoryExtension history && history.profile().isPresent()) {
            text.append('[').append(profile(history.profile().get())).append(']');
        }
        if (vertex instanceof TimeFilter filter) {
            text.append('[').append(comparison(filter.comparison().orElseThrow())).append(' ')
                    .append(filter.time().orElseThrow()).append(']');
        }
        StringJoiner children = new StringJoiner(", ", "(", ")");
        for (ConceptSetSpecification child : vertex.children()) {
            children.add(outline(child, concepts));
        }
        return text.append(children).toString();
    }

    private static String name(ConceptFacade concept, EclConcepts concepts) {
        if (concept.nid() == KernelConcept.ACTIVE_STATE.nid()) {
            return "active";
        }
        if (concept.nid() == KernelConcept.INACTIVE_STATE.nid()) {
            return "inactive";
        }
        return concepts.identifier(concept);
    }

    private static String comparison(ConceptFacade comparison) {
        long nid = comparison.nid();
        if (nid == KometConcept.EQUAL_TO.nid()) {
            return "=";
        }
        if (nid == KometConcept.LESS_THAN.nid()) {
            return "<";
        }
        if (nid == KometConcept.LESS_THAN_OR_EQUAL_TO.nid()) {
            return "<=";
        }
        if (nid == KometConcept.GREATER_THAN.nid()) {
            return ">";
        }
        if (nid == KometConcept.GREATER_THAN_OR_EQUAL_TO.nid()) {
            return ">=";
        }
        return "not a comparison";
    }

    private static String literal(Object literal) {
        return switch (literal) {
            case BigDecimal decimal -> "#" + decimal.toPlainString() + " decimal";
            case Integer integer -> "#" + integer;
            case String string -> "\"" + string + "\"";
            default -> String.valueOf(literal);
        };
    }

    private static String profile(ConceptFacade profile) {
        long nid = profile.nid();
        if (nid == KometConcept.MINIMUM_HISTORY_PROFILE.nid()) {
            return "MIN";
        }
        if (nid == KometConcept.MODERATE_HISTORY_PROFILE.nid()) {
            return "MOD";
        }
        if (nid == KometConcept.MAXIMUM_HISTORY_PROFILE.nid()) {
            return "MAX";
        }
        return "not a profile";
    }

    /**
     * The example constraints of SNOMED's repository, in the repository's order, each under its
     * file name without the folder and the extension: {@code 2.3_Attribute}.
     */
    static Map<String, String> examples() {
        Map<String, String> examples = new LinkedHashMap<>();
        InputStream resource = EclTestSupport.class.getResourceAsStream(EXAMPLES);
        if (resource == null) {
            throw new IllegalStateException("the examples are not beside this class: " + EXAMPLES);
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            String name = null;
            StringBuilder text = new StringBuilder();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.startsWith("== ") && line.endsWith(" ==")) {
                    if (name != null) {
                        examples.put(name, text.toString().stripTrailing());
                    }
                    String path = line.substring(3, line.length() - 3);
                    name = path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.txt$", "");
                    text.setLength(0);
                } else if (name != null) {
                    text.append(line).append('\n');
                }
            }
            if (name != null) {
                examples.put(name, text.toString().stripTrailing());
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return examples;
    }
}
