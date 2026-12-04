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

import network.ike.komet.document.StructuredBlockKind.Named;
import network.ike.komet.document.StructuredBlockKind.Naming;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the decision profile's blocks name, for a document's list of its concepts: a block names a concept
 * and a statement with the same token, and the line says which. A finding and a tree's parameter are
 * statements, each with its value; a tree's nodes, a device's materials and hazards, and units are
 * concepts.
 */
class BlockNamesTest {

    private static List<String> labels(List<Named> named, Naming naming) {
        return named.stream().filter(n -> n.naming() == naming).map(Named::label).toList();
    }

    @Test
    void aFindingIsAStatementAndWhatItIsFiledAgainstAreConcepts() {
        List<Named> named = BlockNames.findings("""
                finding: k:F2004[83 to 95 of every 100 patients did well after the disc was removed and no implant was placed] @id=five-studies
                  statement = anf:five-studies
                  source = "Five studies, 1985 to 2004"
                finding: k:F1995[Patients who received no implant did at least as well as patients who received the implant] @id=trumpy-1995
                  statement = anf:trumpy-1995
                  hazard: k:WearHazard[Wear particles from a polymer bearing surface in a joint] @id=wear-particles
                  material: k:Fep[Fluorinated ethylene propylene film] @id=fep
                  source = "Trumpy and Lyberg 1995"
                """);
        assertEquals(List.of("83 to 95 of every 100 patients did well after the disc was removed and no implant was placed",
                        "Patients who received no implant did at least as well as patients who received the implant"),
                labels(named, Naming.STATEMENT), "each finding is a statement, named by its sentence");
        assertEquals("anf:five-studies", named.getFirst().value(), "whose value is the result of the anf block it names");
        assertEquals(List.of("Wear particles from a polymer bearing surface in a joint", "Fluorinated ethylene propylene film"),
                labels(named, Naming.CONCEPT), "the hazard and the material are concepts");
    }

    @Test
    void aTreesNodesAreConceptsAndItsParametersAreStatementsWithTheirValues() {
        List<Named> named = BlockNames.tree("""
                decision: k:Ask[Does the FDA ask for a wear test of the jaw implant?] @id=jaw-ask
                  parameter = [0.3,0.7] k:LinkWear[Chance the bearing surface wears into particles in the jaw] @id=jaw-link-a basis=estimated
                  parameter = k:FailingChance[Chance a device like this implant is a failing device] @id=jaw-failing from Product of k:LinkWear[] @id=jaw-link-a
                  parameter = [100000,100000] k:WearTestCost[Cost of one wear test] @id=jaw-test-cost in k:Usd[US dollar] @id=jaw-usd basis=cited
                  alternative: k:Test[Ask for a wear test first] @id=jaw-test
                    money = from k:WearTestCost[] @id=jaw-test-cost in k:Usd[US dollar] @id=jaw-usd
                    chance: k:Result[Wear test result] @id=jaw-result
                      event: k:Holds[Bearing surface holds in the test] @id=jaw-holds
                        p = from k:FailingChance[] @id=jaw-failing
                        outcome: k:Cleared[Device cleared] @id=jaw-cleared
                          count = [1,1] k:FailingCleared[failing devices cleared] @id=jaw-failing-cleared
                          money = [20000,20000] k:Usd[US dollar] @id=jaw-usd
                """);
        assertEquals(List.of("Does the FDA ask for a wear test of the jaw implant?", "US dollar", "Ask for a wear test first", "US dollar",
                        "Wear test result", "Bearing surface holds in the test", "Device cleared", "failing devices cleared", "US dollar"),
                labels(named, Naming.CONCEPT), "the nodes, what is counted and the units are concepts");
        List<Named> statements = named.stream().filter(n -> n.naming() == Naming.STATEMENT).toList();
        assertEquals(List.of("Chance the bearing surface wears into particles in the jaw", "Chance a device like this implant is a failing device", "",
                        "Cost of one wear test", "", ""), statements.stream().map(Named::label).toList(),
                "a parameter is a statement, and so is what it is derived from and wherever a value comes from it");
        assertEquals(List.of("jaw-test-cost", "jaw-failing"), statements.subList(4, 6).stream().map(Named::identifier).toList(),
                "a cost and a chance that come from a parameter name the parameter, not a concept");
        assertEquals("[0.3,0.7]", statements.get(0).value(), "with its range");
        assertEquals("", statements.get(1).value(), "a derived parameter states no range of its own");
        assertEquals("jaw-link-a", statements.get(2).identifier(), "what it is derived from is named by its symbol alone");
        assertEquals("[100000,100000] US dollar", statements.get(3).value(), "and its unit, when it is in one");
        assertTrue(named.stream().allMatch(n -> n.publicId().isEmpty()), "every name here is a symbol of the document's own");
    }

