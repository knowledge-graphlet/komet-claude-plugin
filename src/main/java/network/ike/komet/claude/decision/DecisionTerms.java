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
package network.ike.komet.claude.decision;

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.terms.KernelConcept;

import java.util.Locale;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * The concepts the decision-tree profile reads vertices by, as nids: the node and measure kinds,
 * the property keys, the measure semantics, the basis kinds and the derivation kinds
 * {@code DecisionTreeSet} declares in the IKE starter set, and the kernel's concept-reference and
 * interval-role keys the tree reuses. {@link #fromBindings()} resolves them through the store
 * once; {@link #synthetic()} numbers them arbitrarily, so the profile and its rollback are
 * testable with no store at all, since nothing in either depends on what a nid is beyond its
 * identity. The one term the starter set declares after the bindings this build reads,
 * {@code Share of the subject group}, is resolved by the identity its name derives there, and is
 * zero on a store that predates it.
 */
public record DecisionTerms(
        long decisionNode, long alternativeNode, long chanceNode, long eventNode, long outcomeNode,
        long probabilityMeasure, long moneyCostMeasure, long healthCostMeasure, long countCostMeasure, long parameterMeasure,
        long statement, long derivedFrom, long operands, long measureBasis, long basisSource, long treeReference,
        long inputKind, long residual,
        long shareAtNode, long moneySemantic, long healthSemantic,
        long estimatedBasis, long citedBasis, long derivedBasis,
        long complement, long product, long cumulativeHazard, long bayesPosterior, long bayesMarginal,
        long conceptReference, long intervalLowerBound, long intervalUpperBound,
        long lowerBoundOpen, long upperBoundOpen, long unitOfMeasure,
        long shareOfSubjectGroup) {

    /**
     * The public id of {@code Share of the subject group (IkeFoundation)}, the measure semantic of a
     * share a statement determined ({@code dev-decision-point-knowledge}, "Terminology"): the type-5
     * identity the starter set derives from that name in its own namespace, so a store holding the
     * term is read by identity before the bindings carry it, and a store without it reads the scale
     * by its candidate's name.
     */
    public static final PublicId SHARE_OF_SUBJECT_GROUP = PublicIds.of("8db579c1-8a4a-527c-ab16-b7a3001c59e3");

    /** The terms as the running store numbers them. */
    public static DecisionTerms fromBindings() {
        return new DecisionTerms(
                KometConcept.DECISION_NODE.nid(), KometConcept.ALTERNATIVE_NODE.nid(), KometConcept.CHANCE_NODE.nid(),
                KometConcept.EVENT_NODE.nid(), KometConcept.OUTCOME_NODE.nid(),
                KometConcept.PROBABILITY_MEASURE.nid(), KometConcept.MONEY_COST_MEASURE.nid(),
                KometConcept.HEALTH_COST_MEASURE.nid(), KometConcept.COUNT_COST_MEASURE.nid(), KometConcept.PARAMETER_MEASURE.nid(),
                KometConcept.STATEMENT.nid(), KometConcept.DERIVED_FROM.nid(), KometConcept.DERIVATION_OPERANDS.nid(),
                KometConcept.MEASURE_BASIS.nid(), KometConcept.BASIS_SOURCE.nid(), KometConcept.TREE_REFERENCE.nid(),
                KometConcept.INPUT_KIND.nid(), KometConcept.RESIDUAL.nid(),
                KometConcept.SHARE_AT_NODE.nid(), KometConcept.MONEY_SEMANTIC.nid(), KometConcept.HEALTH_SEMANTIC.nid(),
                KometConcept.ESTIMATED_BASIS.nid(), KometConcept.CITED_BASIS.nid(), KometConcept.DERIVED_BASIS.nid(),
                KometConcept.COMPLEMENT_DERIVATION.nid(), KometConcept.PRODUCT_DERIVATION.nid(),
                KometConcept.CUMULATIVE_HAZARD_DERIVATION.nid(), KometConcept.BAYES_POSTERIOR_DERIVATION.nid(),
                KometConcept.BAYES_MARGINAL_DERIVATION.nid(),
                KernelConcept.CONCEPT_REFERENCE.nid(), KernelConcept.INTERVAL_LOWER_BOUND.nid(),
                KernelConcept.INTERVAL_UPPER_BOUND.nid(), KernelConcept.LOWER_BOUND_OPEN.nid(),
                KernelConcept.UPPER_BOUND_OPEN.nid(), KernelConcept.UNIT_OF_MEASURE.nid(),
                PrimitiveData.get().hasPublicId(SHARE_OF_SUBJECT_GROUP) ? PrimitiveData.nid(SHARE_OF_SUBJECT_GROUP) : 0L);
    }

    /** Distinct arbitrary nids, for a profile read with no store. */
    public static DecisionTerms synthetic() {
        long[] nid = new long[36];
        for (int i = 0; i < nid.length; i++) {
            nid[i] = -1_000 - i;
        }
        return new DecisionTerms(nid[0], nid[1], nid[2], nid[3], nid[4], nid[5], nid[6], nid[7], nid[8], nid[9],
                nid[10], nid[11], nid[12], nid[13], nid[14], nid[15], nid[16], nid[17], nid[18], nid[19], nid[20],
                nid[21], nid[22], nid[23], nid[24], nid[25], nid[26], nid[27], nid[28], nid[29], nid[30], nid[31],
                nid[32], nid[33], nid[34], nid[35]);
    }

    /** Whether a nid names one of the derivation kinds with a native implementation. */
    public boolean isDerivationKind(long nid) {
        return nid == complement || nid == product || nid == cumulativeHazard || nid == bayesPosterior
                || nid == bayesMarginal;
    }

    /** How many operands a derivation kind reads, when that is fixed; empty for a product, which reads two or more. */
    public OptionalInt arity(long kind) {
        if (kind == complement) {
            return OptionalInt.of(1);
        }
        if (kind == cumulativeHazard) {
            return OptionalInt.of(2);
        }
        if (kind == bayesPosterior || kind == bayesMarginal) {
            return OptionalInt.of(3);
        }
        return OptionalInt.empty();
    }

    /**
     * The derivation kind a written name means, case and spacing aside and with or without the
     * word derivation, as the documentation build reads it: {@code Complement},
     * {@code cumulative hazard}, {@code BayesPosterior}. Empty for any other name.
     */
    public OptionalLong derivationKind(String name) {
        if (name == null) {
            return OptionalLong.empty();
        }
        String bare = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (bare.endsWith("derivation")) {
            bare = bare.substring(0, bare.length() - "derivation".length());
        }
        return switch (bare) {
            case "complement" -> OptionalLong.of(complement);
            case "product" -> OptionalLong.of(product);
            case "cumulativehazard" -> OptionalLong.of(cumulativeHazard);
            case "bayesposterior" -> OptionalLong.of(bayesPosterior);
            case "bayesmarginal" -> OptionalLong.of(bayesMarginal);
            default -> OptionalLong.empty();
        };
    }
}
