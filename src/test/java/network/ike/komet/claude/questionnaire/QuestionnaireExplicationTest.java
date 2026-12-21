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

import network.ike.komet.claude.questionnaire.QuestionnaireExplication.Explicated;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Conjunction;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Expansion;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Focused;
import network.ike.komet.claude.questionnaire.QuestionnaireText.FollowUp;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Member;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Prerequisite;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Role;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Settled;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Uniform;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Unsafe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The explication of an answer by rules: a statement about a Complex Concept is expanded as its
 * specification says wherever an answer states one, and each statement left not determined asks
 * an additional question, to any depth.
 */
class QuestionnaireExplicationTest {

    private static final String PRESENT = "[1,1] k:Presence[presence] @id=705057003";
    private static final String ABSENT = "[0,0] k:Presence[presence] @id=705057003";
    private static final String UNKNOWN = "[0,1] k:Presence[presence] @id=705057003";

    private static final String GI = "k:Gi[Stomach or bowel symptom] @id=gi";
    private static final String UPPER = "k:Upper[Nausea or vomiting] @id=upper";
    private static final String NAUSEA = "k:Nausea[Nausea] @id=422587007";
    private static final String VOMITING = "k:Vomiting[Vomiting] @id=422400008";
    private static final String DIARRHEA = "k:Diarrhea[Diarrhea] @id=62315008";
    private static final String SITTING_SYSTOLIC = "k:SittingSystolic[Sitting systolic blood pressure] @id=sitting-systolic";
    private static final String SYSTOLIC = "k:Systolic[Systolic blood pressure] @id=271649006";
    private static final String SITTING = "k:Sitting[Sitting position] @id=33586001";
    private static final String VITALS = "k:Vitals[Vital signs taken sitting] @id=vitals";
    private static final String SELF = "k:Self[A concept specified by itself] @id=self";

    /** One question about a Complex Concept, a member of which is a Complex Concept in its turn. */
    private static final String SYMPTOMS = """
            form: "Symptoms"
              subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
              entry: "Any stomach or bowel symptom?" id=gi
                topic = k:Gi[Stomach or bowel symptom] @id=gi
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "No"
                  result = [0,0] k:Presence[presence] @id=705057003
              entry: "Was the person seen?" id=seen
                topic = k:Visit[Visit] @id=visit
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                  statement: symptoms asks="Did the person report a stomach or bowel symptom?"
                    topic = k:Gi[Stomach or bowel symptom] @id=gi
                    result = [0,1] k:Presence[presence] @id=705057003
              entry: "Vital signs taken sitting" id=vitals
                topic = k:Vitals[Vital signs taken sitting] @id=vitals
                unit = k:MmHg[mmHg] @id=259018001
              entry: "Itself?" id=self
                topic = k:Self[A concept specified by itself] @id=self
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
            """;

    /** What a knowledge base would specify for the Complex Concepts of {@link #SYMPTOMS}. */
    private static final Map<String, Expansion> SPECIFIED = Map.of(
            GI, new Uniform(Conjunction.OR, List.of(new Member("upper", UPPER), new Member("diarrhea", DIARRHEA)), Unsafe.REFUSE),
            UPPER, new Uniform(Conjunction.OR, List.of(new Member("nausea", NAUSEA), new Member("vomiting", VOMITING)), Unsafe.REFUSE),
            VITALS, new Uniform(Conjunction.AND, List.of(new Member("pressure", SITTING_SYSTOLIC), new Member("upper", UPPER)), Unsafe.REFUSE),
            SITTING_SYSTOLIC, new Focused(SYSTOLIC, List.of(new Prerequisite("sitting", SITTING, Optional.of(PRESENT)))),
            SELF, new Uniform(Conjunction.OR, List.of(new Member("self", SELF), new Member("nausea", NAUSEA)), Unsafe.REFUSE));

    private static final Function<String, Optional<Expansion>> LOOKUP = topic -> Optional.ofNullable(SPECIFIED.get(topic));

    private static Form read(String text) {
        return QuestionnaireText.parse(text).expanded(LOOKUP);
    }

    private static String answered(String text, String entry, String answer) {
        return QuestionnaireText.withAnswer(text, QuestionnaireText.parse(text).entry(entry).orElseThrow(), Optional.of(answer));
    }

    private static String followed(String text, String entry, String name, Settled answer) {
        return QuestionnaireText.withFollowUp(text, QuestionnaireText.parse(text).entry(entry).orElseThrow(), name, Optional.ofNullable(answer));
    }

