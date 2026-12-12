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
 * The members of a concept set: the concepts its specification matches, and the view they were
 * computed under (IKE-Network/ike-issues#1445). A specification has no members of its own: the same
 * specification under another view, or under the same view after an edit, may match other concepts,
 * so a result always names its view.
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
     * How many members the set has under the view, in words: {@code 12,400 members}, {@code 1 member},
     * or {@code No members}.
     *
     * @return the count, as it is shown to a person and given to the Assistant
     */
    public String memberCount() {
        int size = size();
        return size == 0 ? "No members" : String.format("%,d", size) + (size == 1 ? " member" : " members");
    }

    /**
     * The STAMP of the view the members were computed under, in words.
     *
     * @return the line, as {@link ViewStampWording} writes it
     */
    public String viewStamp() {
        return ViewStampWording.of(view);
    }

    /**
     * @param concept a concept
     * @return whether the specification yields it
     */
    public boolean contains(ConceptFacade concept) {
        return conceptNids.contains(concept.nid());
    }
}
