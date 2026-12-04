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
package network.ike.komet.claude.authoring;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.terms.ConceptFacade;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.document.DocumentConceptWriter;
import network.ike.komet.document.SemanticVersions;

import java.util.Collection;

/**
 * Writes one concept a document names, ahead of the block that names it, the way the block would
 * have: through {@link BlockConcepts}, so by {@link ConceptProposalWriter}, under the identity its
 * name derives and with the seed's stated definition. A block written later finds the concept in
 * the store and writes only what it states. A statement is given the complex concept its sentence
 * names the same way, in the module complex concepts are written in.
 */
public final class DocumentConceptWrites implements DocumentConceptWriter {

    /** Public no-arg constructor required by {@link java.util.ServiceLoader}. */
    public DocumentConceptWrites() {
    }

    @Override
    public String write(PublicId concept, String fqn, Collection<String> others, ViewCalculator view, EditCoordinate edit, long module) {
        write("Document concept: " + fqn, concept, fqn, others, view, edit, ConceptFacade.make(module));
        return "Created the concept “" + fqn + "”. It is not published yet: publish it to keep it.";
    }

    /**
     * The complex concept is written as a promotion writes one ({@link network.ike.komet.claude.complexconcept.PromoteToComplexConcept}),
     * in the Complex concepts module with the sentence as its name, and with the seed's definition since
     * a sentence names no parent. Its specification is left to the complex concept editor.
     */
    @Override
    public String writeComplex(PublicId concept, String fqn, Collection<String> others, ViewCalculator view, EditCoordinate edit) {
        write("Document statement: " + fqn, concept, fqn, others, view, edit, IkeConcept.COMPLEX_CONCEPTS_MODULE);
        return "Created the complex concept “" + fqn + "”, with no specification yet. It is not published yet: publish it to keep it.";
    }

    private static void write(String change, PublicId concept, String fqn, Collection<String> others, ViewCalculator view,
                              EditCoordinate edit, ConceptFacade module) {
        if (SemanticVersions.exists(concept, view)) {
            throw new IllegalStateException("The knowledge base already has “" + fqn + "”; nothing was written.");
        }
        BlockConcepts writer = new BlockConcepts(change, view,
                ConceptFacade.make(edit.getAuthorNidForChanges()), module, ConceptFacade.make(edit.getDefaultPathNid()));
        try {
            writer.concept(concept, fqn, others);
        } catch (RuntimeException e) {
            writer.rollback();
            throw e;
        }
    }
}
