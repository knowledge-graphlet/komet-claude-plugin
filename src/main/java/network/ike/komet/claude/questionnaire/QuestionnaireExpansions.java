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
package network.ike.komet.claude.questionnaire;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.complexconcept.ComplexConceptText;
import network.ike.komet.claude.complexconcept.ComplexConceptWrites;
import network.ike.komet.claude.decision.ViewIdentities;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Conjunction;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Expansion;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Member;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Prerequisite;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Unsafe;
import network.ike.komet.claude.tools.GraphTools;
import network.ike.komet.document.LocalConcepts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * The Complex Concepts the questions of a {@code questionnaire} block are about, read from the
 * knowledge base: the expand operation of the explication path (ike-lab-documents topics
 * {@code anf-cif-expansion} and {@code dev-explication-plan-complex-concept}, part 7, for an
 * answer on a form).
 *
 * <p>A question's topic is a simple concept or a Complex Concept. A Complex Concept has a
 * specification in the knowledge base, a semantic of the {@code Complex concept pattern} that a
 * {@code complex-concept} block writes, and its expansion says which ANF statements an answer
 * about it states. The specification is the concept's own, so two forms that ask about one
 * Complex Concept state the same statements, and a form has no copy of it.
 *
 * <p>A statement an expansion states is named by the public id of the member, the focus or the
 * prerequisite it is about, and not by that concept's name, which differs from one view's
 * language to another's: the statement keeps its identity whoever reads the form.
 *
 * <p>A prerequisite that the specification relates to its focus by a relation of the knowledge
 * base, as {@code Due to}, is read with that relation: the Complex Concept asserts it, so its
 * statement is kept and its parts are stated only where an answer affirms it
 * ({@link QuestionnaireText.Expansion#asserted()}).
 */
public final class QuestionnaireExpansions {

    private static final Logger LOG = LoggerFactory.getLogger(QuestionnaireExpansions.class);

    private QuestionnaireExpansions() {
    }

    /**
     * Gives each entry of a form whose topic is a Complex Concept of the knowledge base that
     * concept's expansion.
     *
     * @param form a form, as its text was read
     * @param view the view the specifications are read under; null where there is no knowledge base
     * @return the form, its entries expanding where a specification says how; the form as given
     *         when there is no knowledge base to read
     */
    public static Form expand(Form form, ViewCalculator view) {
        if (view == null || !PrimitiveData.running()) {
            return form;
        }
        return form.expanded(topic -> of(topic, view));
    }

    /**
     * How an answer about a topic is expanded.
     *
     * @param topic a topic, as a form writes it
     * @param view  the view its specification is read under
     * @return the expansion its specification states; empty for a simple concept, for a concept
     *         the knowledge base lacks, and for a Complex Concept whose specification has no
     *         expansion
     */
    public static Optional<Expansion> of(String topic, ViewCalculator view) {
        Optional<Tokens.Concept> written = Tokens.concept(topic);
        if (written.isEmpty()) {
            return Optional.empty();
        }
        try {
            ViewIdentities identities = new ViewIdentities(view);
            OptionalLong concept = concept(written.get(), identities, view);
            if (concept.isEmpty()) {
                return Optional.empty();
            }
            OptionalLong specification = ComplexConceptWrites.specificationOf(PrimitiveData.publicId(concept.getAsLong()), view);
            if (specification.isEmpty()) {
                return Optional.empty();
            }
            Latest<SemanticEntityVersion> head = view.latest(specification.getAsLong());
            if (!head.isPresent() || !(head.get().fieldValues().get(0) instanceof DiTreeEntity tree)) {
                return Optional.empty();
            }
            String label = identities.label(concept.getAsLong());
            ComplexConceptText.Ref self = new ComplexConceptText.Ref(
                    new Tokens.Concept(Tokens.keyOf(label), label, identities.identifier(concept.getAsLong())), concept.getAsLong(), false);
            ComplexConceptText.Spec spec = ComplexConceptText.spec(tree,
                    new ComplexConceptText.Spec(self, Optional.empty(), Optional.empty()), identities, new ComplexConceptText.Proxies());
            return spec.shape().map(shape -> expansion(shape, token(self)));
        } catch (RuntimeException unreadable) {
            LOG.warn("The specification of the Complex Concept {} could not be read, so an answer about it is not expanded", topic,
                    unreadable);
            return Optional.empty();
        }
    }

    /**
     * The concept a topic names in the knowledge base: by its identifier, or, for a Complex
     * Concept that a block proposed under a name of its own, by that name, as the block that
     * proposed it found its identity. Nothing is asked of the store for an identity it does not
     * have.
     */
    private static OptionalLong concept(Tokens.Concept written, ViewIdentities identities, ViewCalculator view) {
        if (written.identifier().isPresent() && GraphTools.inStore(written.identifier().get())) {
            return identities.nid(written.identifier().get());
        }
        if (written.label() == null || written.label().isBlank()) {
            return OptionalLong.empty();
        }
        PublicId named = LocalConcepts.identity(written.label(), view);
        if (!PrimitiveData.get().hasPublicId(named)) {
            return OptionalLong.empty();
        }
        long nid = EntityService.get().nidForPublicId(named);
        return EntityHandle.get(nid).entity().isPresent() ? OptionalLong.of(nid) : OptionalLong.empty();
    }

    /**
     * A specification's expansion, as the form's statements are written from it.
     *
     * @param shape the expansion the specification states
     * @param whole the Complex Concept itself, as a topic is written with the identifier the knowledge base has for it
     */
    private static Expansion expansion(ComplexConceptText.Shape shape, String whole) {
        Set<String> names = new HashSet<>();
        return switch (shape) {
            case ComplexConceptText.Focused focused -> {
                // the focus is named first: its statement stands before those of the prerequisites
                String focus = name(focused.focus(), names);
                yield new QuestionnaireText.Focused(token(focused.focus()),
                        focused.prerequisites().stream()
                                .map(each -> new Prerequisite(name(each.topic(), names), token(each.topic()), value(each),
                                        each.relation().map(QuestionnaireExpansions::token))).toList(),
                        focus, Optional.of(whole));
            }
            case ComplexConceptText.Uniform uniform -> new QuestionnaireText.Uniform(
                    "or".equals(uniform.conjunction()) ? Conjunction.OR : Conjunction.AND,
                    uniform.members().stream().map(each -> new Member(name(each, names), token(each))).toList(),
                    uniform.unsafe().map(policy -> switch (policy) {
                        case "flag" -> Unsafe.FLAG;
                        case "retain" -> Unsafe.RETAIN;
                        default -> Unsafe.REFUSE;
                    }).orElse(Unsafe.REFUSE), Optional.of(whole));
        };
    }

    /** A concept as a field of a statement writes it. */
    private static String token(ComplexConceptText.Ref ref) {
        return Tokens.concept(ref.label(), ref.token().identifier().orElse(null));
    }

    /** A prerequisite's fixed value as a result is written: its interval, then its unit. */
    private static Optional<String> value(ComplexConceptText.Prerequisite prerequisite) {
        return prerequisite.value().map(value -> Tokens.interval(value.lower(), value.upper(), value.includeLower(),
                value.includeUpper()) + prerequisite.unit().map(unit -> " " + token(unit)).orElse(""));
    }

    /**
     * The name a statement about a concept keeps its identity by: the least of the concept's
     * UUIDs, so it is the same in every view and after the concept is renamed. A concept an
     * expansion names twice has a second name.
     */
    private static String name(ComplexConceptText.Ref ref, Set<String> names) {
        String base = PrimitiveData.publicId(ref.nid()).leastUuid().toString();
        String name = base;
        for (int n = 2; !names.add(name); n++) {
            name = base + "-" + n;
        }
        return name;
    }
}
