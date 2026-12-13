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

import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster.CommitNotification;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Whether changes a view sees were published after a time: what tells that members counted then
 * may be out of date (IKE-Network/ike-issues#1445; KEC, 2026-12-12).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LaterChangesIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("6a0d1c4e-93b7-5f28-a1e5-7c2b8d4f0e91");

    private EditCoordinateRecord edit;
    private ViewCoordinateRecord view;
    /** When the store was loaded: every stamp of the starter set is from before it. */
    private long loaded;
    /** Just before and just after a change was given up, before any commit was heard. */
    private long beforeGivenUp;
    private long afterGivenUp;
    private final List<CommitNotification> heard = new ArrayList<>();
    private final Consumer<CommitNotification> hearing = heard::add;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        loaded = System.currentTimeMillis();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default().viewCoordinateRecord();
        // A change given up leaves the records of its transaction, which no commit announces.
        beforeGivenUp = now();
        StampedWriter givenUp = writer("A change given up");
        givenUp.concept(id("Later: given up"));
        givenUp.cancel();
        afterGivenUp = now();
        CommitBroadcaster.subscribe(hearing);
    }

    @AfterAll
    void stopStore() {
        CommitBroadcaster.unsubscribe(hearing);
        PrimitiveData.stop();
    }

    private StampedWriter writer(String name) {
        return StampedWriter.open(name, State.ACTIVE, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    private static PublicId id(String name) {
        return PublicIds.of(UuidT5Generator.get(NAMESPACE, "later-changes:" + name));
    }

    /** A named concept, published. */
    private long concept(String name) {
        PublicId id = id(name);
        StampedWriter writer = writer("A concept: " + name);
        writer.concept(id);
        writer.fullyQualifiedName(id, name);
        writer.commit();
        return PrimitiveData.nid(id);
    }

    private static long publishedAt(long component) {
        return EntityHandle.get(component).expectEntity().versions().getLast().stamp().time();
    }

    /** A time after every commit so far: a commit made later has a later time. */
    private static long now() {
        try {
            Thread.sleep(2);
            long now = System.currentTimeMillis();
            Thread.sleep(2);
            return now;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    @Test
    void aChangeTheViewSeesAfterATimeIsFoundAndOneItDoesNotSeeIsNot() {
        LaterChanges.listen();
        long before = now();
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(view, before, true), "nothing is published yet");

        long concept = concept("Later: one");
        long published = publishedAt(concept);
        assertEquals(OptionalLong.of(published), LaterChanges.newestSeenAfter(view, before, true));
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(view, published, true),
                "nothing is published after the change itself");
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(view, before, true, published),
                "the change passed over is no later change");

        // A view of a time before the change does not see it.
        ViewCoordinateRecord then = view.withStampCoordinate(view.stampCoordinate().withStampPositionTime(before));
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(then, before - 1, true));
        // Nor does a view of modules the change is not in.
        ViewCoordinateRecord elsewhere = view.withStampCoordinate(view.stampCoordinate()
                .withModuleNids(LongIds.set.of(KernelConcept.PRIMORDIAL_MODULE.nid())));
        assertFalse(edit.getDefaultModuleNid() == KernelConcept.PRIMORDIAL_MODULE.nid(), "the change is in another module");
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(elsewhere, before, true));

        // One commit heard is asked of in the same way.
        CommitNotification commit = heard.stream().filter(heardCommit -> heardCommit.commitTime() == published)
                .findFirst().orElseThrow();
        assertEquals(OptionalLong.of(published), LaterChanges.seenAfter(view, before, commit, true));
        assertEquals(OptionalLong.empty(), LaterChanges.seenAfter(then, before - 1, commit, true));
        assertEquals(OptionalLong.empty(), LaterChanges.seenAfter(view, published, commit, true));
    }

    @Test
    void aCommitOnlyOfSetsIsPassedOverForASpecificationThatReadsNoSetsMembers() {
        LaterChanges.listen();
        long set = concept("Later: a set");
        long before = now();
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        builder.concept(builder.hierarchy(builder.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
                IkeConcept.CONCEPT_SET);
        StampedWriter writer = writer("The specification of a set");
        writer.semantic(id("the specification of a set"),
                IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(), PrimitiveData.publicId(set), builder.asDiTree());
        writer.commit();

        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(view, before, false),
                "a specification that reads no set's members is not changed by a set's specification");
        assertTrue(LaterChanges.newestSeenAfter(view, before, true).isPresent(),
                "one that reads the members of sets may be");
        CommitNotification commit = heard.getLast();
        assertTrue(LaterChanges.onlyOfSets(commit));
        assertEquals(OptionalLong.empty(), LaterChanges.seenAfter(view, before, commit, false));
        assertTrue(LaterChanges.seenAfter(view, before, commit, true).isPresent());

        // A commit of anything else is not of sets only.
        concept("Later: not a set");
        assertFalse(LaterChanges.onlyOfSets(heard.getLast()));
        assertTrue(LaterChanges.newestSeenAfter(view, before, false).isPresent());
    }

    @Test
    void aTimeBeforeCommitsWereHeardIsAnsweredFromTheStoresStamps() {
        LaterChanges.listen();
        // The starter set was loaded, not committed: its stamps were never heard, and are read from the store.
        ViewCoordinateRecord whenLoaded = view.withStampCoordinate(view.stampCoordinate().withStampPositionTime(loaded));
        OptionalLong newest = LaterChanges.newestSeenAfter(whenLoaded, Long.MIN_VALUE + 1, true);
        assertTrue(newest.isPresent(), "the view sees the starter set's changes");
        assertTrue(newest.getAsLong() <= loaded, "and none from after it was loaded");
        assertEquals(newest, LaterChanges.newestSeenAfter(whenLoaded, Long.MIN_VALUE + 1, true),
                "asked again, the answer is the same");
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(whenLoaded, newest.getAsLong(), true));
    }

    @Test
    void theRecordsOfATransactionAndAChangeGivenUpAreNoChange() {
        LaterChanges.listen();
        AtomicLong records = new AtomicLong();
        EntityService.get().forEachStampEntity(stamp -> {
            if (stamp.moduleNid() == KernelConcept.CHANGE_TRACKING_MODULE.nid()
                    && stamp.time() > beforeGivenUp && stamp.time() < afterGivenUp) {
                records.incrementAndGet();
            }
        });
        assertTrue(records.get() > 0, "the store has records of the transaction given up");
        // The view of the time just after it: nothing published since is seen.
        ViewCoordinateRecord then = view.withStampCoordinate(view.stampCoordinate().withStampPositionTime(afterGivenUp));
        assertEquals(OptionalLong.empty(), LaterChanges.newestSeenAfter(then, beforeGivenUp, true),
                "a record of a transaction is bookkeeping, and a change given up was never published");
    }

    @Test
    void aSpecificationReadsSetsWhenItHasAMemberOf() {
        ConceptSetSpecificationBuilder hierarchy = new ConceptSetSpecificationBuilder();
        hierarchy.concept(hierarchy.hierarchy(hierarchy.root(), ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
                IkeConcept.CONCEPT_SET);
        assertFalse(ConceptSetSpecificationEvaluator.readsSets(hierarchy.asDiTree()));

        ConceptSetSpecificationBuilder member = new ConceptSetSpecificationBuilder();
        member.concept(member.memberOf(member.root()), IkeConcept.CONCEPT_SET);
        assertTrue(ConceptSetSpecificationEvaluator.readsSets(member.asDiTree()));
    }
}
