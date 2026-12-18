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
        return new Asked(entry, entry, topic, Optional.ofNullable(presence));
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

        assertEquals(List.of(new Asked("bleeding", "Bleeding", BLEEDING, Optional.of(Presence.PRESENT)),
                new Asked("gastrointestinal-hemorrhage", "Gastrointestinal hemorrhage", GI_HEMORRHAGE, Optional.empty())), asked,
                "the entries whose topics the knowledge base lacks are left out");
    }
}
