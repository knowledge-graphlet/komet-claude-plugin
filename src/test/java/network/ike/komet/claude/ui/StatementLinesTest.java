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
package network.ike.komet.claude.ui;

import network.ike.komet.document.DecisionFigure;
import network.ike.komet.document.StructuredBlockKind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An ANF statement as a page reads it: one line under its group, in a reader's words. */
class StatementLinesTest {

    private static final List<String> REMOVAL = List.of(
            "topic:: candidate[Removal of the implant] disp=PENDING",
            "subject_of_information:: candidate[The implant in the jaw joint, in patients] disp=PENDING",
            "statement_time:: [1989,1989] k:Year[year] @id=258707000",
            "result:: [0.8,0.8] candidate[Population share] disp=PENDING",
            "method:: candidate[Clinical report] disp=PENDING",
            "timing:: [0,30] k:Month[month] @id=258706009");

    private static final List<String> COUNTED = List.of(
            "topic:: candidate[Joints counted] disp=PENDING",
            "subject_of_information:: candidate[The implant in the jaw joint, in patients] disp=PENDING",
            "statement_time:: [1989,1989] k:Year[year] @id=258707000",
            "result:: [55,55] candidate[Joints] disp=PENDING");

    /** A statement that says outright it is about the subject of its record, as a block entered in a form does. */
    private static final List<String> ANTIGEN = List.of(
            "topic:: k:Antigen[Severe acute respiratory syndrome coronavirus 2 antigen] @id=1119343008",
            "subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004",
            "statement_time:: [2026,2026] k:Year[year] @id=258707000",
            "result:: [1,1] k:Presence[Presence] @id=52101004",
            "method:: k:Rapid[Rapid immunoassay technique] @id=726449005");

    /** The same statement about a relative, a subject other than the record's. */
    private static final List<String> MOTHERS_ANTIGEN = ANTIGEN.stream().map(line -> line.startsWith("subject_of_information")
            ? "subject_of_information:: k:Mother[Mother of subject] @id=72705000" : line).toList();

    private static final List<String> NARRATIVE = List.of(
            "topic:: candidate[Capping of the cut head of the jawbone with the PTFE composite] disp=PENDING",
            "subject_of_information:: candidate[Jaw joints with the disc left in place, in patients] disp=PENDING",
            "statement_time:: [1982,1982] k:Year[year] @id=258707000",
            "text:: \"12 patients; the composite was not a disc replacement\"");

    private static List<String> words(DecisionFigure figure) {
        return figure.marks().stream().filter(DecisionFigure.Text.class::isInstance).map(m -> ((DecisionFigure.Text) m).text()).toList();
    }

    private static List<String> words(DecisionFigure figure, String role) {
        return figure.marks().stream().filter(DecisionFigure.Text.class::isInstance).filter(m -> m.role().equals(role))
                .map(m -> ((DecisionFigure.Text) m).text()).toList();
    }

    @Test
    void aMeasureReadsInAReadersWords() {
        assertEquals("Present", StatementLines.measure("[1,1] presence"));
        assertEquals("Absent", StatementLines.measure("[0,0] presence"));
        assertEquals("Not determined", StatementLines.measure("[0,1] presence"));
        assertEquals("80%", StatementLines.measure("[0.8,0.8] Population share"));
        assertEquals("30% to 70%", StatementLines.measure("[0.3,0.7] Population share"));
        assertEquals("55 joints", StatementLines.measure("[55,55] Joints"));
        assertEquals("1 month", StatementLines.measure("[1,1] month"));
        assertEquals("$100,000", StatementLines.measure("[100000,100000] US dollar"));
        assertEquals("at least 2 year", StatementLines.measure("[2,INF) year"));
        assertEquals("less than 5 month", StatementLines.measure("[,5) month"));
        assertEquals("1", StatementLines.measure("[1,1] Countable quantity"));
    }

