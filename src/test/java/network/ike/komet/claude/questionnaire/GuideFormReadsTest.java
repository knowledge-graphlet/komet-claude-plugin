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

import network.ike.komet.document.guide.GuideFormReader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

/** What the export of an HL7 guide is given of a questionnaire block. String work, with no store. */
class GuideFormReadsTest {

    @Test
    void aFormIsReadWithItsGroupsItsSharedListsAndItsUnits() {
        GuideFormReader.Form form = new GuideFormReads().read("""
                form: "Complications" source=nih-cde:ENNdnKTGt
                  element: nih-cde:OuzUhJWlcv "Occurrence"
                  subject_of_information = k:SubjectOfRecord[Subject of record] @id=410604004
                  answers: occurrence element=nih-cde:OuzUhJWlcv
                    choice: "Yes" code=LOINC:LA33-6
                      result = [1,1] k:Presence[presence] @id=705057003
                    choice: "Not reported"
                  group: "Any of these?" element=nih-cde:F7tUoFbu6W
                    entry: "Pneumonia" id=pneumonia code=NCIt:C3333:C1 answers=occurrence
                      topic = k:Pneumonia[Pneumonia] @id=233604007
                  entry: "Weight" id=weight
                    topic = k:BodyWeight[Body weight] @id=27113001
                    unit = k:Kilogram[kg] @id=258683005
                """);

        assertEquals(List.of(), form.problems());
        assertEquals("Complications", form.title());
        assertEquals("nih-cde:ENNdnKTGt", form.source());
        GuideFormReader.Group group = assertInstanceOf(GuideFormReader.Group.class, form.items().get(0));
        assertEquals("Any of these?", group.label());
        assertEquals(List.of(new GuideFormReader.Element("nih-cde:F7tUoFbu6W", "")), group.elements(), "an element with no line of its own has no name");
        GuideFormReader.Question pneumonia = group.questions().getFirst();
        assertEquals("pneumonia", pneumonia.id());
        assertEquals("NCIt:C3333:C1", pneumonia.code());
        assertEquals("occurrence", pneumonia.list());
        assertEquals(List.of(new GuideFormReader.Element("nih-cde:OuzUhJWlcv", "Occurrence")), pneumonia.elements(), "the element its list is the values of");
        assertEquals(List.of(new GuideFormReader.Choice("Yes", "LOINC:LA33-6"), new GuideFormReader.Choice("Not reported", "")), pneumonia.choices());
        assertEquals(9, pneumonia.line());
        assertNull(pneumonia.unit());
        GuideFormReader.Question weight = assertInstanceOf(GuideFormReader.Question.class, form.items().get(1));
        assertEquals(new GuideFormReader.Unit("sctid", "258683005", "kg"), weight.unit());
        assertEquals(List.of(), weight.choices());
    }

    @Test
    void aBlockThatIsNotAFormHasItsProblems() {
        assertFalse(new GuideFormReads().read("entry: \"alone\"").problems().isEmpty());
        assertEquals("questionnaire", new GuideFormReads().style());
    }
}
