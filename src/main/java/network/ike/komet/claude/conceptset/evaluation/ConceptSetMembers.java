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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;

/**
 * The members of a concept set by name, for a list of them (IKE-Network/ike-issues#1445).
 *
 * <p>A set may have hundreds of thousands of members. A list of them is in the order of their
 * names, so every member is named before the first row is shown: the names are read on several
 * threads at once, a name a member at a time, and the run stops when it is cancelled. Nothing here
 * is of the screen; a list draws only the rows in view.
 */
public final class ConceptSetMembers {

    /** How many names are read at once. */
    private static final int READERS = Math.max(2, Runtime.getRuntime().availableProcessors());

    /**
     * The order of a list of members: by name, letter case aside, and members of one name by the
     * name as written and then by nid, so the order is the same each time.
     */
    public static final Comparator<Member> BY_NAME = Comparator
            .comparing(Member::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Member::name)
            .thenComparingLong(Member::nid);

    private ConceptSetMembers() {
    }

    /**
     * A member of a concept set, as a list shows it.
     *
     * @param nid  the nid of the concept
     * @param name the name the view gives it
     */
    public record Member(long nid, String name) {
    }

    /**
     * Names every member and puts them in the order of their names.
     *
     * @param concepts  the nids of the members
     * @param names     the name of a concept under the view; asked from several threads at once
     * @param cancelled whether the run is cancelled
     * @return the members by name
     * @throws CancellationException when the run was cancelled before every member was named
     */
    public static List<Member> byName(long[] concepts, LongFunction<String> names, BooleanSupplier cancelled) {
        List<Member> named = Arrays.stream(concepts).boxed()
                .gather(ConceptSetGatherers.untilCancelled(cancelled))
                .gather(Gatherers.mapConcurrent(READERS, nid -> new Member(nid, names.apply(nid))))
                .collect(Collectors.toCollection(ArrayList::new));
        if (cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        named.sort(BY_NAME);
        return named;
    }
}
