/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.komet.framework.observable.ObservableField;
import dev.ikm.komet.framework.observable.ObservableStamp;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.klfields.KlDiTreeEditorFieldFactory;
import dev.ikm.komet.layout.InlineEditSaver;
import dev.ikm.komet.layout.version.field.KlField;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import network.ike.foundation.ike.bindings.IkePattern;

/**
 * Makes the editor of a concept set specification's tree wherever its semantic is shown
 * (IKE-Network/ike-issues#1445): the plugin's answer to the lookup by pattern that the field
 * helper makes for a tree field, {@code KlDiTreeEditorFields}. It edits the tree field of the
 * Concept set specification pattern and of no other.
 */
public final class ConceptSetSpecificationFieldFactory implements KlDiTreeEditorFieldFactory {

    /** Creates the factory; the service loader does. */
    public ConceptSetSpecificationFieldFactory() {
    }

    @Override
    public boolean editsPattern(long patternNid, ViewCalculator viewCalculator) {
        return patternNid == IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid();
    }

    @Override
    public KlField<DiTreeEntity> create(ObservableField<DiTreeEntity> observableField, ViewProperties viewProperties,
                                        ObservableStamp stamp4field, InlineEditSaver inlineEditSaver) {
        return new ConceptSetSpecificationField(observableField, viewProperties, stamp4field, inlineEditSaver);
    }
}
