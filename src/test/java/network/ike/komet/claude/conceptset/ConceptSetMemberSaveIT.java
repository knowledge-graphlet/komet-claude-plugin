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
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntity;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import javafx.application.Platform;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave.Plan;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave.Saved;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave.SavedMembers;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.primitive.LongSets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The members of a concept set saved as an enumerated set: a pattern whose purpose is Set
 * membership and whose meaning is the concept that names the set, with a membership on each
 * member; and a set that has members updated by the difference, in one unpublished change
 * (IKE-Network/ike-issues#1445; KEC, 2026-12-11).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetMemberSaveIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("3f8b6a52-1d94-5c07-b2e6-9a4c7d1e5f38");

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        // The pattern and the comment are written through the composer, on the JavaFX application thread.
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit runs
        }
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    private StampedWriter writer(String name, State state) {
        return StampedWriter.open(name, state, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    private static PublicId id(String name) {
        return PublicIds.of(UuidT5Generator.get(NAMESPACE, "concept-set-member-save:" + name));
    }

    /** A named concept, published unless asked otherwise. */
    private long concept(String name, boolean published) {
        PublicId id = id(name);
        StampedWriter writer = writer("A concept: " + name, State.ACTIVE);
        writer.concept(id);
        writer.fullyQualifiedName(id, name);
        if (published) {
            writer.commit();
        }
        return PrimitiveData.nid(id);
    }

    private long concept(String name) {
        return concept(name, true);
    }

    /** A concept that names a set, with a specification, published unless asked otherwise. */
    private long setWithSpecification(String name, boolean specificationPublished) {
        long set = concept(name);
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.concept(builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
                IkeConcept.CONCEPT_SET);
        DiTreeEntity tree = builder.asDiTree();
        StampedWriter writer = writer("The specification of " + name, State.ACTIVE);
        writer.semantic(ConceptSetSpecificationWrites.specificationId(PrimitiveData.publicId(set)),
                IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(), PrimitiveData.publicId(set), tree);
        if (specificationPublished) {
            writer.commit();
        }
        return set;
    }

    private ConceptSetSpecificationResult members(long... concepts) {
        return new ConceptSetSpecificationResult(view.viewCoordinateRecord(), LongSets.immutable.of(concepts));
    }

    private Plan plan(long set, long... members) {
        return ConceptSetMemberSave.plan(set, set, members(members), view, () -> false);
    }

    private Saved save(long set, long... members) {
        return ConceptSetMemberSave.save(set, set, members(members), view, edit, () -> false);
    }

    private static PatternEntity<PatternEntityVersion> patternOf(long set) {
        return EntityHandle.get(PrimitiveData.nid(ConceptSetMemberSave.patternId(PrimitiveData.publicId(set))))
                .expectPattern();
    }

    private static List<SemanticEntity<SemanticEntityVersion>> memberships(long pattern) {
        try (Stream<SemanticEntity<SemanticEntityVersion>> semantics = EntityService.get().semanticsOfPattern(pattern)) {
            return semantics.toList();
        }
    }

    private static SemanticEntity<SemanticEntityVersion> membershipOf(long pattern, long member) {
        return memberships(pattern).stream().filter(semantic -> semantic.referencedComponentNid() == member)
                .findFirst().orElseThrow(() -> new AssertionError("no membership of the member"));
    }

    /** The members the set has under the view: the concepts with an active latest membership. */
    private Set<Long> enumerated(long pattern) {
        Set<Long> members = new HashSet<>();
        for (SemanticEntity<SemanticEntityVersion> membership : memberships(pattern)) {
            if (membership.versions().isEmpty()) {
                continue;
            }
            Latest<SemanticEntityVersion> latest = view.latest(membership);
            if (latest.isPresent() && latest.get().active()) {
                members.add(membership.referencedComponentNid());
            }
        }
        return members;
    }

    /** Publishes or discards the one unpublished change the set's pattern or one of its memberships is in. */
    private static void end(long pattern, boolean publish) {
        Set<Transaction> transactions = new HashSet<>();
        PatternEntity<PatternEntityVersion> entity = EntityHandle.get(pattern).expectPattern();
        entity.versions().stream().filter(PatternEntityVersion::uncommitted)
                .forEach(version -> Transaction.forVersion(version).ifPresent(transactions::add));
        for (SemanticEntity<SemanticEntityVersion> membership : memberships(pattern)) {
            membership.versions().stream().filter(SemanticEntityVersion::uncommitted)
                    .forEach(version -> Transaction.forVersion(version).ifPresent(transactions::add));
        }
        assertEquals(1, transactions.size(), "what a save writes is one unpublished change");
        Transaction change = transactions.iterator().next();
        if (publish) {
            change.commit();
        } else {
            change.cancel();
        }
    }

    private String comment(long pattern) {
        List<SemanticEntity<SemanticEntityVersion>> comments = EntityService.get()
                .semanticsForComponentOfPattern(pattern, KernelPattern.COMMENT_PATTERN.nid()).toList();
        assertEquals(1, comments.size(), "the pattern has one comment, a version for each save");
        return comments.getFirst().versions().getLast().fieldValues().stream()
                .filter(String.class::isInstance).map(String.class::cast).findFirst().orElseThrow();
    }

    @Test
    void aSetWithNoEnumeratedMembersIsGivenItsPatternAndAMembershipOnEachMember() {
        long set = setWithSpecification("Saved set of three", true);
        long one = concept("Three: one");
        long two = concept("Three: two");
        long three = concept("Three: three");

        Plan plan = plan(set, one, two, three);
        assertTrue(plan.canSave(), plan.says());
        assertEquals("Saved set of three has no enumerated members yet. 3 members are saved.", plan.says());

        Saved saved = save(set, one, two, three);

        assertTrue(saved.completed(), saved.message());
        assertEquals("Saved the members of Saved set of three: 3 members added. The change is waiting in"
                + " Unpublished Changes, to publish or discard.", saved.message());
        PatternEntity<PatternEntityVersion> pattern = patternOf(set);
        PatternEntityVersion version = pattern.versions().getLast();
        assertTrue(version.uncommitted(), "the pattern is not published by the save");
        assertEquals(IkeConcept.SET_MEMBERSHIP.nid(), version.semanticPurposeNid());
        assertEquals(set, version.semanticMeaningNid(), "the pattern's meaning is the concept that names the set");
        assertTrue(version.fieldDefinitions().isEmpty(), "a membership has no fields");
        assertEquals("Saved set of three membership pattern", view.getFullyQualifiedDescriptionTextWithFallbackOrNid(pattern.nid()));
        assertEquals(Set.of(one, two, three), enumerated(pattern.nid()));
        String comment = comment(pattern.nid());
        assertTrue(comment.startsWith("Members worked out from the concept set specification of Saved set of three ("
                + ConceptSetSpecificationWrites.specificationOf(set, view).orElseThrow().publicId().idString()
                + ", the version of "), comment);
        assertTrue(comment.matches(".* under the view " + Pattern.quote(members().viewStamp())
                + ", counted at \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} UTC\\."
                + " 3 members added, 0 retired, 0 left as they were\\."), comment);
        assertFalse(comment.matches(".*-\\d{6,}.*"), "the comment names no nid: " + comment);

        Plan whileWaiting = plan(set, one, two);
        assertFalse(whileWaiting.canSave());
        assertEquals("Saved set of three has changes to its enumerated members waiting in Unpublished Changes."
                + " Publish or discard them first.", whileWaiting.says());

        end(pattern.nid(), true);
        assertFalse(patternOf(set).versions().getLast().uncommitted(), "one publish publishes the pattern");
        assertTrue(memberships(pattern.nid()).stream().noneMatch(SemanticEntity::uncommitted),
                "and every membership with it");
        assertTrue(ConceptSetMemberSave.enumeratedSets(view).stream().anyMatch(target -> target.concept() == set
                && target.name().equals("Saved set of three")), "the set is an enumerated set of the knowledge base");
        Plan again = plan(set, one, two, three);
        assertFalse(again.canSave());
        assertEquals("Saved set of three already has exactly these 3 members. Nothing to save.", again.says());
    }

    @Test
    void aSetThatHasMembersIsUpdatedByTheDifferenceAndNothingElse() {
        long set = setWithSpecification("Updated set", true);
        long stays = concept("Updated: stays");
        long alsoStays = concept("Updated: also stays");
        long leaves = concept("Updated: leaves");
        long joins = concept("Updated: joins");
        assertTrue(save(set, stays, alsoStays, leaves).completed());
        long pattern = patternOf(set).nid();
        end(pattern, true);

        Plan plan = plan(set, stays, alsoStays, joins);
        assertTrue(plan.canSave(), plan.says());
        assertEquals("Of the 3 members Updated set has now, 1 is retired and 2 stay; 1 is added.", plan.says());
        assertArrayEquals(new long[] {joins}, plan.add());
        assertArrayEquals(new long[] {leaves}, plan.retire());

        Saved saved = save(set, stays, alsoStays, joins);

        assertTrue(saved.completed(), saved.message());
        assertEquals("Saved the members of Updated set: 1 member added, 1 retired, 2 left as they were. The change"
                + " is waiting in Unpublished Changes, to publish or discard.", saved.message());
        assertEquals(1, membershipOf(pattern, stays).versions().size(), "a membership that stays is not written again");
        assertEquals(1, membershipOf(pattern, alsoStays).versions().size());
        SemanticEntity<SemanticEntityVersion> left = membershipOf(pattern, leaves);
        assertEquals(2, left.versions().size(), "the membership that leaves has a second version");
        assertEquals(State.INACTIVE, left.versions().getLast().stamp().state(), "which retires it");
        assertTrue(left.versions().getLast().uncommitted());
        assertEquals(1, patternOf(set).versions().size(), "the pattern is as it was");
        assertTrue(comment(pattern).endsWith("1 member added, 1 retired, 2 left as they were."), comment(pattern));
        end(pattern, true);
        assertEquals(Set.of(stays, alsoStays, joins), enumerated(pattern));

        // A member that comes back is given an active version of the membership it had.
        assertTrue(save(set, stays, alsoStays, joins, leaves).completed());
        SemanticEntity<SemanticEntityVersion> back = membershipOf(pattern, leaves);
        assertEquals(left.nid(), back.nid(), "the same membership");
        assertEquals(3, back.versions().size());
        end(pattern, true);
        assertEquals(Set.of(stays, alsoStays, joins, leaves), enumerated(pattern));
        assertEquals(4, memberships(pattern).size(), "no member has two memberships");
    }

    @Test
    void nothingIsSavedFromAnUnpublishedSpecificationOrToAnUnpublishedSet() {
        long member = concept("Unpublished: member");
        long unpublishedSpecification = setWithSpecification("Set with an unpublished specification", false);
        Plan fromUnpublished = plan(unpublishedSpecification, member);
        assertFalse(fromUnpublished.canSave());
        assertEquals("The specification of Set with an unpublished specification has a change waiting in Unpublished"
                + " Changes. Publish or discard it first: a saved set says which published specification its members"
                + " were worked out from.", fromUnpublished.says());
        Saved refused = save(unpublishedSpecification, member);
        assertFalse(refused.completed());
        assertEquals(fromUnpublished.says(), refused.message());
        assertFalse(PrimitiveData.get().hasPublicId(
                ConceptSetMemberSave.patternId(PrimitiveData.publicId(unpublishedSpecification))), "nothing was written");

        long specified = setWithSpecification("Set saved elsewhere", true);
        long unpublishedSet = concept("Unpublished set", false);
        Plan toUnpublished = ConceptSetMemberSave.plan(specified, unpublishedSet, members(member), view, () -> false);
        assertFalse(toUnpublished.canSave());
        assertEquals("Unpublished set is not published yet. Publish it in Unpublished Changes first, so the set never"
                + " publishes before the concept that names it.", toUnpublished.says());

        long none = concept("Concept with no specification");
        Plan noSpecification = plan(none, member);
        assertEquals("Concept with no specification has no concept set specification under this view, so there are"
                + " no members to save.", noSpecification.says());

        Plan nothing = plan(specified);
        assertEquals("There are no members to save.", nothing.says());
    }

    @Test
    void aDiscardedSaveLeavesNothingAndTheSetIsSavedAgain() {
        long set = setWithSpecification("Discarded set", true);
        long one = concept("Discarded: one");
        long two = concept("Discarded: two");
        assertTrue(save(set, one, two).completed());
        long pattern = patternOf(set).nid();

        end(pattern, false);

        assertTrue(patternOf(set).versions().isEmpty(), "the pattern has no version left");
        assertTrue(memberships(pattern).stream().allMatch(membership -> membership.versions().isEmpty()),
                "and no membership has");
        Plan plan = plan(set, one);
        assertEquals("Discarded set has no enumerated members yet. 1 member is saved.", plan.says());

        Saved again = save(set, one);

        assertTrue(again.completed(), again.message());
        assertEquals(pattern, patternOf(set).nid(), "the same pattern, with a new first version");
        assertEquals(Set.of(one), enumerated(pattern));
        end(pattern, true);
        assertEquals(Set.of(one), enumerated(pattern));
    }

    @Test
    void anEnumeratedSetMadeElsewhereIsUpdatedThroughTheMembershipsItHas() {
        long specified = setWithSpecification("Set that feeds another", true);
        long other = concept("Reference set made elsewhere");
        long kept = concept("Elsewhere: kept");
        long dropped = concept("Elsewhere: dropped");
        long added = concept("Elsewhere: added");
        // A pattern with the purpose the starter set replaced, memberships under identities of its
        // own, and one membership of something that is not a concept.
        PublicId pattern = id("pattern of the reference set made elsewhere");
        StampedWriter elsewhere = writer("A reference set made elsewhere", State.ACTIVE);
        elsewhere.pattern(pattern, ConceptFacade.make(other), IkeConcept.MEMBERSHIP_SEMANTIC);
        elsewhere.semantic(id("kept in the other"), pattern, PrimitiveData.publicId(kept));
        elsewhere.semantic(id("dropped from the other"), pattern, PrimitiveData.publicId(dropped));
        elsewhere.semantic(id("a pattern in the other"), pattern, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId());
        elsewhere.commit();
        long patternNid = PrimitiveData.nid(pattern);

        Plan plan = ConceptSetMemberSave.plan(specified, other, members(kept, added), view, () -> false);
        assertTrue(plan.canSave(), plan.says());
        assertEquals(patternNid, plan.pattern(), "the set's own pattern is the one updated");
        assertEquals("Of the 2 members Reference set made elsewhere has now, 1 is retired and 1 stays; 1 is added.",
                plan.says());

        Saved saved = ConceptSetMemberSave.save(specified, other, members(kept, added), view, edit, () -> false);

        assertTrue(saved.completed(), saved.message());
        assertFalse(PrimitiveData.get().hasPublicId(ConceptSetMemberSave.patternId(PrimitiveData.publicId(other))),
                "no second pattern was made for the set");
        assertEquals(PrimitiveData.nid(id("dropped from the other")), membershipOf(patternNid, dropped).nid(),
                "the membership it had is the one retired");
        assertEquals(State.INACTIVE, membershipOf(patternNid, dropped).versions().getLast().stamp().state());
        assertEquals(1, membershipOf(patternNid, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()).versions().size(),
                "a membership of something that is not a concept is left as it is");
        assertTrue(comment(patternNid).startsWith("Members worked out from the concept set specification of"
                + " Set that feeds another ("), comment(patternNid));
        end(patternNid, true);
        assertEquals(Set.of(kept, added, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()), enumerated(patternNid));
    }

    @Test
    void everyConceptOfTheKnowledgeBaseIsSavedAsOneChangeAndASaveGivenUpLeavesNothing() {
        long set = setWithSpecification("Set of every concept", true);
        List<Long> every = new ArrayList<>();
        EntityService.get().forEachConceptEntity(concept -> {
            synchronized (every) {
                every.add(concept.nid());
            }
        });
        long[] all = every.stream().mapToLong(Long::longValue).toArray();
        assertTrue(all.length > 1_500, "the starter set has well over a thousand concepts: " + all.length);

        // Given up once the writing has begun: what was written is taken back.
        AtomicInteger asked = new AtomicInteger();
        Saved givenUp = ConceptSetMemberSave.save(set, set, members(all), view, edit, () -> asked.incrementAndGet() > 200);
        assertFalse(givenUp.completed());
        assertEquals("Nothing was saved.", givenUp.message());
        assertTrue(patternOf(set).versions().isEmpty(), "the pattern was taken back");
        assertTrue(memberships(patternOf(set).nid()).stream().allMatch(membership -> membership.versions().isEmpty()),
                "and every membership written before the person gave up");

        Saved saved = save(set, all);

        assertTrue(saved.completed(), saved.message());
        long pattern = patternOf(set).nid();
        assertEquals(all.length, enumerated(pattern).size());
        end(pattern, true);
        assertEquals(all.length, enumerated(pattern).size());
        assertNull(plan(set, all).canSave() ? "a second save would write again" : null);
    }
    /** Members counted now, by a specification that reads no set's members. */
    private ConceptSetSpecificationResult countedNow(long... concepts) {
        return new ConceptSetSpecificationResult(view.viewCoordinateRecord(), LongSets.immutable.of(concepts),
                System.currentTimeMillis(), false);
    }

    /** Saves members to a set and publishes the save; returns the set's pattern. */
    private long savedAndPublished(long set, ConceptSetSpecificationResult members) {
        Saved saved = ConceptSetMemberSave.save(set, set, members, view, edit, () -> false);
        assertTrue(saved.completed(), saved.message());
        long pattern = patternOf(set).nid();
        end(pattern, true);
        return pattern;
    }

    /** Publishes a new version of a set's specification: the descendants or self of another concept. */
    private void respecify(long set, ConceptFacade focus) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.concept(builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), focus);
        StampedWriter writer = writer("Another specification", State.ACTIVE);
        writer.semantic(ConceptSetSpecificationWrites.specificationId(PrimitiveData.publicId(set)),
                IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(), PrimitiveData.publicId(set), builder.asDiTree());
        writer.commit();
    }

    private static long publishedAt(long component) {
        return EntityHandle.get(component).expectEntity().versions().getLast().stamp().time();
    }

    @Test
    void savedMembersSayWhenTheyWereCountedAndWhetherAChangeWasPublishedAfter() {
        long set = setWithSpecification("Timed set", true);
        long one = concept("Timed: one");
        long two = concept("Timed: two");
        ConceptSetSpecificationResult members = countedNow(one, two);

        Saved saved = ConceptSetMemberSave.save(set, set, members, view, edit, () -> false);
        assertTrue(saved.completed(), saved.message());
        long pattern = patternOf(set).nid();
        assertTrue(comment(pattern).contains(", counted at " + members.countedAtWritten() + ". "), comment(pattern));
        assertTrue(ConceptSetMemberSave.saved(set, view, () -> false).isEmpty(),
                "members waiting in Unpublished Changes are not saved yet");

        end(pattern, true);
        SavedMembers timed = ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow();
        assertEquals(set, timed.target().concept());
        assertEquals(2, timed.members());
        assertEquals(members.countedAt(), timed.countedAt(), "the time is read back to the millisecond");
        assertTrue(timed.counted());
        assertFalse(timed.mayBeOutOfDate(), "the save's own publishing is no later change: " + timed.newestChange());
        assertEquals("Saved members: 2, counted " + members.countedAtShown()
                + ". Nothing this view sees was published after them.", timed.says());

        long three = concept("Timed: three");
        SavedMembers later = ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow();
        assertEquals(OptionalLong.of(publishedAt(three)), later.newestChange());
        assertEquals("Saved members: 2, counted " + members.countedAtShown() + ". Changes were published after them"
                + " (the newest " + ConceptSetSpecificationResult.shown(publishedAt(three)) + "), so they may be out of"
                + " date.", later.says());
    }

    @Test
    void aChangeToAnotherSetIsPassedOverAndAChangeToTheSetsOwnSpecificationIsNot() {
        long set = setWithSpecification("Respecified set", true);
        long other = setWithSpecification("Another respecified set", true);
        long one = concept("Respecified: one");
        long pattern = savedAndPublished(set, countedNow(one));
        assertFalse(ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow().mayBeOutOfDate());

        // Another set's specification changes: this set's specification reads no set's members.
        respecify(other, IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        assertFalse(ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow().mayBeOutOfDate(),
                "a change only to another set cannot change these members");

        // This set's own specification changes: the members were worked out from an earlier version of it.
        respecify(set, IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY);
        long specified = ConceptSetSpecificationWrites.specificationOf(set, view).orElseThrow().stamp().time();
        SavedMembers after = ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow();
        assertEquals(OptionalLong.of(specified), after.newestChange());
        assertEquals(1, enumerated(pattern).size());
    }

    @Test
    void membersSavedBeforeASaveSaidWhenTheyWereCountedAreTimedByTheirPublishing() {
        long set = setWithSpecification("Older set", true);
        long one = concept("Older: one");
        long pattern = savedAndPublished(set, countedNow(one));

        // The comment as a save wrote it before it said when the members were counted.
        PublicId commentId = LocalConcepts.derived(PrimitiveData.publicId(pattern), "members-worked-out-from");
        SemanticEntity<SemanticEntityVersion> comment = EntityHandle.get(PrimitiveData.nid(commentId)).expectSemantic();
        SemanticEntityVersion written = comment.versions().getLast();
        Object[] fields = written.fieldValues().stream().map(value -> value instanceof String
                ? "Members worked out from the concept set specification of Older set." : value).toArray();
        StampedWriter writer = writer("An older comment", State.ACTIVE);
        writer.semantic(commentId, KernelPattern.COMMENT_PATTERN.publicId(), PrimitiveData.publicId(pattern), fields);
        writer.commit();
        long published = publishedAt(PrimitiveData.nid(commentId));

        SavedMembers older = ConceptSetMemberSave.saved(set, view, () -> false).orElseThrow();
        assertFalse(older.counted());
        assertEquals(published, older.countedAt(), "no earlier than the count: when the comment was published");
        assertFalse(older.mayBeOutOfDate());
        assertEquals("Saved members: 1, published " + ConceptSetSpecificationResult.shown(published)
                + ". Nothing this view sees was published after them.", older.says());
    }
}
