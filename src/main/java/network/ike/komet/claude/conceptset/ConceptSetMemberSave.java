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
package network.ike.komet.claude.conceptset;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.time.DateTimeUtil;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.PublicIdentifierRecord;
import dev.ikm.tinkar.entity.RecordListBuilder;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.SemanticRecordBuilder;
import dev.ikm.tinkar.entity.SemanticVersionRecord;
import dev.ikm.tinkar.entity.SemanticVersionRecordBuilder;
import dev.ikm.tinkar.entity.boundary.CommitBoundary;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.authoring.BlockConcepts;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.evaluation.LaterChanges;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.primitive.LongLists;
import org.eclipse.collections.api.factory.primitive.LongLongMaps;
import org.eclipse.collections.api.list.primitive.MutableLongList;
import org.eclipse.collections.api.map.primitive.MutableLongLongMap;
import org.eclipse.collections.api.set.primitive.LongSet;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

/**
 * Saves the members a concept set specification was worked out to have as an enumerated set: a
 * pattern whose purpose is Set membership and whose meaning is the concept that names the set,
 * with one semantic of it on each member (IKE-Network/ike-issues#1445; KEC, 2026-12-11). That is
 * the form the knowledge base's other enumerated sets have, and the form {@code Member of} reads.
 *
 * <p>A set that has no enumerated members yet is given its pattern and a membership for each
 * member. A set that has them is updated by the difference and nothing else: a concept that is
 * now a member and was not is given a membership, or an active version of the one it had; a
 * concept that was a member and is not now has its membership retired; every other membership is
 * left as it is, so each keeps its own history. A membership of something that is not a concept is
 * none of a concept set's business and is left as it is.
 *
 * <p>What is written is one unpublished change of its own: the pattern, when it is new, the
 * memberships, and a comment on the pattern that says which version of which specification the
 * members were worked out from, under which view, and when they were counted, so that whether
 * changes were published after them can be told later ({@link #saved}). One Publish publishes all of it and one
 * Discard leaves none of it. The memberships are written as records under the change's stamps,
 * off the JavaFX application thread and several at a time: a set can have hundreds of thousands.
 *
 * <p>Refused, with nothing written: a specification that is not published, since a saved set says
 * which published version it was worked out from; a set whose concept is not published, since the
 * pattern would publish before its meaning; a set whose enumerated members have a change waiting
 * to be published; a concept that names more than one enumerated set; and a save that changes
 * nothing.
 */
public final class ConceptSetMemberSave {

    /** How many memberships are written at a time. */
    private static final int WRITERS = Math.max(2, Runtime.getRuntime().availableProcessors());

    private ConceptSetMemberSave() {
    }

    /**
     * An enumerated set, or a concept set that can be given enumerated members.
     *
     * @param concept the nid of the concept that names the set
     * @param name    its name under the view
     */
    public record Target(long concept, String name) {
    }

    /**
     * What a save would do.
     *
     * @param target    the set the members are saved to
     * @param pattern   the nid of the set's pattern; 0 when the set has none yet
     * @param add       the concepts that are given a membership, or an active version of theirs
     * @param retire    the concepts whose membership is retired
     * @param unchanged how many memberships are left as they are
     * @param refusal   why nothing is saved; null when the save can be made
     * @param semantics the membership semantic each member that has one has, by the member's nid
     */
    public record Plan(Target target, long pattern, long[] add, long[] retire, int unchanged, String refusal,
                       MutableLongLongMap semantics) {

        /** @return whether the save can be made */
        public boolean canSave() {
            return refusal == null;
        }

        /**
         * @return what the save would do, or why it is not made, in words
         */
        public String says() {
            if (refusal != null) {
                return refusal;
            }
            if (pattern == 0) {
                return target.name() + " has no enumerated members yet. " + counted(add.length, "member")
                        + (add.length == 1 ? " is" : " are") + " saved.";
            }
            return "Of the " + counted(unchanged + retire.length, "member") + " " + target.name() + " has now, "
                    + counted(retire.length, "is", "are") + " retired and " + counted(unchanged, "stays", "stay")
                    + "; " + counted(add.length, "is", "are") + " added.";
        }
    }

    /**
     * What a save did.
     *
     * @param completed whether the members were saved
     * @param message   what was saved, or why nothing was
     */
    public record Saved(boolean completed, String message) {
    }

