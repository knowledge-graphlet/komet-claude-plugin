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

import network.ike.komet.claude.questionnaire.QuestionnaireText.Addition;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Choices;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Conjunction;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Disagreement;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Expansion;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Focused;
import network.ike.komet.claude.questionnaire.QuestionnaireText.FollowUp;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Followed;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Group;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Member;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Prerequisite;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Quantity;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Role;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Settled;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Standing;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.questionnaire.QuestionnaireText.StatementType;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Uniform;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Unsettled;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Unsafe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The text of a {@code questionnaire} block: the form it defines, the answers it contains, the
 * statements the answers state, and an answer written back into it. String work, with no store.
 */
class QuestionnaireTextTest {

    /** A form of each shape: a shared list, a group that fixes a field, an entry's own choices, and a number. */
    static final String FORM = """
            form: "Complications" source=nih-cde:ENNdnKTGt
              element: nih-cde:OuzUhJWlcv "COVID-19 Complication Occurrence Indicator"
                definition = "An indication of whether the patient experienced the complication."
                steward = "Project 5"
              element: nih-cde:F7tUoFbu6W
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              answers: occurrence element=nih-cde:OuzUhJWlcv
                choice: "Yes" code=LOINC:LA33-6
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "No" code=LOINC:LA32-8
                  result = [0,0] k:Presence[presence] @id=705057003
                choice: "Unknown" code=LOINC:LA4489-6
                  result = [0,1] k:Presence[presence] @id=705057003
                choice: "N/A or not reported"
              group: "Did the patient have any of these?" element=nih-cde:F7tUoFbu6W
                timing = [-5,0] k:Day[day] @id=258703001
                entry: "Bleeding" id=bleeding code=NCIt:C26791 answers=occurrence
                  topic = k:Bleeding[Bleeding] @id=131148009
                  answer = Yes
                entry: "Gastrointestinal hemorrhage" answers=occurrence
                  topic = k:GiHemorrhage[Gastrointestinal hemorrhage] @id=74474003
              entry: "How was the case classified?" id=classification element=nih-cde:QnDNUPpXA7
                topic = k:Covid19[COVID-19] @id=840539006
                choice: "Confirmed" code=NCIt:C178498
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "Not a case" code=NCIt:C178500
                  result = [0,0] k:Presence[presence] @id=705057003
                answer = "Not a case"
              entry: "Body weight" id=weight
                topic = k:BodyWeight[Body weight] @id=27113001
                unit = k:Kilogram[kg] @id=258683005
                answer = 72.5
            """;

    @Test
    void onlyItsOwnStyleIsTagged() {
        assertTrue(QuestionnaireText.isTagged("questionnaire id=complications"));
        assertTrue(QuestionnaireText.isTagged("questionnaire,id=complications"));
        assertFalse(QuestionnaireText.isTagged("anf type=performance"));
        assertFalse(QuestionnaireText.isTagged(null));
    }

    @Test
    void aFormIsReadWithItsGroupsEntriesAndAnswers() {
        Form form = QuestionnaireText.parse(FORM);

        assertEquals(List.of(), form.problems());
        assertEquals("Complications", form.title());
        assertEquals(Optional.of("nih-cde:ENNdnKTGt"), form.source());
        assertEquals(3, form.items().size(), "a group and two entries; the list of answers is no item");
        QuestionnaireText.Element occurrence = form.element("nih-cde:OuzUhJWlcv").orElseThrow();
        assertEquals("COVID-19 Complication Occurrence Indicator", occurrence.name());
        assertEquals(List.of(QuestionnaireText.ElementFact.DEFINITION, QuestionnaireText.ElementFact.STEWARD),
                List.copyOf(occurrence.facts().keySet()), "what the form says of the element, in the order written");
        assertEquals("Project 5", occurrence.facts().get(QuestionnaireText.ElementFact.STEWARD));
        assertEquals("", form.element("nih-cde:F7tUoFbu6W").orElseThrow().name(), "an element may be declared by its reference alone");
        assertEquals(Optional.empty(), form.element("nih-cde:QnDNUPpXA7"), "an element an entry names need not be declared");
        Group group = assertInstanceOf(Group.class, form.items().getFirst());
        assertEquals("Did the patient have any of these?", group.label());
        assertEquals(Optional.of("nih-cde:F7tUoFbu6W"), group.element());
        assertEquals(List.of("bleeding", "gastrointestinal-hemorrhage", "classification", "weight"),
                form.entries().stream().map(Entry::id).toList(), "an entry with no id= is named from its question");

        Entry bleeding = form.entry("bleeding").orElseThrow();
        assertEquals(Optional.of("Yes"), bleeding.answer());
        assertEquals(Optional.of("NCIt:C26791"), bleeding.code(), "the steward's code for what the question asks about");
        assertEquals(Optional.empty(), form.entry("weight").orElseThrow().code());
        assertEquals(StatementType.PERFORMANCE, bleeding.type(), "the type is performance unless a line says otherwise");
        Choices shared = assertInstanceOf(Choices.class, bleeding.answering());
        assertEquals(Optional.of("occurrence"), shared.list());
        assertEquals(Optional.of("nih-cde:OuzUhJWlcv"), shared.element(), "the list names the element its values are of");
        assertEquals(List.of("Yes", "No", "Unknown", "N/A or not reported"), shared.choices().stream().map(c -> c.label()).toList());
        assertEquals(Optional.of("LOINC:LA33-6"), shared.choices().getFirst().code());
        assertTrue(shared.choices().getLast().states().isEmpty(), "a choice with no field states nothing");
        assertEquals(List.of("subject_of_information", "timing", "topic"), bleeding.fields().stream().map(Field::word).toList(),
                "the form's fields, then the group's, then the entry's own");

        Entry classification = form.entry("classification").orElseThrow();
        assertEquals(Optional.of("nih-cde:QnDNUPpXA7"), classification.element());
        assertEquals(Optional.of("Not a case"), classification.answer(), "a quoted answer is read without its quotes");
        assertEquals(Optional.empty(), assertInstanceOf(Choices.class, classification.answering()).list());
        assertEquals(List.of("subject_of_information", "topic"), classification.fields().stream().map(Field::word).toList(),
                "an entry outside the group does not have the group's timing");

        Entry weight = form.entry("weight").orElseThrow();
        assertEquals(new Quantity("k:Kilogram[kg] @id=258683005"), weight.answering());
        assertEquals(Optional.of("72.5"), weight.answer());
    }