    private static Explicated of(String text, String entry) {
        Form form = read(text);
        assertEquals(List.of(), form.problems());
        return QuestionnaireExplication.of(form, form.entry(entry).orElseThrow());
    }

    private static List<String> names(Explicated explicated) {
        return explicated.statements().stream().map(Stated::name).toList();
    }

    private static List<String> results(Explicated explicated) {
        return explicated.statements().stream().map(each -> each.fields().stream()
                .filter(field -> field.word().equals("result")).findFirst().orElseThrow().value()).toList();
    }

    private static List<String> topics(Explicated explicated) {
        return explicated.statements().stream().map(each -> each.fields().stream()
                .filter(field -> field.word().equals("topic")).findFirst().orElseThrow().value()).toList();
    }

    private static List<String> asked(Explicated explicated) {
        return explicated.questions().stream().map(FollowUp::name).toList();
    }

    @Test
    void theRulesAreSaidAsSentencesAndNameNoConcept() {
        List<String> rules = QuestionnaireExplication.rules();
        assertEquals(7, rules.size());
        assertEquals(rules.size(), Set.copyOf(rules).size(), "each rule has a sentence of its own");
        assertTrue(rules.contains("A raised statement that is not determined asks an additional question"), rules.toString());
        assertTrue(rules.stream().allMatch(each -> each.contains(" ") && !each.endsWith(".")), rules.toString());
        // what a specification says reaches the rules as facts: one for the focus and one for each prerequisite,
        // or one for how the members are joined and one for each member
        Focused focused = (Focused) SPECIFIED.get(SITTING_SYSTOLIC);
        assertEquals(List.of(new QuestionnaireExplication.FocusOf(SITTING_SYSTOLIC, focused),
                        new QuestionnaireExplication.PrerequisiteOf(SITTING_SYSTOLIC, 0, focused.prerequisites().getFirst())),
                QuestionnaireExplication.facts(SITTING_SYSTOLIC, focused));
        Uniform uniform = (Uniform) SPECIFIED.get(UPPER);
        assertEquals(List.of(new QuestionnaireExplication.JoinedBy(UPPER, uniform),
                        new QuestionnaireExplication.MemberOf(UPPER, 0, uniform, uniform.members().get(0)),
                        new QuestionnaireExplication.MemberOf(UPPER, 1, uniform, uniform.members().get(1))),
                QuestionnaireExplication.facts(UPPER, uniform));
    }

    @Test
    void theSameRulesDoWhatAnotherSpecificationSays() {
        // one answer, read against two specifications of the concept it is about: nothing but the data differs
        String yes = answered(SYMPTOMS, "gi", "Yes");
        Form or = QuestionnaireText.parse(yes).expanded(LOOKUP);
        Form and = QuestionnaireText.parse(yes).expanded(topic -> topic.equals(GI)
                ? Optional.of(new Uniform(Conjunction.AND, List.of(new Member("upper", UPPER), new Member("diarrhea", DIARRHEA)), Unsafe.REFUSE))
                : LOOKUP.apply(topic));
        Form focus = QuestionnaireText.parse(yes).expanded(topic -> topic.equals(GI)
                ? Optional.of(new Focused(DIARRHEA, List.of(new Prerequisite("upper", UPPER, Optional.of(UNKNOWN)))))
                : LOOKUP.apply(topic));
        // joined by OR: at least one, and not which, so each is asked about
        assertEquals(List.of("upper", "diarrhea"), asked(QuestionnaireExplication.of(or, or.entry("gi").orElseThrow())));
        // joined by AND: true of each, and of each member of the member that is a Complex Concept in its turn
        Explicated each = QuestionnaireExplication.of(and, and.entry("gi").orElseThrow());
        assertEquals(List.of("upper", "upper/nausea", "upper/vomiting", "diarrhea"), names(each));
        assertEquals(List.of(PRESENT, UNKNOWN, UNKNOWN, PRESENT), results(each));
        assertEquals(List.of("upper/nausea", "upper/vomiting"), asked(each));
        // a focus with a prerequisite the specification leaves not determined: the prerequisite is asked about
        Explicated focused = QuestionnaireExplication.of(focus, focus.entry("gi").orElseThrow());
        assertEquals(List.of("", "upper"), names(focused));
        assertEquals(List.of(DIARRHEA, UPPER), topics(focused));
        assertEquals(List.of(Role.FOCUS, Role.PREREQUISITE), focused.statements().stream().map(Stated::role).toList());
        assertEquals(List.of(new FollowUp("upper", "Nausea or vomiting", Optional.empty())), focused.questions());
    }