    @Test
    void aUnitIsItsOwnNameBesideAnyNumberWithNoPluralMadeFromIt() {
        // the line once added an "s" beside any number but one: "3 to 5 numbers", and it would have written "2 inchs"
        assertEquals("3 to 5 number", StatementLines.measure("[3,5] Number"));
        assertEquals("0 to 21 year", StatementLines.measure("[0,21] Year"));
        assertEquals("6 score", StatementLines.measure("[6,6] Score"));
        assertEquals("2 inch", StatementLines.measure("[2,2] Inch"));
        assertEquals("at least 2 foot", StatementLines.measure("[2,INF) foot"));
        assertEquals("1 year", StatementLines.measure("[1,1] Year"), "one of a unit reads as any other number of it does");
        assertEquals("within 5 day", StatementLines.timing("[0,5] day"));
        assertEquals("2 to 4 week", StatementLines.time("[2,4] week"));
        // a unit whose name is plural as written is not made singular either
        assertEquals("55 joints", StatementLines.measure("[55,55] Joints"));
        // and a count is still its number alone
        assertEquals("3 to 5", StatementLines.measure("[3,5] Count"));
        assertEquals("3 to 5", StatementLines.measure("[3,5] Countable quantity"));
    }

    @Test
    void whatIsNotAMeasureStandsAsWritten() {
        assertEquals("Clinical report", StatementLines.measure("Clinical report"));
        assertEquals("[first, second] of three", StatementLines.measure("[first, second] of three"));
    }

    @Test
    void aYearHasNoSeparatorAndATimingFromNothingIsWithin() {
        assertEquals("1982", StatementLines.time("[1982,1982] year"));
        assertEquals("1982 to 1984", StatementLines.time("[1982,1984] year"));
        assertEquals("within 30 month", StatementLines.timing("[0,30] month"));
        assertEquals("within 1 month", StatementLines.timing("[0,1] month"));
        assertEquals("at 24 month", StatementLines.timing("[24,24] month"));
        assertEquals("6 to 12 month", StatementLines.timing("[6,12] month"));
    }

    @Test
    void aStatementIsReadFromItsFields() {
        StatementLines.Statement statement = StatementLines.read("[anf,type=performance]", REMOVAL);
        assertEquals("performance", statement.type());
        assertEquals("Removal of the implant", statement.topic());
        assertEquals("The implant in the jaw joint, in patients", statement.group());
        assertEquals("80%", statement.result());
        assertEquals("within 30 month", statement.within());
        assertEquals("Clinical report", statement.how());
        assertEquals("1989", statement.when());
        assertTrue(statement.rest().isEmpty(), statement.rest().toString());
    }

    @Test
    void aLineHasNoFieldNameAndNoIntervalNotation() {
        DecisionFigure figure = StatementLines.figure(StatementLines.read("[anf,type=performance]", REMOVAL), true);
        assertEquals(StatementLines.ROLE, figure.role());
        assertEquals(List.of("The implant in the jaw joint, in patients"), words(figure, "statement-group"));
        assertEquals(List.of("Removal of the implant"), words(figure, "statement-topic"));
        assertEquals(List.of("80%"), words(figure, "statement-result"));
        assertEquals(List.of("within 30 month"), words(figure, "statement-timing"));
        assertEquals(List.of("Clinical report · 1989"), words(figure, "statement-detail"));
        String all = String.join(" ", words(figure));
        assertFalse(all.contains("subject_of_information") || all.contains("statement_time") || all.contains("topic")
                || all.contains("[") || all.contains("@id") || all.contains("disp="), all);
    }

    @Test
    void aNarrativeHasItsWordsWhereAResultWouldBe() {
        DecisionFigure figure = StatementLines.figure(StatementLines.read("[anf,type=narrative,id=gallagher-1982]", NARRATIVE), true);
        assertTrue(words(figure, "statement-result").isEmpty());
        String detail = String.join(" ", words(figure, "statement-detail"));
        assertTrue(detail.startsWith("“12 patients; the composite was not a disc replacement”"), detail);
        assertTrue(detail.endsWith("1982"), detail);
    }

    @Test
    void aFieldWithNoPlaceOfItsOwnIsNamedInPlainWords() {
        StatementLines.Statement statement = StatementLines.read("[anf,type=request]", List.of(
                "topic:: k:Mra[MRA of head] @id=x", "requested_result:: [1,1] k:Count[Countable quantity] @id=y",
                "subject_of_record:: candidate[The patient] disp=PENDING"));
        assertEquals("1", statement.result());
        assertEquals(List.of("subject of record: The patient"), statement.rest());
        String detail = String.join(" ", words(StatementLines.figure(statement, true), "statement-detail"));
        assertTrue(detail.startsWith("requested"), detail);
    }

