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
package network.ike.komet.claude.questionnaire;

import network.ike.komet.claude.questionnaire.QuestionnaireChecks.Asked;
import network.ike.komet.claude.questionnaire.QuestionnaireChecks.Kind;
import network.ike.komet.claude.questionnaire.QuestionnaireChecks.Note;
import network.ike.komet.claude.questionnaire.QuestionnaireChecks.Presence;
import network.ike.komet.claude.questionnaire.QuestionnaireChecks.Subject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The answers of a form read against a hierarchy: an answer that disagrees with another, and an
 * answer that follows from another. The hierarchy here is three concepts, numbered: a
 * gastrointestinal hemorrhage (2) is a kind of bleeding (1), and shock (3) is neither.
 */
class QuestionnaireChecksTest {

    private static final long BLEEDING = 1;
    private static final long GI_HEMORRHAGE = 2;
    private static final long SHOCK = 3;

    private static final QuestionnaireChecks.Hierarchy HIERARCHY = (concept, other) -> concept == GI_HEMORRHAGE && other == BLEEDING;

    private static Asked asked(String entry, long topic, Presence presence) {
        return new Asked(entry, entry, topic, Subject.OF_RECORD, Optional.ofNullable(presence));
    }

    @Test
    void aResultIsReadOnThePresenceScale() {
        assertEquals(Optional.of(Presence.PRESENT), QuestionnaireChecks.presence("[1,1] k:Presence[presence] @id=705057003"));
        assertEquals(Optional.of(Presence.ABSENT), QuestionnaireChecks.presence("[0,0] k:Presence[Presence] @id=705057003"));
        assertEquals(Optional.empty(), QuestionnaireChecks.presence("[0,1] k:Presence[presence] @id=705057003"),
                "not determined is neither");
        assertEquals(Optional.empty(), QuestionnaireChecks.presence("[1,1] k:Day[day] @id=258703001"), "one day is not present");
        assertEquals(Optional.empty(), QuestionnaireChecks.presence("[1,1] candidate[presence] disp=PENDING"),
                "words that are not yet a concept are no scale");
        assertEquals(Optional.empty(), QuestionnaireChecks.presence("present"));
    }

