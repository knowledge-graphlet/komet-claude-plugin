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

import network.ike.komet.claude.questionnaire.QuestionnaireAnswers.Answers;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers.Given;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers.Merged;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers.Settling;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Settled;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The text of a {@code questionnaire-answers} block: the questionnaire it names by its document's
 * public id, the answers it keeps, and those answers read against the questionnaire as it now is.
 * String work, with no store.
 */
class QuestionnaireAnswersTest {

    private static final UUID DOCUMENT = UUID.fromString("6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10");

    /** A questionnaire with follow-up questions, indented by four spaces, with an answer of its own. */
    private static final String SYNDROME = """
            form: "Syndromes"
                subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
                entry: "Multisystem inflammatory syndrome in children?" id=mis-c
                    topic = k:MisC[MIS-C] @id=895448002
                    choice: "Yes"
                        result = [1,1] k:Presence[presence] @id=705057003
                        statement: crp asks="Was C-reactive protein raised?"
                            topic = k:Crp[C-reactive protein raised] @id=crp
                            result = [0,1] k:Presence[presence] @id=705057003
                        statement: infection asks="Was a SARS-CoV-2 infection found?"
                            topic = k:Infection[SARS-CoV-2 infection] @id=infection
                            result = [0,1] k:Presence[presence] @id=705057003
                    choice: "No"
                        result = [0,0] k:Presence[presence] @id=705057003
                    answer = No
                entry: "Fever?" id=fever
                    topic = k:Fever[Fever] @id=386661006
                    choice: "Yes"
                        result = [1,1] k:Presence[presence] @id=705057003
                    choice: "No"
                        result = [0,0] k:Presence[presence] @id=705057003
            """;

    @Test
    void onlyItsOwnStyleIsTagged() {
        assertTrue(QuestionnaireAnswers.isTagged("questionnaire-answers id=first-patient"));
        assertTrue(QuestionnaireAnswers.isTagged("questionnaire-answers,id=first-patient"));
        assertFalse(QuestionnaireAnswers.isTagged("questionnaire id=complications"), "a questionnaire is not a set of answers");
        assertFalse(QuestionnaireText.isTagged("questionnaire-answers id=first-patient"), "and a set of answers is no questionnaire");
        assertFalse(QuestionnaireAnswers.isTagged(null));
    }