    @Test
    void aDeviceRecordNamesConcepts() {
        List<Named> named = BlockNames.deviceRecord("""
                device: k:JawImplant[Interpositional jaw joint implant] @id=jaw-implant
                  material: k:Fep[Fluorinated ethylene propylene film] @id=fep
                  family: k:Fluoro[Fluoropolymers] @id=fluoropolymers members=fep;ptfe
                  hazard: k:WearHazard[Wear particles from a polymer bearing surface in a joint] @id=wear-particles
                  states = "A permanent implant, in place of the disc of the jaw joint."
                """);
        assertEquals(List.of("Interpositional jaw joint implant", "Fluorinated ethylene propylene film", "Fluoropolymers",
                "Wear particles from a polymer bearing surface in a joint"), labels(named, Naming.CONCEPT));
        assertTrue(labels(named, Naming.STATEMENT).isEmpty(), "what the record states in words is not named by a token");
    }

    @Test
    void anAnfBlocksGroundedValuesAreConceptsAndItsCandidatesAreCandidates() {
        List<Named> named = BlockNames.anf("""
                topic:: candidate[Tissue reaction to wear particles] disp=PENDING
                subject_of_information:: candidate[PTFE hip sockets, in dogs] disp=PROPOSE_NEW near=1234;5678
                statement_time:: [1965,1965] k:Year[year] @id=258707000
                result:: [0.83,0.95] candidate[Population share] disp=PENDING
                method:: candidate[Animal study]
                timing:: [9,9] k:Month[month] @id=258706009
                """);
        assertEquals(List.of("year", "month"), labels(named, Naming.CONCEPT), "a grounded value is a concept");
        assertTrue(named.stream().filter(n -> n.naming() == Naming.CONCEPT).allMatch(n -> n.publicId().isPresent()),
                "by its identifier: a SNOMED CT identifier is the concept's identity");
        List<Named> candidates = named.stream().filter(n -> n.naming() == Naming.CANDIDATE).toList();
        assertEquals(List.of("Tissue reaction to wear particles", "PTFE hip sockets, in dogs", "Population share", "Animal study"),
                candidates.stream().map(Named::label).toList(), "a candidate has no concept yet, and is named as a candidate");
        assertEquals(List.of("topic, pending", "subject of information, propose new", "result measure, pending", "method, pending"),
                candidates.stream().map(Named::value).toList(), "with the field it stands in and what has been decided about it");
        assertTrue(candidates.stream().allMatch(n -> n.identifier().isEmpty() && n.publicId().isEmpty()), "it has no identifier");
    }

    @Test
    void aValueTreeNamesConcepts() {
        List<Named> named = BlockNames.valueTree("""
                goal: k:JawChoice[Treatment after removal of the disc of the jaw joint] @id=jaw-goal
                  gate: k:SurfaceGate[Bearing surface under the load of the jaw joint] @id=jaw-surface pass=intact
                  domain: k:JawFavorable[Favorable effects of treatment after disc removal] @id=jaw-favorable polarity=favorable
                    criterion: k:DoWell[Patients who do well after the operation] @id=jaw-do-well better=higher
                """);
        assertEquals(4, labels(named, Naming.CONCEPT).size());
        assertTrue(named.stream().allMatch(n -> n.publicId().isEmpty()), "by symbols of the document's own");
    }
}
