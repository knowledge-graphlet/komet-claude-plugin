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

import network.ike.komet.claude.questionnaire.QuestionnaireText.Choices;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Group;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Quantity;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.questionnaire.QuestionnaireText.StatementType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The text of a {@code questionnaire} block: the form it defines, the answers it holds, the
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

        Stated bleeding = QuestionnaireText.stated(form.entry("bleeding").orElseThrow()).orElseThrow();
        assertEquals("anf type=performance", bleeding.info());
        assertEquals("""
                subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004
                timing:: [-5,0] k:Day[day] @id=258703001
                topic:: k:Bleeding[Bleeding] @id=131148009
                result:: [1,1] k:Presence[presence] @id=705057003
                """, bleeding.body());
        assertEquals(List.of("[anf,type=performance]", "--"), bleeding.block().subList(0, 2));
        assertEquals("--", bleeding.block().getLast());

        assertTrue(QuestionnaireText.stated(form.entry("gastrointestinal-hemorrhage").orElseThrow()).isEmpty(),
                "an entry with no answer states nothing");

        Stated weight = QuestionnaireText.stated(form.entry("weight").orElseThrow()).orElseThrow();
        assertEquals(new Field("result", "[72.5,72.5] k:Kilogram[kg] @id=258683005"), weight.fields().getLast(),
                "a number is the result, as an interval of one value in the entry's unit");
    }

    @Test
    void aChoiceWithNoFieldsStatesNothing() {
        Form form = QuestionnaireText.parse(FORM.replace("answer = Yes", "answer = \"N/A or not reported\""));

        assertEquals(List.of(), form.problems());
        Entry bleeding = form.entry("bleeding").orElseThrow();
        assertEquals(Optional.of("N/A or not reported"), bleeding.answer(), "the answer stays in the text");
        assertTrue(QuestionnaireText.stated(bleeding).isEmpty(), "and no statement is written for it");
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

        Stated stated = QuestionnaireText.stated(form.entry("target").orElseThrow()).orElseThrow();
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
        assertTrue(problems.contains("line 14: an element holds its definition, steward and status, not owner"), problems.toString());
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
}