    @Test
    void aGroupIsNamedOnceInARun() {
        DocumentBlockKinds.Anf kind = new DocumentBlockKinds.Anf();
        assertTrue(kind.readsAsRun());
        StructuredBlockKind.Source removal = source("[anf,type=performance]", REMOVAL);
        StructuredBlockKind.Source counted = source("[anf,type=performance]", COUNTED);
        StructuredBlockKind.Source narrative = source("[anf,type=narrative]", NARRATIVE);
        StructuredBlockKind.Context context = new StructuredBlockKind.Context(null, new ProfileBlocks().shared(), 14, null);

        DecisionFigure first = kind.figures(removal, List.of(narrative), context).getFirst();
        assertEquals(List.of("The implant in the jaw joint, in patients"), words(first, "statement-group"), "a new group is named");
        DecisionFigure second = kind.figures(counted, List.of(narrative, removal), context).getFirst();
        assertTrue(words(second, "statement-group").isEmpty(), "the group of the statement before is not named again");
        assertEquals(List.of("55 joints"), words(second, "statement-result"));
        DecisionFigure alone = kind.figures(counted, context).getFirst();
        assertEquals(List.of("The implant in the jaw joint, in patients"), words(alone, "statement-group"), "a statement that begins a run names its group");
    }

    @Test
    void aStatementAboutTheSubjectOfItsRecordHasNoHeading() {
        StatementLines.Statement antigen = StatementLines.read("[anf,type=performance]", ANTIGEN);
        assertEquals("", antigen.group(), "the subject of the record is no group of its own");
        assertFalse(antigen.groupInWords());
        assertEquals(List.of(), antigen.rest(), "and is not said among the statement's other fields");
        DecisionFigure figure = StatementLines.figure(antigen, true);
        assertEquals(List.of(), words(figure, "statement-group"), "so the line has no heading, alone or at the head of a run");
        assertEquals(List.of("Present"), words(figure, "statement-result"));
        assertFalse(String.join(" ", words(figure)).contains("Subject of record"), String.join(" ", words(figure)));

        // a statement that names no subject of information is about the subject of its record, and reads the same
        StatementLines.Statement unsaid = StatementLines.read("[anf,type=performance]",
                ANTIGEN.stream().filter(line -> !line.startsWith("subject_of_information")).toList());
        assertEquals(words(figure), words(StatementLines.figure(unsaid, true)));

        // the concept is known by its identifier, whatever name a knowledge base gives it
        assertEquals("", StatementLines.read("[anf,type=performance]", List.of("topic:: candidate[Cough] disp=PENDING",
                "subject_of_information:: k:Patient[Subject of record (person)] @id=410604004")).group());
        assertEquals("Subject of record", StatementLines.read("[anf,type=performance]", List.of("topic:: candidate[Cough] disp=PENDING",
                "subject_of_information:: candidate[Subject of record] disp=PENDING")).group(),
                "words with no concept are not taken for it");
    }

    @Test
    void aStatementAboutAnotherSubjectStandsInBeneathItsHeading() {
        DecisionFigure ofRecord = StatementLines.figure(StatementLines.read("[anf,type=performance]", ANTIGEN), true);
        DecisionFigure mothers = StatementLines.figure(StatementLines.read("[anf,type=performance]", MOTHERS_ANTIGEN), true);
        assertEquals(List.of("Mother of subject"), words(mothers, "statement-group"));
        assertEquals(0.0, at(mothers, "statement-group"), 0.001, "the heading is at the margin");
        assertEquals(at(ofRecord, "statement-topic") + 12, at(mothers, "statement-topic"), 0.001,
                "and the statement about that subject is set in beneath it");
        assertEquals(at(ofRecord, "statement-detail") + 12, at(mothers, "statement-detail"), 0.001);
        assertEquals(left(ofRecord, "statement-sign") + 12, left(mothers, "statement-sign"), 0.001, "with its sign");
        assertEquals(at(ofRecord, "statement-result"), at(mothers, "statement-result"), 0.001, "the results of a run stay in one column");

        // the next statement about the same subject is set in too, with no heading; one about the record's subject is back at the margin
        DecisionFigure next = StatementLines.figure(StatementLines.read("[anf,type=performance]", MOTHERS_ANTIGEN), false);
        assertEquals(List.of(), words(next, "statement-group"));
        assertEquals(at(mothers, "statement-topic"), at(next, "statement-topic"), 0.001);

        DocumentBlockKinds.Anf kind = new DocumentBlockKinds.Anf();
        StructuredBlockKind.Context context = new StructuredBlockKind.Context(null, new ProfileBlocks().shared(), 14, null);
        StructuredBlockKind.Source mother = source("[anf,type=performance]", MOTHERS_ANTIGEN);
        StructuredBlockKind.Source record = source("[anf,type=performance]", ANTIGEN);
        DecisionFigure after = kind.figures(record, List.of(mother), context).getFirst();
        assertEquals(List.of(), words(after, "statement-group"), "a statement about the record's subject after a group has no heading");
        assertEquals(at(ofRecord, "statement-topic"), at(after, "statement-topic"), 0.001, "and is back at the margin");
        DecisionFigure again = kind.figures(mother, List.of(mother, record), context).getFirst();
        assertEquals(List.of("Mother of subject"), words(again, "statement-group"), "a group that begins again is named again");
    }

