/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.ConceptSetMemberExport.Exported;
import network.ike.komet.claude.conceptset.ConceptSetMemberExport.Source;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.evaluation.ViewNames;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.document.ComponentText;
import org.eclipse.collections.api.factory.primitive.LongSets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The members of a concept set written as a file of tab-separated text
 * ({@link ConceptSetMemberExport}; IKE-Network/ike-issues#1445; KEC, 2026-12-11): a line for each
 * member, with its public identifier, the name the view shows and Active or Inactive, in the order
 * of the names, under a heading line and lines that say which specification and view the members
 * came from.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetMemberExportIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("7c1e4b90-6a2d-5e83-9f47-0b5d8c3a2e16");

    private EditCoordinateRecord edit;
    /** Active concepts only, as a card's view is until a person changes it. */
    private ViewCalculator view;
    /** The same view with retired concepts allowed as well. */
    private ViewCalculator withRetired;

    @TempDir
    Path folder;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
        withRetired = ViewCalculatorWithCache.getCalculator(view.viewCoordinateRecord().withStampCoordinate(
                view.viewCoordinateRecord().stampCoordinate().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE)));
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
        return PublicIds.of(UuidT5Generator.get(NAMESPACE, "concept-set-member-export:" + name));
    }

    /** A named, published concept. */
    private long concept(String name) {
        PublicId id = id(name);
        StampedWriter writer = writer("A concept: " + name, State.ACTIVE);
        writer.concept(id);
        writer.fullyQualifiedName(id, name);
        writer.commit();
        return PrimitiveData.nid(id);
    }

    /** Retires a concept: a new version of it, not active. Its name stays as it was. */
    private void retire(long concept) {
        StampedWriter writer = writer("Retire a concept", State.INACTIVE);
        writer.concept(PrimitiveData.publicId(concept));
        writer.commit();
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

    private static ConceptSetSpecificationResult members(ViewCalculator under, long... concepts) {
        return new ConceptSetSpecificationResult(under.viewCoordinateRecord(), LongSets.immutable.of(concepts));
    }

    private static List<String> lines(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.endsWith("\n"), "every line ends, the last one too");
        assertFalse(text.contains("\r"), "a line ends in a line feed alone");
        return List.of(text.split("\n"));
    }

    private static String identifier(long concept) {
        return ComponentText.publicIdKey(concept).orElseThrow();
    }

    @Test
    void aMemberIsALineOfItsPublicIdentifierItsNameAndItsStatusInTheOrderOfTheNames() throws IOException {
        long set = setWithSpecification("Exported set of three", true);
        long zebra = concept("Export: zebra");
        long apple = concept("Export: Apple");
        long mango = concept("Export: mango");
        retire(mango);
        // counted at 2026-12-12 22:32:05 UTC
        ConceptSetSpecificationResult members = new ConceptSetSpecificationResult(withRetired.viewCoordinateRecord(),
                LongSets.immutable.of(zebra, apple, mango), 1_797_114_725_000L);
        LongFunction<String> names = ViewNames.of(withRetired);
        Path file = folder.resolve("three.tsv");

        Source source = ConceptSetMemberExport.source(set, "<< `Concept set`", withRetired);
        Exported exported = ConceptSetMemberExport.export(file, source, members, names, withRetired, () -> false);

        assertTrue(exported.completed(), exported.message());
        assertEquals("Wrote 3 members to three.tsv, in " + folder.toAbsolutePath() + ".", exported.message());
        List<String> lines = lines(file);
        assertEquals(11, lines.size(), String.join("\n", lines));
        assertTrue(lines.get(0).matches("# Members of a concept set, written by Komet on"
                + " \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC"), lines.get(0));
        assertEquals("# Set: Exported set of three", lines.get(1));
        String specification = ComponentText.publicIdKey(
                ConceptSetSpecificationWrites.specificationOf(set, withRetired).orElseThrow().publicId());
        assertTrue(lines.get(2).matches("# Specification: " + specification
                + ", the version of \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC"), lines.get(2));
        assertEquals("# ECL text: << `Concept set`", lines.get(3));
        assertEquals("# View: " + members.viewStamp(), lines.get(4));
        // when the members were counted, which may be well before the file is written
        assertEquals("# Counted at: 2026-12-12 22:32 UTC", lines.get(5));
        assertEquals("# Members: 3", lines.get(6));
        assertEquals("Public identifier\tName\tStatus", lines.get(7));
        // By name, letter case aside: Apple, mango, zebra.
        assertEquals(identifier(apple) + "\tExport: Apple\tActive", lines.get(8));
        assertEquals(identifier(mango) + "\tExport: mango\tInactive", lines.get(9));
        assertEquals(identifier(zebra) + "\tExport: zebra\tActive", lines.get(10));
        for (String line : lines) {
            for (long member : new long[] {zebra, apple, mango, set}) {
                assertFalse(line.contains(Long.toString(member)), "a line names no nid: " + line);
            }
        }
        try (Stream<Path> left = Files.list(folder)) {
            assertEquals(List.of(file), left.toList(), "nothing is left beside the file");
        }
        // The file is made as any file a person saves is: whoever the folder lets read it can.
        if (Files.getFileStore(folder).supportsFileAttributeView("posix")) {
            Path any = Files.createFile(folder.resolve("as-any-file"));
            assertEquals(Files.getPosixFilePermissions(any), Files.getPosixFilePermissions(file));
            Files.delete(any);
        }
    }

    @Test
    void aTabOrALineEndInANameIsWrittenAsASpaceSoALineStaysThreeFields() throws IOException {
        long one = concept("Export: one field");
        Path file = folder.resolve("fields.tsv");

        Exported exported = ConceptSetMemberExport.export(file, new Source("A set\tof\none", "of a test", "<< a\n\tb"),
                members(view, one), nid -> "a name\twith a tab\r\nand a line end ", view, () -> false);

        assertTrue(exported.completed(), exported.message());
        List<String> lines = lines(file);
        assertEquals("# Set: A set of one", lines.get(1));
        assertEquals("# Specification: of a test", lines.get(2));
        assertEquals("# ECL text: << a b", lines.get(3));
        assertEquals("# Members: 1", lines.get(6));
        assertEquals(identifier(one) + "\ta name with a tab and a line end\tActive", lines.getLast());
        assertEquals(3, lines.getLast().split("\t").length);
    }

    @Test
    void theLinesAboveSayWhereTheSpecificationStands() {
        // A specification that is of no named set.
        Source unnamed = ConceptSetMemberExport.source(0, null, view);
        assertEquals(new Source(null, "of no named set, and not stored in the knowledge base", null), unnamed);
        ConceptSetSpecificationResult none = new ConceptSetSpecificationResult(view.viewCoordinateRecord(),
                LongSets.immutable.empty(), 0L);
        List<String> heading = ConceptSetMemberExport.heading(unnamed, none, java.time.Instant.EPOCH);
        assertEquals(List.of("# Members of a concept set, written by Komet on 1970-01-01 00:00 UTC",
                "# Set: not named",
                "# Specification: of no named set, and not stored in the knowledge base",
                "# View: " + none.viewStamp(),
                "# Counted at: 1970-01-01 00:00 UTC",
                "# Members: 0",
                "Public identifier\tName\tStatus"), heading);

        // A set whose specification is not published yet.
        long waiting = setWithSpecification("Exported set, not published", false);
        Source unpublished = ConceptSetMemberExport.source(waiting, "<< `Concept set`", view);
        assertEquals("Exported set, not published", unpublished.set());
        assertEquals(ComponentText.publicIdKey(ConceptSetSpecificationWrites.specificationOf(waiting, view)
                .orElseThrow().publicId()) + ", a version not yet published", unpublished.specification());

        // A concept that has no specification.
        long bare = concept("Exported concept with no specification");
        assertEquals(new Source("Exported concept with no specification",
                "not stored in the knowledge base under this view", null),
                ConceptSetMemberExport.source(bare, null, view));
    }

    @Test
    void anExportGivenUpLeavesNoFileAndAFileThatWasThereStaysAsItWas() throws IOException {
        long one = concept("Export: given up");
        Path file = folder.resolve("given-up.tsv");
        Source source = new Source("A set", "of a test", null);

        Exported given = ConceptSetMemberExport.export(file, source, members(view, one), ViewNames.of(view), view,
                () -> true);

        assertFalse(given.completed());
        assertEquals("The export was given up. No file was written.", given.message());
        try (Stream<Path> left = Files.list(folder)) {
            assertEquals(List.of(), left.toList(), "no file, and no part of one");
        }

        Files.writeString(file, "what was there before\n");
        Exported again = ConceptSetMemberExport.export(file, source, members(view, one), ViewNames.of(view), view,
                () -> true);
        assertFalse(again.completed());
        assertEquals("what was there before\n", Files.readString(file));

        // An export that is not given up replaces the file.
        Exported replaced = ConceptSetMemberExport.export(file, source, members(view, one), ViewNames.of(view), view,
                () -> false);
        assertTrue(replaced.completed(), replaced.message());
        assertEquals(identifier(one) + "\tExport: given up\tActive", lines(file).getLast());
    }

    @Test
    void aFileThatCannotBeWrittenIsSaidAndNothingIsWritten() {
        long one = concept("Export: nowhere");
        Path file = folder.resolve("no-such-folder").resolve("members.tsv");

        Exported exported = ConceptSetMemberExport.export(file, new Source("A set", "of a test", null),
                members(view, one), ViewNames.of(view), view, () -> false);

        assertFalse(exported.completed());
        assertEquals("The members could not be written to members.tsv: there is no folder "
                + folder.resolve("no-such-folder").toAbsolutePath() + ".", exported.message());
        assertFalse(Files.exists(file));
    }

    @Test
    void theFileIsNamedByTheSetWithoutTheCharactersAFileNameCannotHave() {
        assertEquals("Heart disease members.tsv", ConceptSetMemberExport.fileName("Heart disease"));
        assertEquals("Either or members.tsv", ConceptSetMemberExport.fileName("Either/or"));
        assertEquals("A B C members.tsv", ConceptSetMemberExport.fileName(" A:\tB \"C\"? "));
        assertEquals("Concept set members.tsv", ConceptSetMemberExport.fileName(null));
        assertEquals("Concept set members.tsv", ConceptSetMemberExport.fileName(" / "));
    }
}
