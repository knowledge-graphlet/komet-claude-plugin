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

import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.PrimitiveDataService;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster.CommitNotification;
import dev.ikm.tinkar.coordinate.stamp.StampCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.calculator.StampCalculatorWithCache;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntity;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Whether changes were published after a time that a view sees: what tells that a concept set's
 * members, worked out at that time under that view, may be out of date
 * (IKE-Network/ike-issues#1445; KEC, 2026-12-12).
 *
 * <p>A change is a committed stamp. A view sees it when the stamp is on the view's route: on the
 * view's path or a path it inherits from, no later than the view's position, and in a module the
 * view allows. A change the view does not see cannot change what the view reads, so it never makes
 * members out of date: under a view of a fixed time, a change published later is not seen. The
 * records the store keeps of its transactions are bookkeeping, in a module of their own, and are
 * never a change.
 *
 * <p>The answer is "may be": a change the view sees may or may not touch what the specification
 * reads. Telling which would mean evaluating again, which is what Count again is for. One kind of
 * change is told apart: a commit that changes only the saved members of sets (their membership
 * patterns, the names of and comments on those patterns, and their memberships) and concept set
 * specifications cannot change the members of a specification that reads no set's members, so for
 * such a specification it is passed over. Saving members, and publishing the specification just counted, would
 * otherwise say at once that the count may be out of date.
 *
 * <p>The commits Komet makes to the open store are heard from the moment this class is first used
 * with it, and kept while that store is open, so a time since then is answered from them. An
 * earlier time, such as when saved members were counted, is answered by reading every stamp of the
 * store once for the route and the time. Another store opened in the same run starts afresh: a
 * stamp's nid in one store means nothing in another.
 */
public final class LaterChanges {

    /** A route, a time and a time passed over that the store's stamps were read for. */
    private record Read(StampCoordinateRecord route, long after, long passOver) {
    }

    /**
     * What is heard of one store.
     *
     * @param store     the store
     * @param since     when its commits began to be heard: a time before it is answered from its stamps
     * @param commits   the commits heard, oldest first
     * @param storeRead the newest change the store had for a route after a time, by route and
     *                  time; the smallest long for none
     */
    private record Heard(PrimitiveDataService store, long since, List<CommitNotification> commits,
                         Map<Read, Long> storeRead) {
    }

    private static final Object LOCK = new Object();
    private static volatile Heard heard;

    static {
        CommitBroadcaster.subscribe(commit -> current().commits().add(commit));
    }

    private LaterChanges() {
    }

    /**
     * Begins hearing the commits of the open store, when it has not yet. An evaluation calls this
     * before it reads the store, so every change after its start is heard.
     */
    public static void listen() {
        current();
    }

    /** What is heard of the open store; begun afresh when the store is another than before. */
    private static Heard current() {
        PrimitiveDataService store = PrimitiveData.get();
        Heard now = heard;
        if (now != null && now.store() == store) {
            return now;
        }
        synchronized (LOCK) {
            if (heard == null || heard.store() != store) {
                heard = new Heard(store, System.currentTimeMillis(), new CopyOnWriteArrayList<>(),
                        new ConcurrentHashMap<>());
            }
            return heard;
        }
    }

    /**
     * The newest change a view sees that was published after a time.
     *
     * @param view       the view
     * @param after      the time, in epoch milliseconds
     * @param setsMatter whether the members were worked out by a specification that reads the
     *                   members of sets; when not, a commit that changes only sets is passed over
     * @return the commit time of the newest such change; empty when there is none
     */
    public static OptionalLong newestSeenAfter(ViewCoordinateRecord view, long after, boolean setsMatter) {
        return newestSeenAfter(view, after, setsMatter, Long.MIN_VALUE);
    }

    /**
     * The newest change a view sees that was published after a time, passing over the changes
     * published at one moment: the publishing of saved members, which is no change to them.
     *
     * @param view       the view
     * @param after      the time, in epoch milliseconds
     * @param setsMatter whether the members were worked out by a specification that reads the
     *                   members of sets; when not, a commit that changes only sets is passed over
     * @param passOver   the commit time of the changes passed over; the smallest long for none
     * @return the commit time of the newest such change; empty when there is none
     */
    public static OptionalLong newestSeenAfter(ViewCoordinateRecord view, long after, boolean setsMatter,
                                               long passOver) {
        Heard of = current();
        StampCalculatorWithCache route = StampCalculatorWithCache.getCalculator(view.stampCoordinate());
        OptionalLong bookkeeping = bookkeeping();
        AtomicLong newest = new AtomicLong(Long.MIN_VALUE);
        for (CommitNotification commit : of.commits()) {
            if (commit.commitTime() > after && commit.commitTime() != passOver
                    && (setsMatter || !onlyOfSets(commit))) {
                for (long stampNid : commit.stampNids()) {
                    seen(route, bookkeeping, Entity.getStamp(stampNid), after, passOver, newest);
                }
            }
        }
        if (after < of.since()) {
            // Read once for a route and a time: what the store had then does not change, and what
            // was committed since is in the commits heard. A stamp does not say what it changed,
            // so here a change to sets is not passed over.
            long stored = of.storeRead().computeIfAbsent(new Read(view.stampCoordinate(), after, passOver), read -> {
                AtomicLong inStore = new AtomicLong(Long.MIN_VALUE);
                EntityService.get().forEachStampEntity(stamp -> seen(route, bookkeeping, stamp, after, passOver,
                        inStore));
                return inStore.get();
            });
            newest.accumulateAndGet(stored, Math::max);
        }
        return newest.get() == Long.MIN_VALUE ? OptionalLong.empty() : OptionalLong.of(newest.get());
    }

    /**
     * The newest change of one commit that a view sees and that was published after a time.
     *
     * @param view       the view
     * @param after      the time, in epoch milliseconds
     * @param commit     a commit Komet heard
     * @param setsMatter whether the members were worked out by a specification that reads the
     *                   members of sets; when not, a commit that changes only sets is passed over
     * @return the commit time when the view sees a change of it published after the time; empty
     *         otherwise
     */
    public static OptionalLong seenAfter(ViewCoordinateRecord view, long after, CommitNotification commit,
                                         boolean setsMatter) {
        if (commit.commitTime() <= after || (!setsMatter && onlyOfSets(commit))) {
            return OptionalLong.empty();
        }
        StampCalculatorWithCache route = StampCalculatorWithCache.getCalculator(view.stampCoordinate());
        OptionalLong bookkeeping = bookkeeping();
        AtomicLong newest = new AtomicLong(Long.MIN_VALUE);
        for (long stampNid : commit.stampNids()) {
            seen(route, bookkeeping, Entity.getStamp(stampNid), after, Long.MIN_VALUE, newest);
        }
        return newest.get() == Long.MIN_VALUE ? OptionalLong.empty() : OptionalLong.of(newest.get());
    }

    /**
     * Whether a commit changes only sets: the saved members of sets, which are a pattern whose
     * purpose is Set membership, its names and their dialects, the comments on it and its
     * memberships, and concept set specifications. A commit that changed nothing it names is not of sets only.
     */
    static boolean onlyOfSets(CommitNotification commit) {
        if (commit.componentNids().length == 0) {
            return false;
        }
        for (long nid : commit.componentNids()) {
            boolean ofSets = switch (EntityHandle.get(nid).orNull()) {
                // the commit's own stamp, which a commit lists among what it changed
                case StampEntity<?> _ -> true;
                case PatternEntity<?> pattern -> isMembership(pattern);
                // a specification, a membership, or a semantic about a membership pattern: its
                // names, the dialects of those names, and the comment on it
                case SemanticEntity<?> semantic -> semantic.patternNid() == IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()
                        || EntityHandle.get(semantic.patternNid()).orNull() instanceof PatternEntity<?> of && isMembership(of)
                        || aboutMembership(semantic.referencedComponentNid());
                case null, default -> false;
            };
            if (!ofSets) {
                return false;
            }
        }
        return true;
    }

    /** Whether a pattern is a set's saved members: its purpose is Set membership, or the term that one replaced. */
    /**
     * Whether a component is a membership pattern, or a semantic that is about one through the
     * semantics it refers to: a dialect of a name of the pattern, say.
     */
    private static boolean aboutMembership(long nid) {
        for (int step = 0; step < 8; step++) {
            switch (EntityHandle.get(nid).orNull()) {
                case PatternEntity<?> pattern -> {
                    return isMembership(pattern);
                }
                case SemanticEntity<?> semantic -> nid = semantic.referencedComponentNid();
                case null, default -> {
                    return false;
                }
            }
        }
        return false;
    }

    private static boolean isMembership(PatternEntity<?> pattern) {
        if (pattern.versions().isEmpty()) {
            return false;
        }
        long purpose = ((PatternEntityVersion) pattern.versions().getLast()).semanticPurposeNid();
        return has(IkeConcept.SET_MEMBERSHIP) && purpose == IkeConcept.SET_MEMBERSHIP.nid()
                || has(IkeConcept.MEMBERSHIP_SEMANTIC) && purpose == IkeConcept.MEMBERSHIP_SEMANTIC.nid();
    }

    /** A purpose the knowledge base does not have, as one made before the starter set had it, is no pattern's. */
    /**
     * The module of the records the store keeps of its transactions (IKE-Network/ike-issues#1308):
     * each step of a transaction's life writes a version of its record there, under a stamp of its
     * own and with no commit. A record changes no concept, so its stamps are no later change.
     *
     * @return the module's nid; empty in a store made before the starter set had it
     */
    private static OptionalLong bookkeeping() {
        return has(KernelConcept.CHANGE_TRACKING_MODULE)
                ? OptionalLong.of(KernelConcept.CHANGE_TRACKING_MODULE.nid()) : OptionalLong.empty();
    }

    private static boolean has(ConceptFacade concept) {
        return PrimitiveData.get().hasPublicId(concept.publicId());
    }

    /**
     * Keeps a stamp's time as the newest when it is committed, later than the time, not passed
     * over, not a record of a transaction, and on the view's route. An uncommitted stamp's time is
     * the largest there is, and a cancelled one's the smallest; neither is a published change.
     */
    private static void seen(StampCalculatorWithCache route, OptionalLong bookkeeping, StampEntity<?> stamp,
                             long after, long passOver, AtomicLong newest) {
        long time = stamp.time();
        if (time == Long.MAX_VALUE || time <= after || time == passOver || time <= newest.get()
                || bookkeeping.isPresent() && stamp.moduleNid() == bookkeeping.getAsLong()) {
            return;
        }
        if (route.onRoute(stamp)) {
            newest.accumulateAndGet(time, Math::max);
        }
    }
}
