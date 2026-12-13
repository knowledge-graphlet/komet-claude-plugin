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
package network.ike.komet.claude.conceptset.editor;

import network.ike.komet.claude.conceptset.ConceptSetMemberSave;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * What the editor's Save members… saves through: the host knows which concept names the set that
 * is being specified, the view and who is writing ({@link ConceptSetMemberSave} does the work).
 * Every method is called off the JavaFX application thread: a set can have hundreds of thousands
 * of members.
 */
public interface ConceptSetMemberSaver {

    /**
     * Where the members can be saved: the set that is being specified first, then the knowledge
     * base's other enumerated sets, by name.
     *
     * @return the sets; empty while the specification is of no named set, which has nowhere to
     *         save its members
     */
    List<ConceptSetMemberSave.Target> targets();

    /**
     * Works out what saving to a set would do, writing nothing.
     *
     * @param target    the set to save to
     * @param members   the members, and the view they were worked out under
     * @param cancelled whether the person gave up waiting
     * @return what the save would add, retire and leave, or why it is not made
     */
    ConceptSetMemberSave.Plan plan(ConceptSetMemberSave.Target target, ConceptSetSpecificationResult members,
                                   BooleanSupplier cancelled);

    /**
     * Saves the members to a set as one unpublished change.
     *
     * @param target    the set to save to
     * @param members   the members, and the view they were worked out under
     * @param cancelled whether the person gave up; a save given up part way leaves nothing written
     * @return what was saved, or why nothing was
     */
    ConceptSetMemberSave.Saved save(ConceptSetMemberSave.Target target, ConceptSetSpecificationResult members,
                                    BooleanSupplier cancelled);

    /**
     * The members the set that is being specified has saved: how many, when they were counted, and
     * whether the view sees changes published after that, which may make them out of date.
     *
     * @param cancelled whether the person gave up waiting
     * @return the saved members; empty while the specification is of no named set, or while that
     *         set has no published enumerated members
     */
    default Optional<ConceptSetMemberSave.SavedMembers> saved(BooleanSupplier cancelled) {
        return Optional.empty();
    }
}