    /** Where the first text of a role begins. */
    private static double at(DecisionFigure figure, String role) {
        return figure.marks().stream().filter(DecisionFigure.Text.class::isInstance).map(DecisionFigure.Text.class::cast)
                .filter(text -> text.role().equals(role)).findFirst().orElseThrow().x();
    }

    /** The left edge of the leftmost rectangle of a role. */
    private static double left(DecisionFigure figure, String role) {
        return figure.marks().stream().filter(DecisionFigure.Rect.class::isInstance).map(DecisionFigure.Rect.class::cast)
                .filter(rect -> rect.role().equals(role)).mapToDouble(DecisionFigure.Rect::x).min().orElseThrow();
    }

    @Test
    void aStatementHasItsBarAndWordsWithNoConceptHaveTheirMark() {
        DecisionFigure figure = StatementLines.figure(StatementLines.read("[anf,type=performance]", REMOVAL), true);
        assertEquals(3, figure.marks().stream().filter(mark -> mark.role().equals("statement-sign")).count(),
                "the sign of a statement at the head of the line: a tile, and on it an upright stroke and a stroke out of its middle");
        DecisionFigure.Text group = figure.marks().stream().filter(DecisionFigure.Text.class::isInstance).map(DecisionFigure.Text.class::cast)
                .filter(text -> text.role().equals("statement-group")).findFirst().orElseThrow();
        assertFalse(group.italic(), "the group is not set apart by italics");
        assertTrue(group.bold(), "it is named as a name is");
        assertEquals(List.of("?", "?"), words(figure, "statement-words-mark"), "the group and the topic are words with no concept yet");
        assertTrue(group.x() > 0, "the group's words begin after their mark");
        assertEquals(2, figure.marks().stream().filter(DecisionFigure.Circle.class::isInstance)
                .filter(mark -> mark.role().equals("statement-words-mark")).count(), "each question mark stands in a ring");
        assertTrue(figure.marks().stream().noneMatch(mark -> mark.role().equals("statement-complex-mark")),
                "one mark for a group's words and a topic's alike: what the words become is settled when they are resolved");

        // a topic that is a concept has no mark; the group, still words, has its own
        List<String> concept = REMOVAL.stream().map(line -> line.startsWith("topic")
                ? "topic:: k:Removal[Removal - action] @id=118292001" : line).toList();
        StatementLines.Statement removal = StatementLines.read("[anf,type=performance]", concept);
        assertFalse(removal.topicInWords());
        assertEquals("Removal - action", StatementLines.read("[anf,type=performance]", List.of(
                "topic:: k:Removal[Removal - action (qualifier value)] @id=118292001")).topic(),
                "a concept is read by its name, without the tag its terminology writes after it");
        assertEquals("Wear-through of the bearing surface (simulator)", StatementLines.read("[anf,type=performance]", List.of(
                "topic:: candidate[Wear-through of the bearing surface (simulator)] disp=PENDING")).topic(), "a candidate's words are left whole");
        assertTrue(removal.groupInWords());
        assertEquals(List.of("?"), words(StatementLines.figure(removal, true), "statement-words-mark"));
        assertEquals(List.of(), words(StatementLines.figure(removal, false), "statement-words-mark"), "a group that is not named has no mark either");

        // words a person chose to keep as words want no concept, and carry no mark
        StatementLines.Statement kept = StatementLines.read("[anf,type=performance]",
                REMOVAL.stream().map(line -> line.replace("disp=PENDING", "disp=LEAVE_NARRATIVE")).toList());
        assertFalse(kept.topicInWords() || kept.groupInWords());
        assertEquals(List.of(), words(StatementLines.figure(kept, true), "statement-words-mark"));
        assertEquals(List.of("Removal of the implant"), words(StatementLines.figure(kept, true), "statement-topic"));
    }