    @Test
    void aKindPresentUnderAnAbsentParentDisagreesBeneathBoth() {
        List<Note> notes = QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, Presence.ABSENT),
                asked("Gastrointestinal hemorrhage", GI_HEMORRHAGE, Presence.PRESENT), asked("Shock", SHOCK, Presence.ABSENT)), HIERARCHY);

        assertEquals(List.of(
                new Note("Bleeding", Kind.DISAGREES, "Gastrointestinal hemorrhage is a kind of Bleeding in this knowledge base,"
                        + " and Gastrointestinal hemorrhage is answered as present."),
                new Note("Gastrointestinal hemorrhage", Kind.DISAGREES, "Gastrointestinal hemorrhage is a kind of Bleeding in this"
                        + " knowledge base, and Bleeding is answered as absent.")), notes);
    }

    @Test
    void aKindPresentAnswersItsUnansweredParent() {
        List<Note> notes = QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, null),
                asked("Gastrointestinal hemorrhage", GI_HEMORRHAGE, Presence.PRESENT)), HIERARCHY);

        assertEquals(List.of(new Note("Bleeding", Kind.FOLLOWS, "Present follows from Gastrointestinal hemorrhage, which is a"
                + " kind of Bleeding in this knowledge base.")), notes);
    }

    @Test
    void answersThatAgreeAndAnswersOfUnrelatedTopicsGiveNoNote() {
        assertTrue(QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, Presence.PRESENT),
                asked("Gastrointestinal hemorrhage", GI_HEMORRHAGE, Presence.PRESENT)), HIERARCHY).isEmpty());
        assertTrue(QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, Presence.PRESENT),
                asked("Gastrointestinal hemorrhage", GI_HEMORRHAGE, Presence.ABSENT)), HIERARCHY).isEmpty(),
                "bleeding of another kind is no disagreement");
        assertTrue(QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, Presence.ABSENT),
                asked("Shock", SHOCK, Presence.PRESENT)), HIERARCHY).isEmpty());
        assertTrue(QuestionnaireChecks.notes(List.of(asked("Bleeding", BLEEDING, Presence.ABSENT),
                asked("Gastrointestinal hemorrhage", GI_HEMORRHAGE, null)), HIERARCHY).isEmpty(),
                "absent says nothing of an unanswered kind that a note is owed for");
    }

    @Test
    void onlyEntriesWhoseTopicIsAConceptOfTheKnowledgeBaseTakePart() {
        QuestionnaireText.Form form = QuestionnaireText.parse(QuestionnaireTextTest.FORM);

        List<Asked> asked = QuestionnaireChecks.asked(form, identifier -> switch (identifier) {
            case "131148009" -> OptionalLong.of(BLEEDING);
            case "74474003" -> OptionalLong.of(GI_HEMORRHAGE);
            default -> OptionalLong.empty();
        });

        assertEquals(List.of(new Asked("bleeding", "Bleeding", BLEEDING, Subject.OF_RECORD, Optional.of(Presence.PRESENT)),
                new Asked("gastrointestinal-hemorrhage", "Gastrointestinal hemorrhage", GI_HEMORRHAGE, Subject.OF_RECORD, Optional.empty())), asked,
                "the entries whose topics the knowledge base lacks are left out");
    }

    @Test
    void aFurtherStatementOfAnAnswerTakesPartUnderTheNameOfItsTopic() {
        QuestionnaireText.Form unanswered = QuestionnaireText.parse(QuestionnaireTextTest.SEVERAL);
        QuestionnaireText.Form form = QuestionnaireText.parse(QuestionnaireText.withAnswer(QuestionnaireTextTest.SEVERAL,
                unanswered.entry("classification").orElseThrow(), Optional.of("Lab-confirmed case")));

        List<Asked> asked = QuestionnaireChecks.asked(form, identifier -> switch (identifier) {
            case "840539006" -> OptionalLong.of(SHOCK);
            case "871562009" -> OptionalLong.of(BLEEDING);
            default -> OptionalLong.empty();
        });

        assertEquals(List.of(new Asked("classification", "How was the case classified?", SHOCK, Subject.OF_RECORD, Optional.of(Presence.PRESENT)),
                new Asked("classification", "Detection of SARS-CoV-2", BLEEDING, Subject.OF_RECORD, Optional.of(Presence.PRESENT))), asked,
                "the entry's own statement, then the further one, which stands beneath the same entry");
    }

    @Test
    void eachMemberAnExpandedAnswerIsStatedOfTakesPartUnderItsOwnName() {
        QuestionnaireText.Form unanswered = QuestionnaireText.parse(QuestionnaireTextTest.COMPLEX);
        QuestionnaireText.Form form = QuestionnaireText.parse(QuestionnaireText.withAnswer(QuestionnaireTextTest.COMPLEX,
                unanswered.entry("nvd").orElseThrow(), Optional.of("No"))).expanded(topic -> topic.contains("@id=nvd")
                ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("nausea", "k:Nausea[Nausea] @id=422587007"),
                        new QuestionnaireText.Member("vomiting", "k:Vomiting[Vomiting] @id=422400008")),
                        QuestionnaireText.Unsafe.REFUSE))
                : Optional.empty());

        List<Asked> asked = QuestionnaireChecks.asked(form, identifier -> switch (identifier) {
            case "422587007" -> OptionalLong.of(BLEEDING);
            case "422400008" -> OptionalLong.of(SHOCK);
            default -> OptionalLong.empty();
        });

        assertEquals(List.of(new Asked("nvd", "Nausea", BLEEDING, Subject.OF_RECORD, Optional.of(Presence.ABSENT)),
                new Asked("nvd", "Vomiting", SHOCK, Subject.OF_RECORD, Optional.of(Presence.ABSENT))), asked,
                "the Complex Concept is no statement's topic: its members are, each with the answer's value");
    }

    @Test
    void theStatementsOfOneAnswerAreNotSaidToFollowFromEachOtherAndMayDisagree() {
        Asked whole = new Asked("one", "Bleeding", BLEEDING, Subject.OF_RECORD, Optional.empty());
        Asked part = new Asked("one", "Gastrointestinal hemorrhage", GI_HEMORRHAGE, Subject.OF_RECORD, Optional.of(Presence.PRESENT));
        assertTrue(QuestionnaireChecks.notes(List.of(whole, part), HIERARCHY).isEmpty(),
                "one answer said both, so neither follows from the other");

        Asked absent = new Asked("one", "Bleeding", BLEEDING, Subject.OF_RECORD, Optional.of(Presence.ABSENT));
        assertEquals(2, QuestionnaireChecks.notes(List.of(absent, part), HIERARCHY).size(),
                "a choice that states a kind present and its parent absent is marked, as two entries would be");
    }

    /** The subject of the record, as a form writes it. */
    private static final String OF_RECORD = "k:SubjectOfRecord[Subject of record] @id=410604004";
    private static final String WILD_BIRD = "k:WildBird[Wild bird] @id=wild-bird";
    private static final String MOTHER = "k:Mother[Mother of subject] @id=72705000";

    /** The notes of a form that asks about bleeding of one subject and gastrointestinal hemorrhage of another. */
    private static List<Note> notes(String bleedingSubject, String bleeding, String hemorrhageSubject) {
        String text = """
                form: "Two subjects"
                  answers: occurrence
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                  entry: "Bleeding" id=bleeding answers=occurrence
                    topic = k:Bleeding[Bleeding] @id=131148009
                """ + line("subject_of_information", bleedingSubject) + line("answer", bleeding) + """
                  entry: "Gastrointestinal hemorrhage" id=hemorrhage answers=occurrence
                    topic = k:GiHemorrhage[Gastrointestinal hemorrhage] @id=74474003
                """ + line("subject_of_information", hemorrhageSubject) + line("answer", "Yes");
        QuestionnaireText.Form form = QuestionnaireText.parse(text);
        assertEquals(List.of(), form.problems());
        return QuestionnaireChecks.notes(QuestionnaireChecks.asked(form, identifier -> switch (identifier) {
            case "131148009" -> OptionalLong.of(BLEEDING);
            case "74474003" -> OptionalLong.of(GI_HEMORRHAGE);
            case "410604004" -> OptionalLong.of(10);
            // one concept, by either of two identifiers
            case "wild-bird", "bird-in-the-wild" -> OptionalLong.of(11);
            case "72705000" -> OptionalLong.of(12);
            default -> OptionalLong.empty();
        }), HIERARCHY);
    }

    /** A field's line within an entry; nothing for a field that is not written. */
    private static String line(String word, String value) {
        return value == null ? "" : "    " + word + " = " + value + "\n";
    }

    private static List<Kind> kinds(List<Note> notes) {
        return notes.stream().map(Note::kind).toList();
    }

    @Test
    void answersAboutDifferentSubjectsDoNotDisagree() {
        assertEquals(List.of(), notes(WILD_BIRD, "No", OF_RECORD), "absent in the bird, present in the patient");
        assertEquals(List.of(), notes(WILD_BIRD, "No", null), "an entry that names no subject is about the subject of record");
        assertEquals(List.of(), notes(null, "No", WILD_BIRD));
        assertEquals(List.of(), notes(WILD_BIRD, "No", MOTHER));
    }

    @Test
    void anAnswerDoesNotFollowFromOneAboutAnotherSubject() {
        assertEquals(List.of(), notes(WILD_BIRD, null, OF_RECORD));
        assertEquals(List.of(), notes(null, null, WILD_BIRD));
    }

    @Test
    void answersAboutTheSameSubjectAreReadAgainstEachOther() {
        List<Kind> disagree = List.of(Kind.DISAGREES, Kind.DISAGREES);
        assertEquals(disagree, kinds(notes(WILD_BIRD, "No", WILD_BIRD)));
        assertEquals(disagree, kinds(notes(WILD_BIRD, "No", "k:Bird[Bird in the wild] @id=bird-in-the-wild")),
                "the concept decides, not the way it is written");
        assertEquals(List.of(Kind.FOLLOWS), kinds(notes(WILD_BIRD, null, WILD_BIRD)));
    }

    @Test
    void anEntryThatNamesNoSubjectIsAboutTheSubjectOfRecord() {
        List<Kind> disagree = List.of(Kind.DISAGREES, Kind.DISAGREES);
        assertEquals(disagree, kinds(notes(null, "No", null)));
        assertEquals(disagree, kinds(notes(null, "No", OF_RECORD)));
        assertEquals(disagree, kinds(notes(OF_RECORD, "No", null)));
        assertEquals(List.of(Kind.FOLLOWS), kinds(notes(OF_RECORD, null, null)));
    }

    @Test
    void aSubjectTheKnowledgeBaseLacksIsTheSameOnlyAsItself() {
        List<Kind> disagree = List.of(Kind.DISAGREES, Kind.DISAGREES);
        String patient = "k:FirstPatient[The first patient] @id=first";
        assertEquals(disagree, kinds(notes(patient, "No", patient)));
        assertEquals(disagree, kinds(notes("candidate[The flock] disp=PENDING", "No", "candidate[The flock] disp=PROPOSE_NEW")));
        assertEquals(List.of(), notes(patient, "No", OF_RECORD));
        assertEquals(List.of(), notes("candidate[The flock] disp=PENDING", "No", "candidate[The herd] disp=PENDING"));
        assertEquals(List.of(), notes("candidate[The flock] disp=PENDING", "No", null));
    }
}
