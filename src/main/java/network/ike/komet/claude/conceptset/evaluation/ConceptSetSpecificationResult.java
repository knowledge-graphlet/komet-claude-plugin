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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.terms.ConceptFacade;
import org.eclipse.collections.api.set.primitive.ImmutableLongSet;

/**
 * The concepts a concept set specification yields, and the view they were computed under
 * (IKE-Network/ike-issues#1445). A specification has no set of its own: the same specification under
 * another view, or under the same view after an edit, may yield other concepts, so a result always
 * names its view.
 *
 * @param view        the view the specification was evaluated under
 * @param conceptNids the concepts it yields; nids are for this run of the store only and are
 *                    never written anywhere
 */
public record ConceptSetSpecificationResult(ViewCoordinateRecord view, ImmutableLongSet conceptNids) {

    /** @return how many concepts the specification yields */
    public int size() {
        return conceptNids.size();
    }

    /**
     * @param concept a concept
     * @return whether the specification yields it
     */
    public boolean contains(ConceptFacade concept) {
        return conceptNids.contains(concept.nid());
    }
}
