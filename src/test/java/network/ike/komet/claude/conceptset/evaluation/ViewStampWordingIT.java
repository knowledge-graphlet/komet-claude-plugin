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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.StampCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.StampPositionRecord;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.State;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The STAMP of a view in words (IKE-Network/ike-issues#1445): the line a count of members is shown
 * with, and the names a reader of a view is shown. The names are the starter set's, read under its
 * default view; the words between them are the line's own and are checked letter for letter.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ViewStampWordingIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    private ViewCalculator view;
    private LongFunction<String> names;
    private LongFunction<String> regular;
    private StampCoordinateRecord stamp;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        view = Calculators.View.Default();
        names = view::getDescriptionTextOrNid;
        regular = ViewNames.regularOf(view);
        stamp = view.viewCoordinateRecord().stampCoordinate();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    @Test
    void theLineNamesThePathThePositionTheModulesAndTheAllowedStatesAsTheStampCoordinateMenuDoes() {
        StampCoordinateRecord latest = stamp.withAllowedStates(StateSet.ACTIVE)
                .withStampPosition(StampPositionRecord.make(Long.MAX_VALUE, KernelConcept.DEVELOPMENT_PATH.nid()))
                .withModuleNids(LongIds.set.empty()).withExcludedModuleNids(LongIds.set.empty());

        assertEquals("Path: Development path \u00B7 Position on path: Latest \u00B7 Modules: all"
                + " \u00B7 Allowed states: Active", line(latest));
        // Each part is named by the concept the menu names that property by, by its regular name.
        assertEquals("Path", regular(KometConcept.PATH_FOR_PATH_COORDINATE));
        assertEquals("Modules", regular(KometConcept.MODULES_FOR_STAMP_COORDINATE));
        assertEquals("Module exclusions", regular(KometConcept.MODULE_EXCLUSION_SET_FOR_STAMP_COORDINATE));
        assertEquals("Allowed states", regular(KometConcept.ALLOWED_STATES_FOR_STAMP_COORDINATE));
        assertEquals("Module order", regular(KometConcept.MODULE_PREFERENCE_ORDER_FOR_STAMP_COORDINATE));
        // The values are the words a reader sees elsewhere, never a number that stands for a concept.
        assertEquals("Active", name(State.ACTIVE));
        assertEquals("Development path", name(KernelConcept.DEVELOPMENT_PATH));
    }

    @Test
    void aPartIsNamedWithoutTheTagItsNameEndsIn() {
        // The starter set gives this concept its qualified name as its regular name too.
        assertEquals("Position on path (SOLOR)", regular(KometConcept.POSITION_ON_PATH));
        assertTrue(line(stamp).contains(" \u00B7 Position on path: Latest \u00B7 "), line(stamp));
    }

    @Test
    void theAllowedStatesAreNamedEachAndNoneIsSaid() {
        assertTrue(line(stamp.withAllowedStates(StateSet.ACTIVE_AND_INACTIVE))
                .endsWith(" \u00B7 Allowed states: " + name(State.ACTIVE) + ", " + name(State.INACTIVE)));
        assertTrue(line(stamp.withAllowedStates(StateSet.INACTIVE))
                .endsWith(" \u00B7 Allowed states: " + name(State.INACTIVE)));
        assertTrue(line(stamp.withAllowedStates(StateSet.ACTIVE_INACTIVE_AND_WITHDRAWN)).endsWith(
                " \u00B7 Allowed states: " + name(State.ACTIVE) + ", " + name(State.INACTIVE) + ", "
                        + name(State.WITHDRAWN)));
        assertTrue(line(stamp.withAllowedStates(StateSet.of())).endsWith(" \u00B7 Allowed states: none"));
        assertNotEquals(name(State.ACTIVE), name(State.INACTIVE));
    }

    @Test
    void aPositionOtherThanTheLatestIsWrittenToTheMinuteInTheZoneAsked() {
        long time = Instant.parse("2020-03-15T10:30:00Z").toEpochMilli();
        StampCoordinateRecord then = stamp.withStampPosition(
                StampPositionRecord.make(time, KernelConcept.DEVELOPMENT_PATH.nid()));

        assertTrue(ViewStampWording.of(then, regular, names, ZoneOffset.UTC)
                .contains(" \u00B7 Position on path: 2020-03-15 10:30 \u00B7 Modules: "));
        assertTrue(ViewStampWording.of(then, regular, names, ZoneId.of("America/Los_Angeles"))
                .contains(" \u00B7 Position on path: 2020-03-15 03:30 \u00B7 Modules: "));
    }

    @Test
    void theModulesAreNamedInOrderAndTheModulesLeftOutAreSaidWhenThereAreSome() {
        String primordial = name(KernelConcept.PRIMORDIAL_MODULE);
        String solor = name(KernelConcept.SOLOR_MODULE);
        assertNotEquals(primordial, solor);
        String first = primordial.compareToIgnoreCase(solor) < 0 ? primordial : solor;
        String second = first.equals(primordial) ? solor : primordial;

        StampCoordinateRecord two = stamp.withExcludedModuleNids(LongIds.set.empty()).withModuleNids(
                LongIds.set.of(KernelConcept.PRIMORDIAL_MODULE.nid(), KernelConcept.SOLOR_MODULE.nid()));
        assertTrue(line(two).contains(" \u00B7 Modules: " + first + ", " + second + " \u00B7 Allowed states: "),
                line(two));

        StampCoordinateRecord allButOne = stamp.withModuleNids(LongIds.set.empty())
                .withExcludedModuleNids(LongIds.set.of(KernelConcept.PRIMORDIAL_MODULE.nid()));
        assertTrue(line(allButOne).contains(" \u00B7 Modules: all \u00B7 Module exclusions: " + primordial
                + " \u00B7 Allowed states: "), line(allButOne));

        StampCoordinateRecord oneButOne = stamp.withModuleNids(LongIds.set.of(KernelConcept.SOLOR_MODULE.nid()))
                .withExcludedModuleNids(LongIds.set.of(KernelConcept.PRIMORDIAL_MODULE.nid()));
        assertTrue(line(oneButOne).contains(" \u00B7 Modules: " + solor + " \u00B7 Module exclusions: " + primordial
                + " \u00B7 Allowed states: "), line(oneButOne));
        // No module is left out: the line does not say so.
        assertFalse(line(two).contains("Module exclusions"), line(two));
    }

    @Test
    void anOrderOfModulesIsSaidInItsOrderWhenTheCoordinateHasOne() {
        assertFalse(line(stamp.withModulePriorityNidList(LongIds.list.empty())).contains("Module order"));
        StampCoordinateRecord ordered = stamp.withModulePriorityNidList(
                LongIds.list.of(KernelConcept.SOLOR_MODULE.nid(), KernelConcept.PRIMORDIAL_MODULE.nid()));
        assertTrue(line(ordered).endsWith(" \u00B7 Module order: " + name(KernelConcept.SOLOR_MODULE) + ", "
                + name(KernelConcept.PRIMORDIAL_MODULE)), line(ordered));
    }

    @Test
    void thePathIsThePathOfTheView() {
        StampCoordinateRecord sandbox = stamp.withStampPosition(
                StampPositionRecord.make(Long.MAX_VALUE, KernelConcept.SANDBOX_PATH.nid()));

        assertTrue(line(sandbox).startsWith("Path: " + name(KernelConcept.SANDBOX_PATH) + " \u00B7 "), line(sandbox));
        assertNotEquals(name(KernelConcept.SANDBOX_PATH), name(KernelConcept.DEVELOPMENT_PATH));
    }

    @Test
    void theLineOfAViewIsTheLineOfItsStamp() {
        assertEquals(ViewStampWording.of(stamp, regular, names, ZoneId.systemDefault()),
                ViewStampWording.of(view.viewCoordinateRecord()));
    }

    @Test
    void aViewOfRetiredConceptsOnlyStillNamesItsStatusAndItsPath() {
        // The status and the path are active concepts with active descriptions, which a view of
        // retired concepts only does not see: read by that view alone they have no name.
        ViewCoordinateRecord retiredOnly = view.viewCoordinateRecord()
                .withStampCoordinate(stamp.withAllowedStates(StateSet.INACTIVE));
        ViewCalculator underRetiredOnly = ViewCalculatorWithCache.getCalculator(retiredOnly);
        assertTrue(underRetiredOnly.getDescriptionText(State.INACTIVE.nid()).isEmpty());
        assertTrue(underRetiredOnly.getDescriptionText(KernelConcept.DEVELOPMENT_PATH.nid()).isEmpty());

        assertEquals("Path: Development path \u00B7 Position on path: Latest \u00B7 Modules: all"
                + " \u00B7 Allowed states: Inactive", ViewStampWording.of(retiredOnly));
        assertEquals("Development path", ViewNames.of(underRetiredOnly).apply(KernelConcept.DEVELOPMENT_PATH.nid()));
    }

    @Test
    void aRetiredConceptWhoseDescriptionWasRetiredWithItIsNamedUnderAViewOfRetiredConceptsOnly() {
        // That view sees the retired description and not the pattern it is read through.
        EntityProxy.Concept retired = EntityProxy.Concept.make("Retired with its description",
                UUID.fromString("c4e9a2d7-51b8-5f03-8a6c-2e7d9b1f4a60"));
        EditCoordinateRecord edit = Coordinates.Edit.Default();
        StampedWriter writer = StampedWriter.open("A retired concept with a retired description", State.INACTIVE,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        writer.concept(retired.publicId());
        writer.fullyQualifiedName(retired.publicId(), "Retired with its description");
        writer.commit();
        ViewCalculator underRetiredOnly = ViewCalculatorWithCache.getCalculator(view.viewCoordinateRecord()
                .withStampCoordinate(stamp.withAllowedStates(StateSet.INACTIVE)));

        assertEquals("Retired with its description", ViewNames.of(underRetiredOnly).apply(retired.nid()));
        // A view of active concepts only has no description for it, and names it as well.
        ViewCalculator underActiveOnly = ViewCalculatorWithCache.getCalculator(view.viewCoordinateRecord()
                .withStampCoordinate(stamp.withAllowedStates(StateSet.ACTIVE)));
        assertTrue(underActiveOnly.getDescriptionText(retired.nid()).isEmpty());
        assertEquals("Retired with its description", ViewNames.of(underActiveOnly).apply(retired.nid()));
    }

    @Test
    void aViewOfOneModuleStillNamesAConceptOfAnother() {
        // A module that no version is written in: the view sees no description at all.
        ViewCoordinateRecord oneModule = view.viewCoordinateRecord().withStampCoordinate(
                stamp.withModuleNids(LongIds.set.of(KernelConcept.SOLOR_OVERLAY_MODULE.nid())));
        ViewCalculator underOneModule = ViewCalculatorWithCache.getCalculator(oneModule);
        assertTrue(underOneModule.getDescriptionText(KernelConcept.DEVELOPMENT_PATH.nid()).isEmpty());

        assertEquals("Development path", ViewNames.of(underOneModule).apply(KernelConcept.DEVELOPMENT_PATH.nid()));
        assertTrue(ViewStampWording.of(oneModule).startsWith("Path: Development path \u00B7 Position on path: Latest"
                + " \u00B7 Modules: " + name(KernelConcept.SOLOR_OVERLAY_MODULE) + " \u00B7 Allowed states: "),
                ViewStampWording.of(oneModule));
    }

    @Test
    void aViewNamesAConceptAsItDidBeforeWhenItHasADescriptionForIt() {
        assertEquals(view.getDescriptionTextOrNid(KernelConcept.DEVELOPMENT_PATH.nid()),
                ViewNames.of(view).apply(KernelConcept.DEVELOPMENT_PATH.nid()));
        assertEquals(view.getDescriptionTextOrNid(State.ACTIVE.nid()), ViewNames.of(view).apply(State.ACTIVE.nid()));
    }

    @Test
    void aConceptWithNoDescriptionReadsByItsIdentifierNeverByItsNid() {
        EntityProxy.Concept unnamed = EntityProxy.Concept.make("never described",
                UUID.fromString("7d0c5b1e-3a94-5f28-b6e1-90c2d4a8f3b7"));
        EditCoordinateRecord edit = Coordinates.Edit.Default();
        StampedWriter writer = StampedWriter.open("A concept with no description", State.ACTIVE,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(edit.getDefaultModuleNid()),
                ConceptFacade.make(edit.getDefaultPathNid()));
        writer.concept(unnamed.publicId());
        writer.commit();

        assertEquals("7d0c5b1e-3a94-5f28-b6e1-90c2d4a8f3b7", ViewNames.of(view).apply(unnamed.nid()));
    }

    private String line(StampCoordinateRecord of) {
        return ViewStampWording.of(of, regular, names, ZoneOffset.UTC);
    }

    private String regular(EntityFacade property) {
        return regular.apply(property.nid());
    }

    private String name(State status) {
        return names.apply(status.nid());
    }

    private String name(EntityFacade concept) {
        return names.apply(concept.nid());
    }
}