    @Test
    void aFormReadsTheSpecificationOfEachComplexConceptItsAnswersCanReach() {
        Form form = read(SYMPTOMS);
        // through a member, through a further statement of a choice, and through a member of a member
        assertEquals(Set.of(GI, UPPER, SITTING_SYSTOLIC, SELF), form.specifications().keySet());
        assertEquals(Map.of(), QuestionnaireText.parse(SYMPTOMS).specifications(), "a form's text alone has none");
    }

    @Test
    void anAnswerToAnAdditionalQuestionAboutAComplexConceptRaisesThatConceptsOwnQuestions() {
        // Yes says at least one of the two and not which: each is not determined, and is asked about
        String yes = answered(SYMPTOMS, "gi", "Yes");
        Explicated first = of(yes, "gi");
        assertEquals(List.of("", "upper", "diarrhea"), names(first));
        assertEquals(List.of(PRESENT, UNKNOWN, UNKNOWN), results(first));
        assertEquals(List.of(new FollowUp("upper", "Nausea or vomiting", Optional.empty()),
                new FollowUp("diarrhea", "Diarrhea", Optional.empty())), first.questions());

        // the member that is a Complex Concept is not expanded while it is not determined. Once it is known to be
        // present, it says at least one of its own two and not which: each is asked about, beneath it
        String upper = followed(yes, "gi", "upper", Settled.YES);
        Explicated second = of(upper, "gi");
        assertEquals(List.of("", "upper", "upper/nausea", "upper/vomiting", "diarrhea"), names(second));
        assertEquals(List.of(GI, UPPER, NAUSEA, VOMITING, DIARRHEA), topics(second));
        assertEquals(List.of(PRESENT, PRESENT, UNKNOWN, UNKNOWN, UNKNOWN), results(second));
        assertEquals(List.of(Role.WHOLE, Role.MEMBER, Role.MEMBER, Role.MEMBER, Role.MEMBER),
                second.statements().stream().map(Stated::role).toList());
        assertEquals(List.of(new FollowUp("upper", "Nausea or vomiting", Optional.of(Settled.YES)),
                new FollowUp("upper/nausea", "Nausea", Optional.empty()), new FollowUp("upper/vomiting", "Vomiting", Optional.empty()),
                new FollowUp("diarrhea", "Diarrhea", Optional.empty())), second.questions());
        assertEquals(second.statements().getFirst(), second.own().orElseThrow());
        assertEquals(second.statements().subList(1, 5), second.beside());
        assertEquals(List.of(), second.further());
        assertEquals(second.beside(), second.expanded());

        // an answer at that depth makes its statement known
        String nausea = followed(upper, "gi", "upper/nausea", Settled.YES);
        assertTrue(nausea.contains("follow_up = upper/nausea Yes"), nausea);
        Explicated third = of(nausea, "gi");
        assertEquals(List.of(PRESENT, PRESENT, PRESENT, UNKNOWN, UNKNOWN), results(third));
        assertEquals(Optional.of(Settled.YES), third.questions().get(1).answer());

        // absent is true of each member: the statement about the Complex Concept gives way to one about each, and
        // the answers to the questions the earlier answer raised go with it
        String no = followed(nausea, "gi", "upper", Settled.NO);
        assertFalse(no.contains("upper/nausea"), no);
        Explicated fourth = of(no, "gi");
        assertEquals(List.of("", "upper/nausea", "upper/vomiting", "diarrhea"), names(fourth));
        assertEquals(List.of(PRESENT, ABSENT, ABSENT, UNKNOWN), results(fourth));
        assertEquals(List.of("upper", "diarrhea"), asked(fourth));

        // taking the answer away leaves what the first answer raised
        assertEquals(yes, followed(no, "gi", "upper", null));
    }

