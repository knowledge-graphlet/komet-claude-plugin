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

import dev.ikm.tinkar.common.util.time.DateTimeUtil;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.terms.ConceptFacade;
import org.eclipse.collections.api.set.primitive.ImmutableLongSet;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * The members of a concept set: the concepts its specification matches, the view they were
 * computed under, and when (IKE-Network/ike-issues#1445). A specification has no members of its
 * own: the same specification under another view, under the same view after an edit, or after
 * changes the view sees are published, may match other concepts, so a result always names its view
 * and the time it was counted at.
 *
 * @param view        the view the specification was evaluated under
 * @param conceptNids the concepts it yields; nids are for this run of the store only and are
 *                    never written anywhere
 * @param countedAt   when the evaluation began reading the store, in epoch milliseconds: a change
 *                    published after it may not be in the result
 * @param readsSets   whether the specification reads the members of sets (it has a Member of):
 *                    only then can a change to a set's saved members, or to a concept set
 *                    specification, change the result
 */
public record ConceptSetSpecificationResult(ViewCoordinateRecord view, ImmutableLongSet conceptNids,
                                            long countedAt, boolean readsSets) {

    /** How a time is written down with members: to the millisecond, so that read back it is the same time. */
    private static final DateTimeFormatter WRITTEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /**
     * A result counted now, of a specification taken to read the members of sets.
     *
     * @param view        the view the specification was evaluated under
     * @param conceptNids the concepts it yields
     */
    public ConceptSetSpecificationResult(ViewCoordinateRecord view, ImmutableLongSet conceptNids) {
        this(view, conceptNids, System.currentTimeMillis(), true);
    }

    /**
     * A result counted at a time, of a specification taken to read the members of sets.
     *
     * @param view        the view the specification was evaluated under
     * @param conceptNids the concepts it yields
     * @param countedAt   when it was counted, in epoch milliseconds
     */
    public ConceptSetSpecificationResult(ViewCoordinateRecord view, ImmutableLongSet conceptNids, long countedAt) {
        this(view, conceptNids, countedAt, true);
    }

    /**
     * When the members were counted, as a person reads it: to the minute, in the time zone of this
     * machine, as the view's STAMP line writes a time.
     *
     * @return the time, as {@code 2026-12-12 14:32}
     */
    public String countedAtShown() {
        return shown(countedAt);
    }

    /**
     * A time as a person reads it beside members: to the minute, in the time zone of this machine.
     *
     * @param time a time, in epoch milliseconds
     * @return the time, as {@code 2026-12-12 14:32}
     */
    public static String shown(long time) {
        return DateTimeUtil.format(time, DateTimeUtil.FORMATTER, ZoneId.systemDefault());
    }

    /**
     * When the members were counted, as it is written down: to the millisecond, in UTC.
     *
     * @return the time, as {@code 2026-12-12 22:32:05.123 UTC}
     */
    public String countedAtWritten() {
        return written(countedAt);
    }

    /**
     * A time as it is written down with members: to the millisecond, in UTC, so that read back it
     * is the same time, and a change published a moment before it is not taken for one after.
     *
     * @param time a time, in epoch milliseconds
     * @return the time, as {@code 2026-12-12 22:32:05.123 UTC}
     */
    public static String written(long time) {
        return WRITTEN.format(Instant.ofEpochMilli(time).atOffset(ZoneOffset.UTC)) + " UTC";
    }

    /**
     * A time written down by {@link #written}, read back.
     *
     * @param written the time without its {@code UTC}, as {@code 2026-12-12 22:32:05.123}
     * @return the time, in epoch milliseconds
     */
    public static long readWritten(String written) {
        return LocalDateTime.parse(written, WRITTEN).toInstant(ZoneOffset.UTC).toEpochMilli();
    }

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