    @Test
    void aSetNamesItsQuestionnaireByTheDocumentsPublicIdAndTheBlocksId() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications
                  subject_of_record = k:FirstPatient[The first patient] @id=first
                  entry: bleeding
                    answer = Yes
                  entry: classification
                    answer = "Not a case"
                  entry: mis-c
                    answer = Yes
                    follow_up = crp Yes
                    follow_up = infection No
                """);

        assertEquals(List.of(), answers.problems());
        assertEquals("Complications", answers.title());
        assertEquals(Optional.of(DOCUMENT), answers.document());
        assertEquals("complications", answers.block());
        assertEquals(List.of(new Field("subject_of_record", "k:FirstPatient[The first patient] @id=first")), answers.fields());
        assertEquals(List.of(new Given("bleeding", Optional.of("Yes"), List.of()),
                new Given("classification", Optional.of("Not a case"), List.of()),
                new Given("mis-c", Optional.of("Yes"),
                        List.of(new Settling("crp", Settled.YES), new Settling("infection", Settled.NO)))), answers.given());
        assertTrue(answers.any());
        assertEquals(Optional.of("Yes"), answers.of("bleeding").flatMap(Given::answer));
        assertEquals(Optional.empty(), answers.of("shock"));
    }

    @Test
    void theDocumentMayBeNamedAsAnIncludeNamesItOrLeftOutForTheSetsOwnDocument() {
        Answers asAnInclude = QuestionnaireAnswers.parse(
                "questionnaire: \"Complications\" document=k:uuid=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications\n");
        assertEquals(List.of(), asAnInclude.problems());
        assertEquals(Optional.of(DOCUMENT), asAnInclude.document());

        Answers sameDocument = QuestionnaireAnswers.parse("questionnaire: \"Complications\" block=complications\n");
        assertEquals(List.of(), sameDocument.problems());
        assertEquals(Optional.empty(), sameDocument.document(), "no document named: the questionnaire is in the set's own document");
        assertFalse(sameDocument.any());
    }

    @Test
    void whatASetCannotSayIsListedWithItsLine() {
        assertEquals(List.of("line 1: document= names the questionnaire's document by its public id, a UUID, and the-first is not one"),
                QuestionnaireAnswers.parse("questionnaire: \"Complications\" document=the-first block=complications\n").problems());
        assertEquals(List.of("line 1: block= names the questionnaire's block by its id, as block=complications"),
                QuestionnaireAnswers.parse("questionnaire: \"Complications\" document=" + DOCUMENT + "\n").problems());
        assertEquals(List.of("line 4: the entry bleeding is answered twice; keep one",
                        "line 6: a set of answers contains entries, not choice:",
                        "line 8: an entry of a set of answers contains its answer and its follow-up answers, not topic",
                        "line 9: a follow-up answer names the statement it settles, then Yes or No, as follow_up = test Yes",
                        "line 10: a follow-up answer belongs to an answered entry, and the entry fever has no answer"),
                QuestionnaireAnswers.parse("""
                        questionnaire: "Complications" block=complications
                          entry: bleeding
                            answer = Yes
                          entry: bleeding
                            answer = No
                          choice: "Yes"
                          entry: shock
                            topic = k:Shock[Shock] @id=27942005
                            follow_up = crp Maybe
                          entry: fever
                            follow_up = crp Yes
                        """).problems());
        Answers notOne = QuestionnaireAnswers.parse("form: \"Complications\"\n");
        assertEquals(1, notOne.problems().size());
        assertTrue(notOne.problems().getFirst().startsWith("a set of answers is to one questionnaire"), notOne.problems().getFirst());
        assertEquals("", notOne.block());
    }

    @Test
    void aSetIsWrittenAsItIsRead() {
        String text = """
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications
                  subject_of_record = k:FirstPatient[The first patient] @id=first
                  entry: bleeding
                    answer = Yes
                  entry: classification
                    answer = "Not a case"
                  entry: mis-c
                    answer = Yes
                    follow_up = crp Yes
                    follow_up = infection No""";

        assertEquals(text, QuestionnaireAnswers.write(QuestionnaireAnswers.parse(text)));
        assertEquals("questionnaire: \"Complications\" document=" + DOCUMENT + " block=complications",
                QuestionnaireAnswers.blank("Complications", Optional.of(DOCUMENT), "complications"));
        assertEquals("questionnaire: \"Complications\" block=complications",
                QuestionnaireAnswers.blank("Complications", Optional.empty(), "complications"));
        assertEquals(List.of(), QuestionnaireAnswers.parse(QuestionnaireAnswers.blank("Complications", Optional.of(DOCUMENT),
                "complications")).problems());
    }

    @Test
    void theAnswersAreReadAgainstTheQuestionnaireAndItsOwnAnswersAreNotTheirs() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Complications" block=complications
                  entry: gastrointestinal-hemorrhage
                    answer = No
                  entry: weight
                    answer = 80
                """);
        assertEquals(List.of(), answers.problems());

        Merged merged = QuestionnaireAnswers.merge(QuestionnaireTextTest.FORM, answers);

        assertEquals(List.of(), merged.notes());
        Form form = QuestionnaireText.parse(merged.content());
        assertEquals(List.of(), form.problems());
        // the questionnaire's own text answers bleeding, the classification and the weight: another set, not this one
        assertEquals(Optional.empty(), form.entry("bleeding").orElseThrow().answer());
        assertEquals(Optional.empty(), form.entry("classification").orElseThrow().answer());
        assertEquals(Optional.of("No"), form.entry("gastrointestinal-hemorrhage").orElseThrow().answer());
        assertEquals(Optional.of("80"), form.entry("weight").orElseThrow().answer());
        // each answer states what the questionnaire says it states
        List<Stated> stated = QuestionnaireText.statements(form, form.entry("gastrointestinal-hemorrhage").orElseThrow());
        assertEquals(1, stated.size());
        assertTrue(stated.getFirst().body().contains("result:: [0,0]"), stated.getFirst().body());
        assertTrue(stated.getFirst().body().contains("timing:: [-5,0]"), "the group's field is the statement's: " + stated.getFirst().body());
        // the questionnaire is as it was but for the answers
        assertEquals(QuestionnaireText.withoutAnswers(QuestionnaireTextTest.FORM, QuestionnaireText.parse(QuestionnaireTextTest.FORM).entries()),
                QuestionnaireText.withoutAnswers(merged.content(), form.entries()));
    }

    @Test
    void anAnswerAndItsFollowUpAnswersStandBeneathTheirEntryHoweverTheQuestionnaireIndents() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Syndromes" block=syndromes
                  entry: mis-c
                    answer = Yes
                    follow_up = crp Yes
                    follow_up = infection No
                  entry: fever
                    answer = Yes
                """);

        Merged merged = QuestionnaireAnswers.merge(SYNDROME, answers);

        Form form = QuestionnaireText.parse(merged.content());
        assertEquals(List.of(), form.problems());
        assertEquals(List.of(), merged.notes());
        // the answer is a line of its entry, beside the entry's other lines: not their parent
        assertTrue(merged.content().contains("""
                    entry: "Multisystem inflammatory syndrome in children?" id=mis-c
                        answer = Yes
                        follow_up = crp Yes
                        follow_up = infection No
                        topic = k:MisC[MIS-C] @id=895448002
                """.stripTrailing()), merged.content());
        QuestionnaireText.Entry misC = form.entry("mis-c").orElseThrow();
        assertEquals(Optional.of("Yes"), misC.answer(), "the questionnaire's own answer, No, is not this set's");
        assertEquals(Optional.of(Settled.YES), misC.settled("crp"));
        assertEquals(Optional.of(Settled.NO), misC.settled("infection"));
        assertEquals(Optional.of("Yes"), form.entry("fever").orElseThrow().answer());
        assertEquals(List.of(), QuestionnaireText.statementProblems(form));
        assertEquals(3, QuestionnaireText.statements(form, misC).size(), "the syndrome, and the two statements its follow-up answers made known");
    }

    @Test
    void aFieldOfTheSetStandsOverTheSameFieldOfTheQuestionnaire() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Syndromes" block=syndromes
                  subject_of_information = k:FirstPatient[The first patient] @id=first
                  subject_of_record = k:FirstPatient[The first patient] @id=first
                  entry: fever
                    answer = Yes
                """);

        Merged merged = QuestionnaireAnswers.merge(SYNDROME, answers);

        Form form = QuestionnaireText.parse(merged.content());
        assertEquals(List.of(), form.problems());
        assertFalse(merged.content().contains("k:SubjectOfRecord"), merged.content());
        String body = QuestionnaireText.statements(form, form.entry("fever").orElseThrow()).getFirst().body();
        assertTrue(body.contains("subject_of_information:: k:FirstPatient[The first patient] @id=first"), body);
        assertTrue(body.contains("subject_of_record:: k:FirstPatient[The first patient] @id=first"), body);
    }

    @Test
    void anAnswerTheQuestionnaireDoesNotAskIsKeptAndStatesNothing() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Syndromes" block=syndromes
                  entry: rash
                    answer = Yes
                  entry: fever
                    answer = No
                """);

        Merged merged = QuestionnaireAnswers.merge(SYNDROME, answers);

        assertEquals(List.of("The answers contain an answer to rash, which the questionnaire does not ask. It is kept, and states nothing."),
                merged.notes());
        Form form = QuestionnaireText.parse(merged.content());
        assertEquals(Optional.of("No"), form.entry("fever").orElseThrow().answer());
        // taken back out of the questionnaire's content, the set still contains it, after the answers the questionnaire asks for
        Answers taken = QuestionnaireAnswers.taken(merged.content(), answers);
        assertEquals(List.of(new Given("fever", Optional.of("No"), List.of()), new Given("rash", Optional.of("Yes"), List.of())),
                taken.given());
    }

    @Test
    void theAnswersTakenOutOfAQuestionnairesContentAreTheSetThatWasPutIn() {
        Answers answers = QuestionnaireAnswers.parse("""
                questionnaire: "Syndromes" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=syndromes
                  subject_of_record = k:FirstPatient[The first patient] @id=first
                  entry: mis-c
                    answer = Yes
                    follow_up = infection No
                  entry: fever
                    answer = Yes
                """);
        Merged merged = QuestionnaireAnswers.merge(SYNDROME, answers);

        Answers taken = QuestionnaireAnswers.taken(merged.content(), answers);

        assertEquals(QuestionnaireAnswers.write(answers), QuestionnaireAnswers.write(taken));
        assertEquals(answers.document(), taken.document());
        assertEquals(answers.fields(), taken.fields());

        // an answer given in the questionnaire's content is the set's once it is taken
        Form form = QuestionnaireText.parse(merged.content());
        String cleared = QuestionnaireText.withAnswer(merged.content(), form.entry("fever").orElseThrow(), Optional.empty());
        Answers fewer = QuestionnaireAnswers.taken(cleared, taken);
        assertEquals(List.of("mis-c"), fewer.given().stream().map(Given::entry).toList());
        assertEquals("""
                questionnaire: "Syndromes" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=syndromes
                  subject_of_record = k:FirstPatient[The first patient] @id=first
                  entry: mis-c
                    answer = Yes
                    follow_up = infection No""", QuestionnaireAnswers.write(fewer));
    }

    @Test
    void aSetWithNoAnswersLeavesTheQuestionnaireUnanswered() {
        Merged merged = QuestionnaireAnswers.merge(SYNDROME,
                QuestionnaireAnswers.parse(QuestionnaireAnswers.blank("Syndromes", Optional.of(DOCUMENT), "syndromes")));

        Form form = QuestionnaireText.parse(merged.content());
        assertEquals(List.of(), form.problems());
        assertTrue(form.entries().stream().noneMatch(entry -> entry.answer().isPresent()));
    }

    @Test
    void anAnswerWrittenIntoAQuestionnaireIndentedByFourSpacesIsALineOfItsEntry() {
        Form form = QuestionnaireText.parse(SYNDROME);

        String answered = QuestionnaireText.withAnswer(SYNDROME, form.entry("fever").orElseThrow(), Optional.of("Yes"));

        assertTrue(answered.contains("    entry: \"Fever?\" id=fever\n        answer = Yes\n        topic ="), answered);
        Form read = QuestionnaireText.parse(answered);
        assertEquals(List.of(), read.problems());
        assertEquals(Optional.of("Yes"), read.entry("fever").orElseThrow().answer());
        assertEquals(1, QuestionnaireText.statements(read, read.entry("fever").orElseThrow()).size());
    }
}