    @Test
    void aUnitReadsWithoutTheTagItsTerminologyGivesIt() {
        // a statement written back from its form names a unit as the knowledge base does, tag and all
        assertEquals("1989", StatementLines.time("[1989,1989] year (qualifier value)"));
        assertEquals("within 30 month", StatementLines.timing("[0,30] month (qualifier value)"));
        assertEquals("at 7 year", StatementLines.timing("[7,7] year (qualifier value)"));
        assertEquals("55 joints", StatementLines.measure("[55,55] Joints (qualifier value)"));
        assertEquals("80%", StatementLines.measure("[0.8,0.8] Population share (property)"));
    }

    @Test
    void aCandidateReadsAsItsNameWhateverItsBlockSaysOfIt() {
        // a block may say how a candidate is disposed, which concepts are nearest it, and the phrase it came from
        List<String> said = REMOVAL.stream().map(line -> line.startsWith("topic") || line.startsWith("subject_of_information")
                ? line + " near=258707000;258706009 text=\"the implant, as the report \\\"names\\\" it\"" : line).toList();
        StatementLines.Statement plain = StatementLines.read("[anf,type=performance]", REMOVAL);
        StatementLines.Statement more = StatementLines.read("[anf,type=performance]", said);
        assertEquals("Removal of the implant", more.topic());
        assertEquals(plain.group(), more.group(), "the same candidate is the same group, so its heading is not said twice");
        assertEquals(plain, more);
    }

    @Test
    void aStatementReadsOnlyTheGroupOfTheStatementBeforeIt() {
        DocumentBlockKinds.Anf kind = new DocumentBlockKinds.Anf();
        assertTrue(kind.showsOwnEdits(), "a statement's form shows each edit as it is made, so the surface keeps it");
        StructuredBlockKind.Source removal = source("[anf,type=performance]", REMOVAL);
        StructuredBlockKind.Source halved = source("[anf,type=performance]",
                REMOVAL.stream().map(line -> line.replace("[0.8,0.8]", "[0.5,0.5]")).toList());
        StructuredBlockKind.Source narrative = source("[anf,type=narrative]", NARRATIVE);
        assertNotEquals(removal.content(), halved.content());

        assertEquals(kind.readOfRun(List.of(narrative, removal)), kind.readOfRun(List.of(halved)),
                "another result in the statement before, or another statement before that, changes nothing a statement reads");
        assertNotEquals(kind.readOfRun(List.of(removal)), kind.readOfRun(List.of(narrative)), "the group of the statement before is read");
        assertNotEquals(kind.readOfRun(List.of()), kind.readOfRun(List.of(removal)), "a statement that begins a run reads none");
    }

    @Test
    void aBlockThatNamesNoTopicPrintsItsFields() {
        DocumentBlockKinds.Anf kind = new DocumentBlockKinds.Anf();
        StructuredBlockKind.Context context = new StructuredBlockKind.Context(null, new ProfileBlocks().shared(), 14, null);
        List<DecisionFigure> figures = kind.figures(source("[anf]", List.of("method:: candidate[an inspection] disp=PENDING")), context);
        assertEquals(1, figures.size());
        assertTrue(words(figures.getFirst()).containsAll(List.of("method", "an inspection")), words(figures.getFirst()).toString());
    }

    private static StructuredBlockKind.Source source(String parameters, List<String> content) {
        List<String> lines = new java.util.ArrayList<>();
        lines.add(parameters);
        lines.add("--");
        lines.addAll(content);
        lines.add("--");
        return new StructuredBlockKind.Source(parameters, lines);
    }
}
