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

import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers.Member;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The members of a concept set by name ({@link ConceptSetMembers}): every member named, in the
 * order of the names, for a set of hundreds of thousands as for a set of three.
 */
class ConceptSetMembersTest {

    @Test
    void theMembersAreInTheOrderOfTheirNamesLetterCaseAside() {
        Map<Long, String> names = Map.of(1L, "pear", 2L, "Apple", 3L, "fig", 4L, "Banana");
        List<Member> members = ConceptSetMembers.byName(new long[] {1, 2, 3, 4}, names::get, () -> false);

        assertEquals(List.of("Apple", "Banana", "fig", "pear"), members.stream().map(Member::name).toList());
        assertEquals(List.of(2L, 4L, 3L, 1L), members.stream().map(Member::nid).toList());
    }

    @Test
    void membersOfOneNameKeepOneOrderEachTime() {
        long[] concepts = {9, 7, 8, 6};
        List<Member> members = ConceptSetMembers.byName(concepts, nid -> nid == 6 ? "same" : nid == 7 ? "Same" : "same",
                () -> false);

        // "Same" before "same" as written, and the two written alike by their nids.
        assertEquals(List.of(7L, 6L, 8L, 9L), members.stream().map(Member::nid).toList());
        assertEquals(members, ConceptSetMembers.byName(new long[] {6, 8, 9, 7},
                nid -> nid == 7 ? "Same" : "same", () -> false));
    }

    @Test
    void everyMemberOfALargeSetIsNamedAndTheNamesAreReadOnMoreThanOneThread() {
        int size = 300_000;
        long[] concepts = LongStream.rangeClosed(1, size).toArray();
        java.util.Set<Thread> readers = java.util.concurrent.ConcurrentHashMap.newKeySet();

        List<Member> members = ConceptSetMembers.byName(concepts, nid -> {
            readers.add(Thread.currentThread());
            return String.format("Member %06d", size - nid);
        }, () -> false);

        assertEquals(size, members.size());
        assertEquals("Member 000000", members.getFirst().name());
        assertEquals(size, members.getFirst().nid());
        assertEquals(String.format("Member %06d", size - 1), members.getLast().name());
        for (int row = 1; row < size; row++) {
            assertTrue(members.get(row - 1).name().compareTo(members.get(row).name()) < 0, "row " + row);
        }
        assertTrue(readers.size() > 1, "the names were read on " + readers.size() + " thread");
    }

    @Test
    void aRunThatIsCancelledStopsReadingNamesAndGivesNoList() {
        long[] concepts = LongStream.rangeClosed(1, 100_000).toArray();
        AtomicInteger read = new AtomicInteger();

        assertThrows(CancellationException.class, () -> ConceptSetMembers.byName(concepts,
                nid -> "Member " + read.incrementAndGet(), () -> read.get() >= 1_000));

        assertTrue(read.get() < 50_000, "reading stopped soon after the run was cancelled, at " + read.get());
    }

    @Test
    void aSetOfNoMembersIsAnEmptyList() {
        assertEquals(List.of(), ConceptSetMembers.byName(new long[0], nid -> "never asked", () -> false));
    }
}