    @Test
    void anAnswerStatesAStatementOfTheFieldsAboveItAndItsChoice() {
        Form form = QuestionnaireText.parse(FORM);

        Stated bleeding = QuestionnaireText.stated(form, form.entry("bleeding").orElseThrow()).orElseThrow();
        assertEquals("anf type=performance", bleeding.info());
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-5,0] k:Day[day] @id=258703001
                topic:: k:Bleeding[Bleeding] @id=131148009
                result:: [1,1] k:Presence[presence] @id=705057003
                """, bleeding.body());
        assertEquals(List.of("[anf,type=performance]", "--"), bleeding.block().subList(0, 2));
        assertEquals("--", bleeding.block().getLast());

        assertTrue(QuestionnaireText.stated(form, form.entry("gastrointestinal-hemorrhage").orElseThrow()).isEmpty(),
                "an entry with no answer states nothing");

        Stated weight = QuestionnaireText.stated(form, form.entry("weight").orElseThrow()).orElseThrow();
        assertEquals(new Field("result", "[72.5,72.5] k:Kilogram[kg] @id=258683005"), weight.fields().getLast(),
                "a number is the result, as an interval of one value in the entry's unit");
    }

    @Test
    void aChoiceWithNoFieldsStatesNothing() {
        Form form = QuestionnaireText.parse(FORM.replace("answer = Yes", "answer = \"N/A or not reported\""));

        assertEquals(List.of(), form.problems());
        Entry bleeding = form.entry("bleeding").orElseThrow();
        assertEquals(Optional.of("N/A or not reported"), bleeding.answer(), "the answer stays in the text");
        assertTrue(QuestionnaireText.stated(form, bleeding).isEmpty(), "and no statement is written for it");
    }

    @Test
    void aLevelsFieldReplacesTheSameFieldAbove() {
        List<Field> above = List.of(new Field("subject_of_information", "the patient"), new Field("timing", "last five days"));
        List<Field> own = List.of(new Field("timing", "last day"), new Field("topic", "fever"));

        assertEquals(List.of(new Field("subject_of_information", "the patient"), new Field("timing", "last day"),
                new Field("topic", "fever")), QuestionnaireText.over(above, own));
    }

    @Test
    void aRequestTakesItsNumberAsTheRequestedResult() {
        Form form = QuestionnaireText.parse("""
                form: "Orders" type=request
                  entry: "Target weight" id=target
                    topic = k:BodyWeight[Body weight] @id=27113001
                    unit = k:Kilogram[kg] @id=258683005
                    answer = 70
                """);

        Stated stated = QuestionnaireText.stated(form, form.entry("target").orElseThrow()).orElseThrow();
        assertEquals("anf type=request", stated.info());
        assertEquals(new Field("requested_result", "[70,70] k:Kilogram[kg] @id=258683005"), stated.fields().getLast());
    }

    @Test
    void anAnswerIsWrittenChangedAndTakenAway() {
        Form form = QuestionnaireText.parse(FORM);

        // a first answer goes on a line of its own, directly beneath its entry
        String answered = QuestionnaireText.withAnswer(FORM, form.entry("gastrointestinal-hemorrhage").orElseThrow(), Optional.of("No"));
        assertTrue(answered.contains("""
                    entry: "Gastrointestinal hemorrhage" answers=occurrence
                      answer = No
                      topic = k:GiHemorrhage[Gastrointestinal hemorrhage] @id=74474003
                """), answered);
        Form again = QuestionnaireText.parse(answered);
        assertEquals(List.of(), again.problems());
        assertEquals(Optional.of("No"), again.entry("gastrointestinal-hemorrhage").orElseThrow().answer());
        assertEquals(Optional.of("Yes"), again.entry("bleeding").orElseThrow().answer(), "the other answers stand");

        // an answer of several words is quoted, and replaces the line it had
        String changed = QuestionnaireText.withAnswer(answered, again.entry("bleeding").orElseThrow(), Optional.of("N/A or not reported"));
        assertTrue(changed.contains("      answer = \"N/A or not reported\"\n"), changed);
        assertEquals(answered.lines().count(), changed.lines().count(), "the answer's line is replaced, not added to");

        // an answer taken away leaves the text as it was before the answer
        String cleared = QuestionnaireText.withAnswer(answered, again.entry("gastrointestinal-hemorrhage").orElseThrow(), Optional.empty());
        assertEquals(FORM, cleared);
        // taking away what is not there changes nothing
        assertEquals(FORM, QuestionnaireText.withAnswer(FORM, form.entry("gastrointestinal-hemorrhage").orElseThrow(), Optional.empty()));
    }

    @Test
    void whatCannotBeReadIsAProblemNamingItsLine() {
        Form twoRoots = QuestionnaireText.parse("entry: \"A question\"\nentry: \"Another\"\n");
        assertTrue(twoRoots.items().isEmpty());
        assertTrue(twoRoots.problems().getFirst().startsWith("a questionnaire is one form"), twoRoots.problems().toString());

        Form form = QuestionnaireText.parse("""
                form: "Problems" type=order
                  answers: yes-no
                    choice: "Yes"
                  entry: "Same name" id=same answers=yes-no
                    answer = Maybe
                  entry: "Same name" id=same answers=missing
                  entry: "No way to answer" id=none
                  entry: "A number" id=number
                    unit = k:Kilogram[kg] @id=258683005
                    answer = heavy
                  section: "Not a part"
                  element: "A name with no reference"
                  element: nih-cde:OuzUhJWlcv "Named"
                    owner = "Not a fact of an element"
                  element: nih-cde:OuzUhJWlcv "Named again"
                """);
        List<String> problems = form.problems();
        assertTrue(problems.contains("line 12: an element is named by its place in a registry, as element: nih-cde:OuzUhJWlcv \"its name\""),
                problems.toString());
        assertTrue(problems.contains("line 14: an element has its definition, steward and status, not owner"), problems.toString());
        assertTrue(problems.contains("line 15: the element nih-cde:OuzUhJWlcv is declared twice"), problems.toString());
        assertTrue(problems.contains("line 1: type=order is not performance or request"), problems.toString());
        assertTrue(problems.contains("line 5: the entry same is answered Maybe, which is not one of its choices"), problems.toString());
        assertTrue(problems.contains("line 6: two entries are named same; give one an id= of its own"), problems.toString());
        assertTrue(problems.contains("line 6: the entry same names the list missing, which the form does not declare"), problems.toString());
        assertTrue(problems.contains("line 7: the entry none has no choices and no unit, so it cannot be answered"), problems.toString());
        assertTrue(problems.contains("line 10: the entry number takes a number, and is answered heavy"), problems.toString());
        assertTrue(problems.contains("line 11: section: is not a part of a questionnaire"), problems.toString());
        assertEquals(10, problems.size(), problems.toString());
    }

    @Test
    void theStatementsAFormCanStateAreCheckedBeforeAnyoneAnswers() {
        assertEquals(List.of(), QuestionnaireText.statementProblems(QuestionnaireText.parse(FORM)),
                "every choice of the form states a statement the ANF grammar reads clean");

        Form form = QuestionnaireText.parse("""
                form: "A field the grammar does not know"
                  answers: yes-no
                    choice: "Yes"
                      outcome = [1,1] k:Presence[presence] @id=705057003
                  entry: "First" id=first answers=yes-no
                    topic = k:Bleeding[Bleeding] @id=131148009
                  entry: "Second" id=second answers=yes-no
                    topic = k:Covid19[COVID-19] @id=840539006
                """);
        List<String> problems = QuestionnaireText.statementProblems(form);
        assertEquals(1, problems.size(), "a fault of a shared list's choice is found once, not once an entry: " + problems);
        assertTrue(problems.getFirst().startsWith("the entry first, answered Yes: "), problems.toString());
        assertTrue(problems.getFirst().contains("outcome"), problems.toString());
    }

    // ── An entry that adds to another entry's statement ───────────────────────

    /** One test asked about in three questions: what it found, the device it was run with, and the place. */
    static final String ONE_TEST = """
            form: "SARS-CoV-2 test"
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              answers: detection
                choice: "Detected"
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "Not detected"
                  result = [0,0] k:Presence[presence] @id=705057003
                choice: "Not done"
              entry: "Rapid antigen test" id=rapid-antigen answers=detection
                topic = k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                method = k:Rapid[Rapid immunoassay technique] @id=708099001
              entry: "Which device was used?" id=device adds=rapid-antigen
                choice: "Card"
                  device = k:Card[BinaxNOW COVID-19 Ag Card] @id=9eae8bcb-085f-5f16-8f49-2cc123f3add1
                choice: "Home test"
                  device = k:HomeTest[BinaxNOW COVID-19 Ag Card Home Test] @id=1671d033-3ddd-5f2b-8f0c-74951ea4c437
                choice: "Not recorded"
              entry: "Where was it done?" id=place adds=rapid-antigen
                choice: "Clinic"
                  place_of_service = k:Clinic[Clinic] @id=257585005
                choice: "Pharmacy"
                  place_of_service = k:Pharmacy[Pharmacy] @id=264372000
            """;

    /** The form with answers given: each pair is an entry's name and its answer. */
    private static Form answered(String content, String... answers) {
        String text = content;
        for (int i = 0; i < answers.length; i += 2) {
            Form form = QuestionnaireText.parse(text);
            text = QuestionnaireText.withAnswer(text, form.entry(answers[i]).orElseThrow(), Optional.of(answers[i + 1]));
        }
        return QuestionnaireText.parse(text);
    }

    @Test
    void anEntryThatAddsStatesNoStatementAndItsFieldsAreInTheStatementItNames() {
        Form form = answered(ONE_TEST, "rapid-antigen", "Detected", "device", "Card", "place", "Pharmacy");

        assertEquals(List.of(), form.problems());
        assertEquals(List.of(), QuestionnaireText.statementProblems(form));
        Entry device = form.entry("device").orElseThrow();
        assertEquals(Optional.of("rapid-antigen"), device.adds());
        assertEquals(Optional.empty(), form.entry("rapid-antigen").orElseThrow().adds());
        assertEquals(List.of(), device.fields(), "an adding entry has no fields of its own, the form's included");
        assertTrue(QuestionnaireText.stated(form, device).isEmpty(), "it states no statement of its own");
        assertTrue(QuestionnaireText.stated(form, form.entry("place").orElseThrow()).isEmpty());

        Stated test = QuestionnaireText.stated(form, form.entry("rapid-antigen").orElseThrow()).orElseThrow();
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                topic:: k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                method:: k:Rapid[Rapid immunoassay technique] @id=708099001
                result:: [1,1] k:Presence[presence] @id=705057003
                device:: k:Card[BinaxNOW COVID-19 Ag Card] @id=9eae8bcb-085f-5f16-8f49-2cc123f3add1
                place_of_service:: k:Pharmacy[Pharmacy] @id=264372000
                """, test.body(), "the entry's own fields and its answer's, then each adding answer's in the order written");

        Addition added = QuestionnaireText.addition(form, device).orElseThrow();
        assertEquals(Standing.ADDED, added.standing());
        assertEquals("rapid-antigen", added.to().id());
        assertEquals(List.of(new Field("device", "k:Card[BinaxNOW COVID-19 Ag Card] @id=9eae8bcb-085f-5f16-8f49-2cc123f3add1")),
                added.fields());
        assertEquals(Optional.empty(), QuestionnaireText.addition(form, form.entry("rapid-antigen").orElseThrow()),
                "an entry that states its own statement adds to none");
    }

    @Test
    void anAddingEntryMayStandAboveTheEntryItNames() {
        String above = ONE_TEST.replace("""
                  entry: "Rapid antigen test" id=rapid-antigen answers=detection
                    topic = k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                    method = k:Rapid[Rapid immunoassay technique] @id=708099001
                """, "") + """
                  entry: "Rapid antigen test" id=rapid-antigen answers=detection
                    topic = k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                """;
        Form form = answered(above, "place", "Clinic", "rapid-antigen", "Not detected");

        assertEquals(List.of(), form.problems());
        assertEquals(List.of("device", "place", "rapid-antigen"), form.entries().stream().map(Entry::id).toList());
        Stated test = QuestionnaireText.stated(form, form.entry("rapid-antigen").orElseThrow()).orElseThrow();
        assertEquals(List.of("subject_of_information", "topic", "result", "place_of_service"), test.fields().stream().map(Field::word).toList());
    }

    @Test
    void whileTheNamedEntryStatesNoStatementAnAddingAnswerStatesNothing() {
        Form unanswered = answered(ONE_TEST, "device", "Card");
        Entry device = unanswered.entry("device").orElseThrow();
        assertEquals(Optional.of("Card"), device.answer(), "the answer stays in the block's text");
        assertTrue(QuestionnaireText.stated(unanswered, unanswered.entry("rapid-antigen").orElseThrow()).isEmpty());
        assertTrue(QuestionnaireText.stated(unanswered, device).isEmpty());
        assertEquals(Standing.NO_STATEMENT, QuestionnaireText.addition(unanswered, device).orElseThrow().standing());

        Form notDone = answered(ONE_TEST, "device", "Card", "rapid-antigen", "Not done");
        assertTrue(QuestionnaireText.stated(notDone, notDone.entry("rapid-antigen").orElseThrow()).isEmpty(),
                "the named entry's answer states nothing, so there is no statement to add to");
        assertEquals(Standing.NO_STATEMENT, QuestionnaireText.addition(notDone, notDone.entry("device").orElseThrow()).orElseThrow().standing());
        assertEquals(Optional.empty(), QuestionnaireText.addition(notDone, notDone.entry("place").orElseThrow()),
                "an adding entry that is not answered adds nothing and says nothing");
    }

    @Test
    void takingAnAddingAnswerAwayLeavesTheStatementWithoutItsFieldAndAChoiceWithNoFieldsAddsNothing() {
        Form both = answered(ONE_TEST, "rapid-antigen", "Detected", "device", "Home test", "place", "Clinic");
        String text = QuestionnaireText.withAnswer(ONE_TEST, QuestionnaireText.parse(ONE_TEST).entry("rapid-antigen").orElseThrow(),
                Optional.of("Detected"));
        Form onlyPlace = answered(text, "place", "Clinic");

        assertEquals(List.of("subject_of_information", "topic", "method", "result", "device", "place_of_service"),
                QuestionnaireText.stated(both, both.entry("rapid-antigen").orElseThrow()).orElseThrow().fields().stream().map(Field::word).toList());
        assertEquals(List.of("subject_of_information", "topic", "method", "result", "place_of_service"),
                QuestionnaireText.stated(onlyPlace, onlyPlace.entry("rapid-antigen").orElseThrow()).orElseThrow().fields().stream()
                        .map(Field::word).toList(), "with no answer for the device, the statement has no device");

        Form notRecorded = answered(text, "place", "Clinic", "device", "Not recorded");
        assertEquals(Standing.ADDS_NOTHING, QuestionnaireText.addition(notRecorded, notRecorded.entry("device").orElseThrow()).orElseThrow().standing());
        assertEquals(QuestionnaireText.stated(onlyPlace, onlyPlace.entry("rapid-antigen").orElseThrow()),
                QuestionnaireText.stated(notRecorded, notRecorded.entry("rapid-antigen").orElseThrow()),
                "a choice with no fields leaves the statement as it is without it");
    }

    @Test
    void twoAnswersThatWriteOneFieldDifferentlyDisagreeAndNeitherReplacesTheOther() {
        String twoPlaces = ONE_TEST + """
                  entry: "Was it done at a pharmacy?" id=at-pharmacy adds=rapid-antigen
                    choice: "Yes"
                      place_of_service = k:Pharmacy[Pharmacy] @id=264372000
                    choice: "No"
                  entry: "Was another method used?" id=other-method adds=rapid-antigen
                    choice: "Yes"
                      method = k:Culture[Viral culture] @id=117041005
                """;
        assertEquals(List.of(), QuestionnaireText.parse(twoPlaces).problems());

        // the place is asked twice and answered two ways
        Form form = answered(twoPlaces, "rapid-antigen", "Detected", "device", "Card", "place", "Clinic", "at-pharmacy", "Yes");
        Addition place = QuestionnaireText.addition(form, form.entry("place").orElseThrow()).orElseThrow();
        Addition atPharmacy = QuestionnaireText.addition(form, form.entry("at-pharmacy").orElseThrow()).orElseThrow();
        assertEquals(Standing.DISAGREES, place.standing());
        assertEquals(List.of(new Disagreement("place_of_service", "at-pharmacy")), place.disagreements());
        assertEquals(Standing.DISAGREES, atPharmacy.standing());
        assertEquals(List.of(new Disagreement("place_of_service", "place")), atPharmacy.disagreements());
        assertEquals(List.of("subject_of_information", "topic", "method", "result", "device"),
                QuestionnaireText.stated(form, form.entry("rapid-antigen").orElseThrow()).orElseThrow().fields().stream()
                        .map(Field::word).toList(), "neither place is in the statement; the device, which nothing disagrees with, is");

        // the same place twice is one field, and no disagreement
        Form agreed = answered(twoPlaces, "rapid-antigen", "Detected", "place", "Pharmacy", "at-pharmacy", "Yes");
        assertEquals(Standing.ADDED, QuestionnaireText.addition(agreed, agreed.entry("place").orElseThrow()).orElseThrow().standing());
        assertEquals(Standing.ADDED, QuestionnaireText.addition(agreed, agreed.entry("at-pharmacy").orElseThrow()).orElseThrow().standing());
        Stated once = QuestionnaireText.stated(agreed, agreed.entry("rapid-antigen").orElseThrow()).orElseThrow();
        assertEquals(1, once.fields().stream().filter(field -> field.word().equals("place_of_service")).count());

        // an adding answer never replaces a field the entry's own statement has
        Form method = answered(twoPlaces, "rapid-antigen", "Detected", "other-method", "Yes");
        Addition other = QuestionnaireText.addition(method, method.entry("other-method").orElseThrow()).orElseThrow();
        assertEquals(Standing.DISAGREES, other.standing());
        assertEquals(List.of(new Disagreement("method", "rapid-antigen")), other.disagreements());
        assertTrue(QuestionnaireText.stated(method, method.entry("rapid-antigen").orElseThrow()).orElseThrow().body()
                .contains("method:: k:Rapid[Rapid immunoassay technique] @id=708099001\n"), "the statement keeps its own method");

        // and a form is told so before anyone answers it
        assertEquals(List.of(
                "the entries place and at-pharmacy can both write the place of service of one statement, with different values:"
                        + " a field of a statement has one question that sets it",
                "the entries rapid-antigen and other-method can both write the method of one statement, with different values:"
                        + " a field of a statement has one question that sets it"),
                QuestionnaireText.statementProblems(QuestionnaireText.parse(twoPlaces)));
    }

    @Test
    void aChoiceOfAnAddingEntryIsCheckedInTheStatementItAddsTo() {
        Form form = QuestionnaireText.parse(ONE_TEST + """
                  entry: "How soon was it wanted?" id=urgency adds=rapid-antigen
                    choice: "At once"
                      priority = k:Stat[Stat] @id=49499008
                """);

        assertEquals(List.of(), form.problems());
        List<String> problems = QuestionnaireText.statementProblems(form);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().startsWith("the entry urgency, answered At once, in the statement of rapid-antigen: "),
                problems.toString());
        assertTrue(problems.getFirst().contains("priority:: belongs to a request, not a performance"), problems.toString());
    }

    @Test
    void whatAnAddingEntryCannotBeIsAProblemNamingItsLine() {
        Form form = QuestionnaireText.parse("""
                form: "Problems"
                  entry: "First" id=first
                    topic = k:Bleeding[Bleeding] @id=131148009
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                  entry: "Adds to nothing" id=nowhere adds=missing
                    choice: "Yes"
                  entry: "Adds to itself" id=itself adds=itself
                    choice: "Yes"
                  entry: "Adds" id=adds adds=first
                    choice: "Yes"
                  entry: "Adds to one that adds" id=chain adds=adds
                    choice: "Yes"
                  entry: "Has a field of its own" id=own adds=first
                    device = k:Card[BinaxNOW COVID-19 Ag Card] @id=9eae8bcb-085f-5f16-8f49-2cc123f3add1
                    choice: "Yes"
                  entry: "Takes a number" id=number adds=first
                    unit = k:Kilogram[kg] @id=258683005
                  entry: "Names no entry" id=blank adds=
                    topic = k:Covid19[COVID-19] @id=840539006
                    choice: "Yes"
                """);

        assertEquals(List.of(
                "line 14: the entry own adds to another entry's statement, so it has no fields of its own: device = belongs to one of its choices",
                "line 17: the entry number adds to another entry's statement, so it is answered by a choice, not by a number",
                "line 19: adds= names the entry whose statement the entry blank adds to, as adds=first",
                "line 6: the entry nowhere adds to the entry missing, which the form does not have",
                "line 8: the entry itself adds to its own statement; adds= names another entry of the form",
                "line 12: the entry chain adds to the entry adds, which itself adds to another entry's statement;"
                        + " name the entry whose statement it is"), form.problems());
        assertEquals(Optional.empty(), form.entry("blank").orElseThrow().adds(), "an entry that names none states its own statement");
        assertEquals(List.of(), form.entry("own").orElseThrow().fields());
    }

    // ── One answer, several statements ────────────────────────────────────────

    /** A form whose answers state more than one statement: how a case was classified, and what that rests on. */
    static final String SEVERAL = """
            form: "Case classification" source=nih-cde:RFMQ6dEbz
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              group: "Classification"
                timing = [-5,0] k:Day[day] @id=258703001
                entry: "How was the case classified?" id=classification
                  topic = k:Covid19[COVID-19] @id=840539006
                  method = k:Evaluation[Evaluation procedure] @id=386053000
                  choice: "Lab-confirmed case"
                    result = [1,1] k:Presence[presence] @id=705057003
                    statement: test
                      topic = k:Detection[Detection of SARS-CoV-2] @id=871562009
                      result = [1,1] k:Presence[presence] @id=705057003
                  choice: "Probable case"
                    statement: illness
                      topic = k:Covid19[COVID-19] @id=840539006
                      result = [0,1] k:Presence[presence] @id=705057003
                    statement: retest type=request
                      topic = k:Detection[Detection of SARS-CoV-2] @id=871562009
                      priority = k:Routine[Routine] @id=50811001
                  choice: "Not a case"
                    result = [0,0] k:Presence[presence] @id=705057003
            """;

    @Test
    void oneAnswerStatesItsEntrysOwnStatementAndEachFurtherStatementOfItsChoice() {
        Form form = answered(SEVERAL, "classification", "Lab-confirmed case");

        assertEquals(List.of(), form.problems());
        assertEquals(List.of(), QuestionnaireText.statementProblems(form));
        Entry classification = form.entry("classification").orElseThrow();
        List<Stated> statements = QuestionnaireText.statements(form, classification);
        assertEquals(List.of("", "test"), statements.stream().map(Stated::name).toList(),
                "the entry's own statement, then the further one, by its name");
        Stated own = statements.getFirst();
        assertTrue(own.own());
        assertEquals(Optional.of(own), QuestionnaireText.stated(form, classification), "the entry's own statement is the one it always stated");
        assertEquals(List.of("subject_of_information", "timing", "topic", "method", "result"),
                own.fields().stream().map(Field::word).toList());
        Stated test = statements.getLast();
        assertFalse(test.own());
        assertEquals(StatementType.PERFORMANCE, test.type(), "a further statement is of its entry's type unless it names one");
        assertEquals(List.of("subject_of_information", "timing", "topic", "result"), test.fields().stream().map(Field::word).toList(),
                "it has what every statement of the form and the group has, and not the entry's own method");
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-5,0] k:Day[day] @id=258703001
                topic:: k:Detection[Detection of SARS-CoV-2] @id=871562009
                result:: [1,1] k:Presence[presence] @id=705057003
                """, test.body());
        assertEquals(List.of(test), QuestionnaireText.further(classification));
    }

    @Test
    void aChoiceMayStateFurtherStatementsAloneEachOfItsOwnTypeAndAnotherChoiceMayStateOne() {
        Form probable = answered(SEVERAL, "classification", "Probable case");
        Entry classification = probable.entry("classification").orElseThrow();

        assertTrue(QuestionnaireText.stated(probable, classification).isEmpty(),
                "the choice writes no field of the entry's own statement, so that one is not stated");
        List<Stated> statements = QuestionnaireText.statements(probable, classification);
        assertEquals(List.of("illness", "retest"), statements.stream().map(Stated::name).toList());
        assertEquals(List.of(StatementType.PERFORMANCE, StatementType.REQUEST), statements.stream().map(Stated::type).toList());
        assertEquals("anf type=request", statements.getLast().info());
        assertEquals(List.of("subject_of_information", "timing", "topic", "priority"),
                statements.getLast().fields().stream().map(Field::word).toList());

        Form notACase = answered(SEVERAL, "classification", "Not a case");
        assertEquals(List.of(""), QuestionnaireText.statements(notACase, notACase.entry("classification").orElseThrow()).stream()
                .map(Stated::name).toList(), "a choice with no further statement states the entry's own alone");
        Form unanswered = QuestionnaireText.parse(SEVERAL);
        assertEquals(List.of(), QuestionnaireText.statements(unanswered, unanswered.entry("classification").orElseThrow()));
    }

    @Test
    void aFurtherStatementIsCheckedBeforeAnyoneAnswersAndNamedInItsFinding() {
        Form form = QuestionnaireText.parse("""
                form: "Findings"
                  entry: "How was the case classified?" id=classification
                    topic = k:Covid19[COVID-19] @id=840539006
                    choice: "Probable case"
                      result = [0,1] k:Presence[presence] @id=705057003
                      statement: retest
                        topic = k:Detection[Detection of SARS-CoV-2] @id=871562009
                        priority = k:Routine[Routine] @id=50811001
                      statement: untold
                        result = [1,1] k:Presence[presence] @id=705057003
                """);

        assertEquals(List.of(), form.problems());
        assertEquals(List.of(
                "the entry classification, answered Probable case, statement retest: priority:: belongs to a request, not a performance",
                "the entry classification, answered Probable case, statement untold: it names no topic, so it is not stated"),
                QuestionnaireText.statementProblems(form));
        Form answered = answered("""
                form: "Findings"
                  entry: "How was the case classified?" id=classification
                    topic = k:Covid19[COVID-19] @id=840539006
                    choice: "Probable case"
                      statement: untold
                        result = [1,1] k:Presence[presence] @id=705057003
                """, "classification", "Probable case");
        assertEquals(List.of(), QuestionnaireText.statements(answered, answered.entry("classification").orElseThrow()),
                "a further statement that names no topic is not stated");
    }

    @Test
    void whatAFurtherStatementCannotBeIsAProblemNamingItsLine() {
        Form form = QuestionnaireText.parse("""
                form: "Problems"
                  statement: beneath-the-form
                    topic = k:Covid19[COVID-19] @id=840539006
                  entry: "First" id=first
                    topic = k:Bleeding[Bleeding] @id=131148009
                    statement: beneath-the-entry
                      topic = k:Covid19[COVID-19] @id=840539006
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                      statement: "has a space"
                        topic = k:Covid19[COVID-19] @id=840539006
                      statement: twice
                        topic = k:Covid19[COVID-19] @id=840539006
                      statement: twice
                        topic = k:Covid19[COVID-19] @id=840539006
                      statement: empty
                      statement: nested
                        topic = k:Covid19[COVID-19] @id=840539006
                        choice: "No"
                      statement: mistyped type=narrative
                        topic = k:Covid19[COVID-19] @id=840539006
                  entry: "Adds" id=adds adds=first
                    choice: "Yes"
                      statement: of-its-own
                        topic = k:Covid19[COVID-19] @id=840539006
                """);

        assertEquals(List.of(
                "line 2: statement: does not stand directly beneath the form",
                "line 6: an entry contains choices, not statement:",
                "line 10: a further statement has a name of letters, digits and hyphens, as statement: test",
                "line 14: two statements of one choice are named twice; give one a name of its own",
                "line 16: the statement empty states no field; a statement names at least its topic",
                "line 19: a statement contains the fields it states, not choice:",
                "line 20: type=narrative is not performance or request",
                "line 24: the entry adds adds to another entry's statement, so its choices state no statement of their own:"
                        + " statement: of-its-own belongs to a choice of an entry that states one"), form.problems());
        Entry first = form.entry("first").orElseThrow();
        assertEquals(List.of("twice", "nested", "mistyped"), assertInstanceOf(Choices.class, first.answering()).choices().getFirst()
                .further().stream().map(QuestionnaireText.Further::name).toList(), "what could be read is kept");
    }

    @Test
    void aPlaceOfServiceWrittenWithItsEarlierWordIsReadAsThePlaceOfService() {
        Form form = answered("""
                form: "Earlier word"
                  entry: "Rapid antigen test" id=rapid-antigen
                    topic = k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                    choice: "Detected"
                      result = [1,1] k:Presence[presence] @id=705057003
                      location = k:Clinic[Clinic] @id=257585005
                  entry: "Where was it done?" id=place adds=rapid-antigen
                    choice: "Pharmacy"
                      place_of_service = k:Pharmacy[Pharmacy] @id=264372000
                """, "rapid-antigen", "Detected", "place", "Pharmacy");

        assertEquals(List.of("topic", "result", "place_of_service"), QuestionnaireText.stated(form, form.entry("rapid-antigen")
                .orElseThrow()).orElseThrow().fields().stream().map(Field::word).toList(), "the field is written under its one word");
        Addition place = QuestionnaireText.addition(form, form.entry("place").orElseThrow()).orElseThrow();
        assertEquals(Standing.DISAGREES, place.standing(), "so the two writings are known to set one field");
        assertEquals(List.of(new Disagreement("place_of_service", "rapid-antigen")), place.disagreements());
    }

    // ── A question about a Complex Concept ────────────────────────────────────

    private static final String SITTING_SYSTOLIC = "k:SittingSystolic[Sitting systolic blood pressure] @id=sitting-systolic";
    private static final String NVD = "k:Nvd[Nausea, vomiting or diarrhea] @id=nvd";
    private static final String PRESENT = "[1,1] k:Presence[presence] @id=705057003";
    private static final String ABSENT = "[0,0] k:Presence[presence] @id=705057003";

    /** A form that asks about two Complex Concepts: one answered by a number, one by a choice, with a question that adds a place. */
    static final String COMPLEX = """
            form: "Vital signs and symptoms"
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              timing = [-1,0] k:Day[day] @id=258703001
              entry: "Sitting systolic blood pressure" id=pressure
                topic = k:SittingSystolic[Sitting systolic blood pressure] @id=sitting-systolic
                method = k:Auscultation[Auscultation] @id=37931006
                unit = k:MmHg[mmHg] @id=259018001
              entry: "Nausea, vomiting or diarrhea?" id=nvd
                topic = k:Nvd[Nausea, vomiting or diarrhea] @id=nvd
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "No"
                  result = [0,0] k:Presence[presence] @id=705057003
                choice: "Not asked"
                choice: "Only nausea"
                  topic = k:Nausea[Nausea] @id=422587007
                  result = [1,1] k:Presence[presence] @id=705057003
              entry: "Where was the person asked?" id=place adds=nvd
                choice: "Clinic"
                  place_of_service = k:Clinic[Clinic] @id=257585005
            """;

    /** What a knowledge base would specify for the two Complex Concepts of {@link #COMPLEX}. */
    private static Function<String, Optional<Expansion>> specified(Conjunction conjunction, Unsafe unsafe) {
        Map<String, Expansion> specifications = Map.of(
                SITTING_SYSTOLIC, new Focused("k:Systolic[Systolic blood pressure] @id=271649006", List.of(
                        new Prerequisite("sitting", "k:Sitting[Sitting position] @id=33586001", Optional.of(PRESENT)),
                        new Prerequisite("seated", "k:Seated[Seated duration] @id=seated-duration",
                                Optional.of("[5,inf) k:Minute[minute] @id=258701004")))),
                NVD, new Uniform(conjunction, List.of(new Member("nausea", "k:Nausea[Nausea] @id=422587007"),
                        new Member("vomiting", "k:Vomiting[Vomiting] @id=422400008"),
                        new Member("diarrhea", "k:Diarrhea[Diarrhea] @id=62315008")), unsafe));
        return topic -> Optional.ofNullable(specifications.get(topic));
    }

    @Test
    void aNumberAboutAFocusedComplexConceptIsTheFocusAndEachPrerequisiteWithItsFixedValue() {
        Form plain = answered(COMPLEX, "pressure", "120");
        Form form = plain.expanded(specified(Conjunction.OR, Unsafe.REFUSE));

        assertEquals(List.of(), form.problems());
        assertEquals(List.of(), QuestionnaireText.statementProblems(form));
        Entry pressure = form.entry("pressure").orElseThrow();
        assertInstanceOf(Focused.class, pressure.expansion().orElseThrow());
        List<Stated> statements = QuestionnaireText.statements(form, pressure);
        assertEquals(List.of("", "sitting", "seated"), statements.stream().map(Stated::name).toList());
        assertEquals(List.of(Role.FOCUS, Role.PREREQUISITE, Role.PREREQUISITE), statements.stream().map(Stated::role).toList());

        // the number is the result of the focus, with every field of the asking; the Complex Concept is no statement's topic
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-1,0] k:Day[day] @id=258703001
                topic:: k:Systolic[Systolic blood pressure] @id=271649006
                method:: k:Auscultation[Auscultation] @id=37931006
                result:: [120,120] k:MmHg[mmHg] @id=259018001
                """, statements.get(0).body());
        assertEquals(Optional.of(statements.get(0)), QuestionnaireText.stated(form, pressure));
        // a prerequisite has its fixed value, over what every statement of the form has, and not the method of the pressure
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-1,0] k:Day[day] @id=258703001
                topic:: k:Sitting[Sitting position] @id=33586001
                result:: [1,1] k:Presence[presence] @id=705057003
                """, statements.get(1).body());
        assertTrue(statements.get(2).body().contains("result:: [5,inf) k:Minute[minute] @id=258701004\n"), statements.get(2).body());
        assertEquals(List.of(statements.get(1), statements.get(2)), QuestionnaireText.expanded(form, pressure));
        assertEquals(Optional.empty(), QuestionnaireText.withheld(form, pressure));
        assertEquals("precondition", Role.PREREQUISITE.word());

        // read with no knowledge base, the same answer is one statement about the Complex Concept, as the text says
        List<Stated> unexpanded = QuestionnaireText.statements(plain, plain.entry("pressure").orElseThrow());
        assertEquals(1, unexpanded.size());
        assertEquals(Role.OWN, unexpanded.getFirst().role());
        assertTrue(unexpanded.getFirst().body().contains("topic:: " + SITTING_SYSTOLIC + "\n"));

        Form unanswered = QuestionnaireText.parse(COMPLEX).expanded(specified(Conjunction.OR, Unsafe.REFUSE));
        assertEquals(List.of(), QuestionnaireText.statements(unanswered, unanswered.entry("pressure").orElseThrow()),
                "nothing is stated of a prerequisite until the focus has its answer");
    }

    @Test
    void anAnswerAboutAUniformComplexConceptIsStatedOfEachMember() {
        Form form = answered(COMPLEX, "nvd", "No", "place", "Clinic").expanded(specified(Conjunction.OR, Unsafe.REFUSE));

        assertEquals(List.of(), QuestionnaireText.statementProblems(form));
        Entry nvd = form.entry("nvd").orElseThrow();
        List<Stated> statements = QuestionnaireText.statements(form, nvd);
        assertEquals(List.of("nausea", "vomiting", "diarrhea"), statements.stream().map(Stated::name).toList());
        assertEquals(List.of(Role.MEMBER, Role.MEMBER, Role.MEMBER), statements.stream().map(Stated::role).toList());
        assertTrue(QuestionnaireText.stated(form, nvd).isEmpty(), "the Complex Concept is no statement's topic");
        // each member has the answer's value and every field of the asking, the place another question added among them
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-1,0] k:Day[day] @id=258703001
                topic:: k:Vomiting[Vomiting] @id=422400008
                result:: [0,0] k:Presence[presence] @id=705057003
                place_of_service:: k:Clinic[Clinic] @id=257585005
                """, statements.get(1).body());
        assertEquals(Standing.ADDED, QuestionnaireText.addition(form, form.entry("place").orElseThrow()).orElseThrow().standing());
        assertEquals(Optional.empty(), QuestionnaireText.withheld(form, nvd));

        // joined by AND, any value is stated of each member
        Form all = answered(COMPLEX, "nvd", "Yes").expanded(specified(Conjunction.AND, Unsafe.REFUSE));
        List<Stated> present = QuestionnaireText.statements(all, all.entry("nvd").orElseThrow());
        assertEquals(3, present.size());
        assertTrue(present.stream().allMatch(each -> each.body().contains("result:: " + PRESENT + "\n")));

        // an answer with no value states nothing, and is not withheld
        Form notAsked = answered(COMPLEX, "nvd", "Not asked").expanded(specified(Conjunction.OR, Unsafe.REFUSE));
        assertEquals(List.of(), QuestionnaireText.statements(notAsked, notAsked.entry("nvd").orElseThrow()));
        assertEquals(Optional.empty(), QuestionnaireText.withheld(notAsked, notAsked.entry("nvd").orElseThrow()));

        // a choice that names another topic is about that, and is not expanded
        Form nausea = answered(COMPLEX, "nvd", "Only nausea").expanded(specified(Conjunction.OR, Unsafe.REFUSE));
        List<Stated> only = QuestionnaireText.statements(nausea, nausea.entry("nvd").orElseThrow());
        assertEquals(List.of(Role.OWN), only.stream().map(Stated::role).toList());
        assertTrue(only.getFirst().body().contains("topic:: k:Nausea[Nausea] @id=422587007\n"));
    }

    private static final String UNKNOWN = "[0,1] k:Presence[presence] @id=705057003";

    @Test
    void anAnswerThatDoesNotSayWhichMemberStatesTheWholeAndEachMemberAsNotDetermined() {
        // joined by OR, Yes says at least one of the three and not which
        String yes = QuestionnaireText.withAnswer(COMPLEX, QuestionnaireText.parse(COMPLEX).entry("nvd").orElseThrow(), Optional.of("Yes"));
        Form asked = QuestionnaireText.parse(yes).expanded(specified(Conjunction.OR, Unsafe.REFUSE));
        Entry nvd = asked.entry("nvd").orElseThrow();
        List<Stated> statements = QuestionnaireText.statements(asked, nvd);
        assertEquals(List.of("", "nausea", "vomiting", "diarrhea"), statements.stream().map(Stated::name).toList());
        assertEquals(List.of(Role.WHOLE, Role.MEMBER, Role.MEMBER, Role.MEMBER), statements.stream().map(Stated::role).toList());
        // what is known: the Complex Concept itself has the value
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-1,0] k:Day[day] @id=258703001
                topic:: k:Nvd[Nausea, vomiting or diarrhea] @id=nvd
                result:: [1,1] k:Presence[presence] @id=705057003
                """, statements.get(0).body());
        // what is explicitly unknown: each member, stated as not determined with every other field of the answer
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-1,0] k:Day[day] @id=258703001
                topic:: k:Nausea[Nausea] @id=422587007
                result:: [0,1] k:Presence[presence] @id=705057003
                """, statements.get(1).body());
        assertTrue(statements.subList(1, 4).stream().allMatch(each -> each.body().contains("result:: " + UNKNOWN + "\n")));
        assertEquals(Optional.empty(), QuestionnaireText.withheld(asked, nvd), "nothing is withheld: each member is stated");
        assertEquals(List.of(), QuestionnaireText.statementProblems(asked));
        // a follow-up question for each member, asked by the name of its topic
        assertEquals(List.of(new FollowUp("nausea", "Nausea", Optional.empty()), new FollowUp("vomiting", "Vomiting", Optional.empty()),
                new FollowUp("diarrhea", "Diarrhea", Optional.empty())), QuestionnaireText.followUps(asked, nvd));
        // the specification does not accept the answer as it stands, so the form marks it
        String says = "This answer says that at least one of Nausea, Vomiting or Diarrhea has this value, and not which one."
                + " Each is stated as not determined until its question here is answered.";
        assertEquals(Optional.of(new Unsettled(says, true)), QuestionnaireText.unsettled(asked, nvd));

        // a specification that keeps the whole, or flags each member, states the same and is not marked
        for (Unsafe policy : List.of(Unsafe.RETAIN, Unsafe.FLAG)) {
            Form other = QuestionnaireText.parse(yes).expanded(specified(Conjunction.OR, policy));
            Entry same = other.entry("nvd").orElseThrow();
            assertEquals(statements, QuestionnaireText.statements(other, same), policy.name());
            assertEquals(Optional.of(new Unsettled(says, false)), QuestionnaireText.unsettled(other, same), policy.name());
        }

        // a follow-up answered Yes makes that same statement known, and the others stay not determined
        String nauseaYes = QuestionnaireText.withFollowUp(yes, nvd, "nausea", Optional.of(Settled.YES));
        assertTrue(nauseaYes.contains("    answer = Yes\n    follow_up = nausea Yes\n"), nauseaYes);
        Form one = QuestionnaireText.parse(nauseaYes).expanded(specified(Conjunction.OR, Unsafe.REFUSE));
        assertEquals(List.of(), one.problems());
        Entry followed = one.entry("nvd").orElseThrow();
        List<Stated> known = QuestionnaireText.statements(one, followed);
        assertEquals(List.of("", "nausea", "vomiting", "diarrhea"), known.stream().map(Stated::name).toList());
        assertEquals(statements.get(1).body().replace(UNKNOWN, PRESENT), known.get(1).body(), "the same statement, now known");
        assertEquals(statements.subList(2, 4), known.subList(2, 4));
        assertEquals(List.of(Optional.of(Settled.YES), Optional.empty(), Optional.empty()),
                QuestionnaireText.followUps(one, followed).stream().map(FollowUp::answer).toList());
        assertEquals(Optional.empty(), QuestionnaireText.unsettled(one, followed), "a member is known to have the value");

        // Clear on the follow-up leaves its statement not determined again
        assertEquals(yes, QuestionnaireText.withFollowUp(nauseaYes, followed, "nausea", Optional.empty()));

        // every member answered No: the follow-up answers and the answer disagree
        String text = yes;
        for (String member : List.of("nausea", "vomiting", "diarrhea")) {
            text = QuestionnaireText.withFollowUp(text, QuestionnaireText.parse(text).entry("nvd").orElseThrow(), member, Optional.of(Settled.NO));
        }
        assertTrue(text.contains("    answer = Yes\n    follow_up = nausea No\n    follow_up = vomiting No\n    follow_up = diarrhea No\n"), text);
        Form none = QuestionnaireText.parse(text).expanded(specified(Conjunction.OR, Unsafe.RETAIN));
        Entry denied = none.entry("nvd").orElseThrow();
        assertTrue(QuestionnaireText.statements(none, denied).subList(1, 4).stream().allMatch(each -> each.body().contains("result:: " + ABSENT + "\n")));
        assertEquals(Optional.of(new Unsettled("Each of Nausea, Vomiting and Diarrhea is answered No, and this answer says that at"
                + " least one of them has this value.", true)), QuestionnaireText.unsettled(none, denied));

        // a follow-up belongs to the answer that raised it: another answer, or none, takes the follow-up answers away
        String changed = QuestionnaireText.withAnswer(text, denied, Optional.of("No"));
        assertFalse(changed.contains("follow_up"), changed);
        assertTrue(changed.contains("    answer = No\n"), changed);
        assertEquals(COMPLEX, QuestionnaireText.withAnswer(text, denied, Optional.empty()));
        // the same answer again changes nothing
        assertEquals(text, QuestionnaireText.withAnswer(text, denied, Optional.of("Yes")));
    }

    /** A form whose answer of Yes states what is known of a syndrome, and what its definition leaves to be found out. */
    static final String SYNDROME = """
            form: "Complications"
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              entry: "Multisystem inflammatory syndrome in children" id=mis-c
                topic = k:MisC[Pediatric multisystem inflammatory syndrome] @id=895448002
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                  statement: fever
                    topic = k:Fever[Fever] @id=386661006
                    result = [1,1] k:Presence[presence] @id=705057003
                  statement: crp asks="Was C-reactive protein raised?"
                    topic = k:ElevatedCrp[Elevated C-reactive protein] @id=119971000119104
                    result = [0,1] k:Presence[presence] @id=705057003
                  statement: infection
                    topic = k:Covid19[COVID-19] @id=840539006
                    result = [0,1] k:Presence[presence] @id=705057003
                choice: "No"
                  result = [0,0] k:Presence[presence] @id=705057003
                choice: "Unknown"
                  result = [0,1] k:Presence[presence] @id=705057003
            """;

    @Test
    void aStatementAnAnswerLeavesNotDeterminedIsAFollowUpQuestionWhoseAnswerMakesItKnown() {
        String yes = QuestionnaireText.withAnswer(SYNDROME, QuestionnaireText.parse(SYNDROME).entry("mis-c").orElseThrow(), Optional.of("Yes"));
        Form asked = QuestionnaireText.parse(yes);
        assertEquals(List.of(), asked.problems());
        assertEquals(List.of(), QuestionnaireText.statementProblems(asked));
        Entry entry = asked.entry("mis-c").orElseThrow();
        // known: the syndrome and the fever. Explicitly unknown: the marker and the infection, each a follow-up
        // question in the order written, in its own words or else by the name of its topic
        List<Stated> statements = QuestionnaireText.statements(asked, entry);
        assertEquals(List.of("", "fever", "crp", "infection"), statements.stream().map(Stated::name).toList());
        assertEquals(List.of(PRESENT, PRESENT, UNKNOWN, UNKNOWN), statements.stream()
                .map(each -> each.fields().stream().filter(field -> field.word().equals("result")).findFirst().orElseThrow().value()).toList());
        assertEquals(List.of(new FollowUp("crp", "Was C-reactive protein raised?", Optional.empty()),
                new FollowUp("infection", "COVID-19", Optional.empty())), QuestionnaireText.followUps(asked, entry));
        assertEquals(Optional.empty(), QuestionnaireText.unsettled(asked, entry), "said only of a Complex Concept's members");

        // the entry's own statement is never a follow-up: the entry is the question about it
        Form unknown = answered(SYNDROME, "mis-c", "Unknown");
        assertEquals(1, QuestionnaireText.statements(unknown, unknown.entry("mis-c").orElseThrow()).size());
        assertEquals(List.of(), QuestionnaireText.followUps(unknown, unknown.entry("mis-c").orElseThrow()));
        // No states the syndrome absent, and leaves nothing to ask
        Form no = answered(SYNDROME, "mis-c", "No");
        assertEquals(1, QuestionnaireText.statements(no, no.entry("mis-c").orElseThrow()).size());
        assertEquals(List.of(), QuestionnaireText.followUps(no, no.entry("mis-c").orElseThrow()));

        // an answer to a follow-up is a line of the entry, and makes that same statement known
        String crp = QuestionnaireText.withFollowUp(yes, entry, "crp", Optional.of(Settled.YES));
        assertTrue(crp.contains("    answer = Yes\n    follow_up = crp Yes\n    topic ="), crp);
        Form settled = QuestionnaireText.parse(crp);
        assertEquals(List.of(), settled.problems());
        Entry known = settled.entry("mis-c").orElseThrow();
        assertEquals(List.of(new Followed("crp", Settled.YES, 5)), known.followed());
        assertEquals(Optional.of(Settled.YES), known.settled("crp"));
        List<Stated> now = QuestionnaireText.statements(settled, known);
        assertEquals(statements.get(2).body().replace(UNKNOWN, PRESENT), now.get(2).body());
        assertEquals(statements.get(3), now.get(3), "the other stays not determined");
        assertEquals(List.of(Optional.of(Settled.YES), Optional.empty()),
                QuestionnaireText.followUps(settled, known).stream().map(FollowUp::answer).toList());

        // a second answer goes beneath the first; an answer that changes is rewritten where it is
        String both = QuestionnaireText.withFollowUp(crp, known, "infection", Optional.of(Settled.NO));
        assertTrue(both.contains("    answer = Yes\n    follow_up = crp Yes\n    follow_up = infection No\n"), both);
        Entry two = QuestionnaireText.parse(both).entry("mis-c").orElseThrow();
        assertTrue(QuestionnaireText.statements(QuestionnaireText.parse(both), two).get(3).body().contains("result:: " + ABSENT + "\n"));
        String turned = QuestionnaireText.withFollowUp(both, two, "crp", Optional.of(Settled.NO));
        assertTrue(turned.contains("    answer = Yes\n    follow_up = crp No\n    follow_up = infection No\n"), turned);
        // an answer about a statement that is known as written changes nothing of it
        Form fever = QuestionnaireText.parse(both.replace("follow_up = infection No", "follow_up = fever No"));
        assertEquals(List.of(), fever.problems());
        assertTrue(QuestionnaireText.statements(fever, fever.entry("mis-c").orElseThrow()).get(1).body().contains("result:: " + PRESENT + "\n"));

        // what the grammar finds wrong with a follow-up answer
        assertEquals(List.of("line 6: the follow-up question about crp is answered twice; keep one answer"),
                QuestionnaireText.parse(both.replace("follow_up = infection No", "follow_up = crp No")).problems());
        assertEquals(List.of("line 5: a follow-up answer names the statement it settles, then Yes or No, as follow_up = test Yes"),
                QuestionnaireText.parse(crp.replace("follow_up = crp Yes", "follow_up = crp Maybe")).problems());
        assertEquals(List.of("line 4: a follow-up answer belongs to an answered entry that states statements of its own, and the"
                + " entry mis-c is not one"), QuestionnaireText.parse(crp.replace("    answer = Yes\n", "")).problems());
    }

    @Test
    void aFurtherStatementWithTheNameOfAStatementItsComplexConceptStatesIsAProblem() {
        Form form = QuestionnaireText.parse(COMPLEX.replace("""
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                """, """
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                      statement: nausea
                        topic = k:Appetite[Appetite] @id=33911006
                        result = [1,1] k:Presence[presence] @id=705057003
                """)).expanded(specified(Conjunction.OR, Unsafe.REFUSE));

        assertEquals(List.of("line 14: the statement nausea has the name of a statement the Complex Concept of the entry nvd states;"
                + " give it a name of its own"), QuestionnaireText.statementProblems(form));
    }
}
