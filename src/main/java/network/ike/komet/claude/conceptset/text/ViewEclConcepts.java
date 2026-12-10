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

import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import network.ike.komet.claude.decision.ViewIdentities;
import network.ike.komet.document.ComponentText;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * The identifiers of ECL text on the open knowledge base, named under a view
 * (IKE-Network/ike-issues#1312). A SNOMED CT identifier and a UUID resolve to a concept the
 * knowledge base has; nothing is made for an identifier it does not have. A concept is written by
 * its SNOMED CT identifier when it has one under the view, and otherwise by a UUID.
 */
public final class ViewEclConcepts implements EclConcepts {

    private final ViewCalculator view;
    private final ViewIdentities identities;

    /**
     * @param view the view that names concepts and selects their identifiers
     */
    public ViewEclConcepts(ViewCalculator view) {
        this.view = view;
        this.identities = new ViewIdentities(view);
    }

    @Override
    public Optional<ConceptFacade> bySnomedIdentifier(String identifier) {
        return concept(identities.nid(identifier));
    }

    @Override
    public Optional<ConceptFacade> byAlternateIdentifier(String scheme, String code) {
        if (!UUID_SCHEME.equals(scheme.toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        try {
            UUID.fromString(code);
        } catch (IllegalArgumentException notUuid) {
            return Optional.empty();
        }
        return concept(identities.nid(code));
    }

    private static Optional<ConceptFacade> concept(OptionalLong nid) {
        if (nid.isEmpty() || !(EntityHandle.get(nid.getAsLong()).entity().orElse(null) instanceof ConceptEntity<?>)) {
            return Optional.empty();
        }
        return Optional.of(EntityProxy.Concept.make(nid.getAsLong()));
    }

    @Override
    public String identifier(ConceptFacade concept) {
        Optional<String> sctid = ComponentText.sctid(view, concept.nid());
        if (sctid.isPresent()) {
            return sctid.get();
        }
        UUID uuid = ComponentText.leastUuid(concept.nid()).orElseGet(() -> concept.publicId().asUuidArray()[0]);
        return UUID_SCHEME + "#" + uuid;
    }

    @Override
    public Optional<String> term(ConceptFacade concept) {
        String name = ComponentText.name(view, concept.nid());
        return name == null || name.isBlank() || name.indexOf('|') >= 0 ? Optional.empty() : Optional.of(name.strip());
    }
}