    /**
     * The enumerated sets the knowledge base has: the concepts that are the meaning of a pattern
     * whose purpose is Set membership, or the term that one replaced.
     *
     * @param view the view the patterns and the names are read under
     * @return the sets, by name
     */
    public static List<Target> enumeratedSets(ViewCalculator view) {
        ViewCalculator whateverStatus = whateverStatus(view.viewCoordinateRecord());
        List<Target> sets = new ArrayList<>();
        List<Long> seen = new ArrayList<>();
        EntityService.get().forEachPatternEntity(pattern -> {
            Latest<PatternEntityVersion> latest = whateverStatus.latestPatternEntityVersion(pattern.nid());
            if (latest.isPresent() && latest.get().active() && isMembership(latest.get())) {
                synchronized (sets) {
                    long concept = latest.get().semanticMeaningNid();
                    if (!seen.contains(concept)) {
                        seen.add(concept);
                        sets.add(new Target(concept, ComponentText.name(view, concept)));
                    }
                }
            }
        });
        sets.sort(Comparator.comparing(Target::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Target::name));
        return sets;
    }

    /**
     * Works out what a save would do, writing nothing.
     *
     * @param specified the nid of the concept whose specification the members were worked out from
     * @param target    the nid of the concept that names the set they are saved to
     * @param members   the members, and the view they were worked out under
     * @param view      the view names are read under
     * @param cancelled whether the person gave up waiting
     * @return the plan
     */
    public static Plan plan(long specified, long target, ConceptSetSpecificationResult members, ViewCalculator view,
                            BooleanSupplier cancelled) {
        Target set = new Target(target, ComponentText.name(view, target));
        Optional<SemanticEntityVersion> specification = ConceptSetSpecificationWrites.specificationOf(specified, view);
        if (specification.isEmpty()) {
            return refused(set, ComponentText.name(view, specified)
                    + " has no concept set specification under this view, so there are no members to save.");
        }
        if (specification.get().uncommitted()) {
            return refused(set, "The specification of " + ComponentText.name(view, specified) + " has a change"
                    + " waiting in Unpublished Changes. Publish or discard it first: a saved set says which"
                    + " published specification its members were worked out from.");
        }
        if (EntityHandle.get(target).expectEntity().uncommitted()) {
            return refused(set, set.name() + " is not published yet. Publish it in Unpublished Changes first,"
                    + " so the set never publishes before the concept that names it.");
        }
        ViewCalculator whateverStatus = whateverStatus(members.view());
        List<PatternEntityVersion> patterns = patternsOf(target, whateverStatus);
        if (patterns.size() > 1) {
            return refused(set, set.name() + " names " + patterns.size() + " enumerated sets, and a save"
                    + " would not know which to update.");
        }
        if (patterns.isEmpty()) {
            if (!PrimitiveData.get().hasPublicId(IkeConcept.SET_MEMBERSHIP.publicId())) {
                return refused(set, "This knowledge base was made before the starter set had Set membership,"
                        + " the purpose of an enumerated set's pattern.");
            }
            if (members.size() == 0) {
                return refused(set, "There are no members to save.");
            }
            return new Plan(set, 0, members.conceptNids().toSortedArray(), new long[0], 0, null,
                    LongLongMaps.mutable.empty());
        }
        PatternEntityVersion pattern = patterns.getFirst();
        String waiting = set.name() + " has changes to its enumerated members waiting in Unpublished Changes."
                + " Publish or discard them first.";
        if (pattern.uncommitted() || !pattern.active()) {
            return refused(set, pattern.uncommitted() ? waiting
                    : "The enumerated set of " + set.name() + " is retired under this view.");
        }
        LongSet computed = members.conceptNids();
        MutableLongLongMap semantics = LongLongMaps.mutable.empty();
        MutableLongList retire = LongLists.mutable.empty();
        int[] unchanged = {0};
        boolean[] unpublished = {false};
        try (Stream<SemanticEntity<SemanticEntityVersion>> memberships =
                     EntityService.get().semanticsOfPattern(pattern.nid())) {
            memberships.sequential().forEach(membership -> {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException("The save of the members was cancelled");
                }
                if (membership.versions().isEmpty()) {
                    // written and discarded: nothing of it is left but its identity
                    return;
                }
                if (membership.uncommitted()) {
                    unpublished[0] = true;
                    return;
                }
                long member = membership.referencedComponentNid();
                if (!(EntityHandle.get(member).orNull() instanceof ConceptEntity<?>)) {
                    // a membership of something that is not a concept is left as it is
                    return;
                }
                semantics.put(member, membership.nid());
                Latest<SemanticEntityVersion> latest = whateverStatus.latest(membership);
                if (latest.isPresent() && latest.get().active()) {
                    if (computed.contains(member)) {
                        unchanged[0]++;
                    } else {
                        retire.add(member);
                    }
                }
            });
        }
        if (unpublished[0]) {
            return refused(set, waiting);
        }
        MutableLongList add = LongLists.mutable.empty();
        computed.forEach(member -> {
            if (!semantics.containsKey(member) || !isActive(semantics.get(member), whateverStatus)) {
                add.add(member);
            }
        });
        if (add.isEmpty() && retire.isEmpty()) {
            return new Plan(set, pattern.nid(), new long[0], new long[0], unchanged[0],
                    set.name() + " already has exactly these " + counted(unchanged[0], "member") + ". Nothing to save.",
                    semantics);
        }
        return new Plan(set, pattern.nid(), add.toSortedArray(), retire.toSortedArray(), unchanged[0], null, semantics);
    }

    /**
     * Saves the members as one unpublished change. The difference is worked out again at the
     * moment of writing, so what is written is right for the store as it is then.
     *
     * @param specified the nid of the concept whose specification the members were worked out from
     * @param target    the nid of the concept that names the set they are saved to
     * @param members   the members, and the view they were worked out under
     * @param view      the view names are read under
     * @param edit      the person's edit coordinate: who writes, in which module, on which path
     * @param cancelled whether the person gave up; a save given up part way leaves nothing written
     * @return what was saved, or why nothing was
     */
    public static Saved save(long specified, long target, ConceptSetSpecificationResult members, ViewCalculator view,
                             EditCoordinate edit, BooleanSupplier cancelled) {
        Plan plan;
        try {
            plan = plan(specified, target, members, view, cancelled);
        } catch (CancellationException given) {
            return new Saved(false, "Nothing was saved.");
        }
        if (!plan.canSave()) {
            return new Saved(false, plan.refusal());
        }
        String name = plan.target().name();
        ConceptFacade author = ConceptFacade.make(edit.getAuthorNidForChanges());
        ConceptFacade module = ConceptFacade.make(edit.getDefaultModuleNid());
        ConceptFacade path = ConceptFacade.make(edit.getDefaultPathNid());
        BlockConcepts writer = new BlockConcepts("Members of " + name, view, author, module, path);
        try {
            PublicId setId = PrimitiveData.publicId(target);
            PublicId patternId = plan.pattern() == 0 ? patternId(setId) : PrimitiveData.publicId(plan.pattern());
            if (plan.pattern() == 0) {
                writer.pattern(patternId, patternName(name), EntityProxy.Concept.make(name, setId),
                        IkeConcept.SET_MEMBERSHIP);
            }
            long patternNid = PrimitiveData.nid(patternId);
            writer.comment(workedOutFromId(patternId),
                    EntityProxy.Pattern.make(patternName(name), patternId), workedOutFrom(specified, members, plan, view));
            Transaction transaction = writer.transaction();
            long active = transaction.getStamp(State.ACTIVE, Long.MAX_VALUE, author.nid(), module.nid(), path.nid()).nid();
            long inactive = plan.retire().length == 0 ? 0
                    : transaction.getStamp(State.INACTIVE, Long.MAX_VALUE, author.nid(), module.nid(), path.nid()).nid();
            write(plan.add(), active, patternId, patternNid, plan.semantics(), transaction, cancelled);
            write(plan.retire(), inactive, patternId, patternNid, plan.semantics(), transaction, cancelled);
            if (cancelled.getAsBoolean()) {
                writer.rollback();
                return new Saved(false, "Nothing was saved.");
            }
            return new Saved(true, "Saved the members of " + name + ": " + counted(plan.add().length, "member")
                    + " added" + (plan.pattern() == 0 ? "" : ", " + plan.retire().length + " retired, "
                    + String.format("%,d", plan.unchanged()) + " left as they were")
                    + ". The change is waiting in Unpublished Changes, to publish or discard.");
        } catch (RuntimeException e) {
            writer.rollback();
            return new Saved(false, "Could not save the members of " + name + ": " + e.getMessage());
        }
    }

    /**
     * The identity of the pattern of a set's enumerated members, derived from the concept that
     * names the set as a starter-set component's is: one such pattern for each concept.
     *
     * @param set the concept that names the set
     * @return the public id of the pattern
     */
    public static PublicId patternId(PublicId set) {
        return LocalConcepts.derived(set, "set-membership-pattern");
    }

    /**
     * @param set the name of the concept that names a set, with or without the tag a fully
     *            qualified name ends in
     * @return the fully qualified name of the pattern of its enumerated members
     */
    public static String patternName(String set) {
        return set.replaceFirst("\\s*\\([^()]*\\)\\s*$", "") + " membership pattern";
    }

    // ── Saved members, and whether they may be out of date ───────────────────

    /** What the comment on a set's pattern says before the time its members were counted at. */
    private static final String COUNTED_AT = "counted at ";

    /** The time in that comment: written as {@link ConceptSetSpecificationResult#written} writes it. */
    private static final Pattern COUNTED_AT_TIME =
            Pattern.compile(COUNTED_AT + "(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}) UTC");

    /**
     * The members a set has saved, when they were counted, and the newest change the view sees that
     * was published after that: if there is one, the saved members may be out of date.
     *
     * @param target       the set
     * @param members      how many members it has: its memberships active under the view
     * @param countedAt    when the saved members were counted, in epoch milliseconds; for members
     *                     saved before a save said when they were counted, when they were published
     * @param counted      whether {@code countedAt} is when they were counted, rather than published
     * @param newestChange the commit time of the newest change the view sees published after
     *                     {@code countedAt}; empty when there is none
     */
    public record SavedMembers(Target target, int members, long countedAt, boolean counted,
                               OptionalLong newestChange) {

        /** @return whether changes were published after the saved members that may make them out of date */
        public boolean mayBeOutOfDate() {
            return newestChange.isPresent();
        }

        /**
         * What the saved members are, in words, with times in the time zone of this machine.
         *
         * @return the line, as {@code Saved members: 1,234, counted 2026-12-11 22:10. Changes were
         *         published after them (the newest 2026-12-12 14:40), so they may be out of date.}
         */
        public String says() {
            String line = "Saved members: " + String.format("%,d", members) + ", "
                    + (counted ? "counted " : "published ") + ConceptSetSpecificationResult.shown(countedAt) + ".";
            return line + newestChange.stream().mapToObj(newest -> " Changes were published after them (the newest "
                    + ConceptSetSpecificationResult.shown(newest) + "), so they may be out of date.").findFirst()
                    .orElse(" Nothing this view sees was published after them.");
        }
    }

    /**
     * The members the set a concept names has saved, read under a view: how many there are, when
     * they were counted, and whether the view sees changes published after that. The time is the
     * one the save's comment gives; a set saved before saves gave it is timed by when its comment
     * was published, which is no earlier than the count.
     *
     * @param concept   the concept that names the set
     * @param view      the view the members and later changes are read under
     * @param cancelled whether the person gave up waiting
     * @return the saved members; empty when the set has no published enumerated members, or names
     *         more than one enumerated set
     */
    public static Optional<SavedMembers> saved(long concept, ViewCalculator view, BooleanSupplier cancelled) {
        ViewCalculator whateverStatus = whateverStatus(view.viewCoordinateRecord());
        List<PatternEntityVersion> patterns = patternsOf(concept, whateverStatus);
        if (patterns.size() != 1 || patterns.getFirst().uncommitted() || !patterns.getFirst().active()) {
            return Optional.empty();
        }
        PatternEntityVersion pattern = patterns.getFirst();
        PublicId commentId = workedOutFromId(PrimitiveData.publicId(pattern.nid()));
        if (!PrimitiveData.get().hasPublicId(commentId)) {
            return Optional.empty();
        }
        Latest<SemanticEntityVersion> comment = whateverStatus.latest(PrimitiveData.nid(commentId));
        if (!comment.isPresent() || comment.get().uncommitted()) {
            return Optional.empty();
        }
        long published = comment.get().stamp().time();
        long countedAt = published;
        boolean counted = false;
        for (Object value : comment.get().fieldValues()) {
            if (value instanceof String text) {
                Matcher time = COUNTED_AT_TIME.matcher(text);
                if (time.find()) {
                    countedAt = ConceptSetSpecificationResult.readWritten(time.group(1));
                    counted = true;
                }
            }
        }
        int[] members = {0};
        try (Stream<SemanticEntity<SemanticEntityVersion>> memberships =
                     EntityService.get().semanticsOfPattern(pattern.nid())) {
            memberships.sequential().forEach(membership -> {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException("Reading the saved members was cancelled");
                }
                // read with every status, so a retired membership is not taken for the active version before it
                Latest<SemanticEntityVersion> latest = whateverStatus.latest(membership);
                if (latest.isPresent() && latest.get().active() && !latest.get().uncommitted()) {
                    members[0]++;
                }
            });
        }
        Target target = new Target(concept, ComponentText.name(view, concept));
        return Optional.of(new SavedMembers(target, members[0], countedAt, counted,
                newestChange(concept, countedAt, published, whateverStatus)));
    }

    /**
     * The newest change the view sees, published after saved members were counted, that may make
     * them out of date. The publishing of the save itself is passed over: it is the saved members.
     * A change only to sets is passed over too, unless the set's specification reads the members
     * of sets. A version of the set's own specification published after the save is never passed
     * over: the members were worked out from an earlier one. One published before the save, even
     * after the count, is the one they were worked out from, since a save waits for its
     * specification to be published.
     *
     * @param concept        the concept that names the set
     * @param countedAt      when the saved members were counted
     * @param published      when the save was published
     * @param whateverStatus the view, with every status read
     * @return the commit time of the newest such change; empty when there is none
     */
    private static OptionalLong newestChange(long concept, long countedAt, long published, ViewCalculator whateverStatus) {
        Optional<SemanticEntityVersion> specification = ConceptSetSpecificationWrites.specificationOf(concept,
                whateverStatus);
        boolean setsMatter = specification.flatMap(version -> version.fieldValues().stream()
                        .filter(DiTreeEntity.class::isInstance).map(DiTreeEntity.class::cast).findFirst())
                .map(ConceptSetSpecificationEvaluator::readsSets).orElse(true);
        OptionalLong later = LaterChanges.newestSeenAfter(whateverStatus.viewCoordinateRecord(), countedAt,
                setsMatter, published);
        long specified = specification.map(version -> version.stamp().time()).orElse(Long.MIN_VALUE);
        if (specified != Long.MAX_VALUE && specified > published && specified > later.orElse(Long.MIN_VALUE)) {
            return OptionalLong.of(specified);
        }
        return later;
    }

    /** The identity of the comment on a set's pattern that says what its members were worked out from. */
    private static PublicId workedOutFromId(PublicId pattern) {
        return LocalConcepts.derived(pattern, "members-worked-out-from");
    }

    // ── Reading ──────────────────────────────────────────────────────────────

    private static Plan refused(Target target, String why) {
        return new Plan(target, 0, new long[0], new long[0], 0, why, LongLongMaps.mutable.empty());
    }

    /** The view's path, position and modules, with every status read: a retired membership is a membership once made. */
    private static ViewCalculator whateverStatus(ViewCoordinateRecord coordinate) {
        return ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE)));
    }

    private static boolean isMembership(PatternEntityVersion pattern) {
        return hasPurpose(pattern, IkeConcept.SET_MEMBERSHIP) || hasPurpose(pattern, IkeConcept.MEMBERSHIP_SEMANTIC);
    }

    /** A purpose the knowledge base does not have, as one made before the starter set had it, is no pattern's. */
    private static boolean hasPurpose(PatternEntityVersion pattern, ConceptFacade purpose) {
        return PrimitiveData.get().hasPublicId(purpose.publicId()) && pattern.semanticPurposeNid() == purpose.nid();
    }

    /** The patterns that are the enumerated members of the set a concept names, retired ones too. */
    private static List<PatternEntityVersion> patternsOf(long concept, ViewCalculator whateverStatus) {
        List<PatternEntityVersion> patterns = new ArrayList<>();
        EntityService.get().forEachPatternEntity(pattern -> {
            if (pattern.versions().isEmpty()) {
                return;
            }
            Latest<PatternEntityVersion> latest = whateverStatus.latestPatternEntityVersion(pattern.nid());
            if (latest.isPresent() && isMembership(latest.get()) && latest.get().semanticMeaningNid() == concept) {
                synchronized (patterns) {
                    patterns.add(latest.get());
                }
            }
        });
        patterns.sort(Comparator.comparingLong(PatternEntityVersion::nid));
        return patterns;
    }

    private static boolean isActive(long semantic, ViewCalculator whateverStatus) {
        Latest<SemanticEntityVersion> latest = whateverStatus.latest(semantic);
        return latest.isPresent() && latest.get().active();
    }

    // ── Writing ──────────────────────────────────────────────────────────────

    /**
     * Writes one version of each member's membership under a stamp of the transaction: of the
     * semantic the member has, which the store merges the version into, or of a new one whose
     * identity derives from the pattern and the member.
     */
    private static void write(long[] members, long stamp, PublicId pattern, long patternNid,
                              MutableLongLongMap semantics, Transaction transaction, BooleanSupplier cancelled) {
        if (members.length == 0) {
            return;
        }
        String name = transaction.getTransactionName();
        Arrays.stream(members).boxed().gather(Gatherers.mapConcurrent(WRITERS, member -> {
            if (cancelled.getAsBoolean()) {
                return 0L;
            }
            PublicId id = semantics.containsKey(member)
                    ? PrimitiveData.publicId(semantics.get(member))
                    : LocalConcepts.derived(pattern, PrimitiveData.publicId(member).leastUuid().toString());
            long nid = semantics.containsKey(member) ? semantics.get(member)
                    : EntityService.get().nidForSemantic(pattern, id);
            PublicIdentifierRecord identifier = PublicIdentifierRecord.make(id);
            RecordListBuilder<SemanticVersionRecord> versions = RecordListBuilder.make();
            SemanticRecord semantic = SemanticRecordBuilder.builder()
                    .nid(nid)
                    .mostSignificantBits(identifier.mostSignificantBits())
                    .leastSignificantBits(identifier.leastSignificantBits())
                    .additionalUuidLongs(identifier.additionalUuidLongs())
                    .patternNid(patternNid)
                    .referencedComponentNid(member)
                    .versions(versions)
                    .build();
            versions.add(SemanticVersionRecordBuilder.builder()
                    .chronology(semantic)
                    .stampNid(stamp)
                    .fieldValues(Lists.immutable.empty())
                    .build());
            Entity<?> written = SemanticRecordBuilder.builder(semantic).versions(versions.toImmutable()).build();
            // What others are to get is refused before it is stored, as every write in a transaction is.
            CommitBoundary.enforceBeforeStoring(name, written.versions().getFirst());
            transaction.addComponent(nid);
            EntityService.get().putEntity(written);
            return nid;
        })).forEach(_ -> { });
    }

    /** The comment on the set's pattern: which specification the members were worked out from, and under which view. */
    private static String workedOutFrom(long specified, ConceptSetSpecificationResult members, Plan plan,
                                        ViewCalculator view) {
        SemanticEntityVersion specification = ConceptSetSpecificationWrites.specificationOf(specified, view).orElseThrow();
        return "Members worked out from the concept set specification of " + ComponentText.name(view, specified)
                + " (" + specification.publicId().idString() + ", the version of "
                + DateTimeUtil.format(specification.stamp().time(), DateTimeUtil.FORMATTER, ZoneOffset.UTC) + " UTC)"
                + " under the view " + members.viewStamp() + ", " + COUNTED_AT + members.countedAtWritten() + ". "
                + counted(plan.add().length, "member") + " added, "
                + plan.retire().length + " retired, " + String.format("%,d", plan.unchanged()) + " left as they were.";
    }

    /** A count with its noun: {@code 1 member}, {@code 12,400 members}. */
    private static String counted(int count, String one) {
        return String.format("%,d", count) + " " + one + (count == 1 ? "" : "s");
    }

    /** A count with its verb: {@code 1 is}, {@code 12,400 are}. */
    private static String counted(int count, String one, String many) {
        return String.format("%,d", count) + " " + (count == 1 ? one : many);
    }
}