    @Test
    void aFurtherStatementAboutAComplexConceptIsExplicatedOnceItIsKnown() {
        String yes = answered(SYMPTOMS, "seen", "Yes");
        Explicated first = of(yes, "seen");
        assertEquals(List.of("", "symptoms"), names(first));
        assertEquals(List.of(new FollowUp("symptoms", "Did the person report a stomach or bowel symptom?", Optional.empty())),
                first.questions());

        // known to be present: it is stated about the Complex Concept, and raises a question for each member
        String symptoms = followed(yes, "seen", "symptoms", Settled.YES);
        Explicated second = of(symptoms, "seen");
        assertEquals(List.of("", "symptoms", "symptoms/upper", "symptoms/diarrhea"), names(second));
        assertEquals(List.of(PRESENT, PRESENT, UNKNOWN, UNKNOWN), results(second));
        assertEquals(Role.FURTHER, second.statements().get(1).role());
        assertEquals(List.of("symptoms", "symptoms/upper", "symptoms/diarrhea"), asked(second));
        assertEquals(3, second.further().size(), "each one came from the further statement of the choice");
        assertEquals(List.of(), second.expanded());

        // and a member of it that is a Complex Concept raises its own, a level further in
        Explicated third = of(followed(symptoms, "seen", "symptoms/upper", Settled.YES), "seen");
        assertEquals(List.of("", "symptoms", "symptoms/upper", "symptoms/upper/nausea", "symptoms/upper/vomiting", "symptoms/diarrhea"),
                names(third));
        assertEquals(List.of("symptoms", "symptoms/upper", "symptoms/upper/nausea", "symptoms/upper/vomiting", "symptoms/diarrhea"),
                asked(third));
        // the statements and the questions as the form's own functions give them
        Form form = read(followed(symptoms, "seen", "symptoms/upper", Settled.YES));
        Entry seen = form.entry("seen").orElseThrow();
        assertEquals(third.statements(), QuestionnaireText.statements(form, seen));
        assertEquals(third.questions(), QuestionnaireText.followUps(form, seen));
        assertEquals(third.further(), QuestionnaireText.further(form, seen));
        assertEquals(List.of("symptoms"), QuestionnaireText.further(seen).stream().map(Stated::name).toList(),
                "the further statements as the choice writes them");
    }

    @Test
    void aMemberThatIsAComplexConceptIsExpandedAsItsOwnSpecificationSays() {
        // joined by AND, the answer is true of each member: one with a focused expansion, one joined by OR
        Explicated vitals = of(answered(SYMPTOMS, "vitals", "120"), "vitals");
        assertEquals(List.of("pressure", "pressure/sitting", "upper"), names(vitals));
        // the member is stated about its focus, with its prerequisite as a precondition of it
        assertEquals(List.of(SYSTOLIC, SITTING, UPPER), topics(vitals));
        assertEquals(List.of(Role.MEMBER, Role.PREREQUISITE, Role.MEMBER), vitals.statements().stream().map(Stated::role).toList());
        assertEquals("pressure", QuestionnaireExplication.above("pressure/sitting"));
        assertEquals("", QuestionnaireExplication.above("sitting"));
        // a number does not say which of nausea or vomiting, and its scale has no value for not determined: the
        // statement is stated as it is, about the Complex Concept, and nothing is asked
        assertTrue(vitals.statements().get(2).body().contains("result:: [120,120] "), vitals.statements().get(2).body());
        assertEquals(List.of(), vitals.questions());
        assertTrue(vitals.own().isEmpty(), "the answer is stated of each member, and not of the whole");
    }

    @Test
    void aComplexConceptIsNotExpandedWithinItsOwnExpansion() {
        String yes = answered(SYMPTOMS, "self", "Yes");
        assertEquals(List.of("", "self", "nausea"), names(of(yes, "self")));
        Explicated known = of(followed(yes, "self", "self", Settled.YES), "self");
        assertEquals(List.of("", "self", "nausea"), names(known));
        assertEquals(List.of(PRESENT, PRESENT, UNKNOWN), results(known));
        assertEquals(List.of("self", "nausea"), asked(known));
    }

    @Test
    void anEntryThatIsNotAnsweredStatesAndAsksNothing() {
        Explicated none = of(SYMPTOMS, "gi");
        assertEquals(List.of(), none.statements());
        assertEquals(List.of(), none.questions());
        assertTrue(none.own().isEmpty());
        // absent is true of each member, and of each member of a member: nothing is left to ask
        Explicated no = of(answered(SYMPTOMS, "gi", "No"), "gi");
        assertEquals(List.of("upper/nausea", "upper/vomiting", "diarrhea"), names(no));
        assertEquals(List.of(ABSENT, ABSENT, ABSENT), results(no));
        assertEquals(List.of(), no.questions());
    }
}
