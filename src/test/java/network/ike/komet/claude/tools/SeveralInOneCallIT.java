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
package network.ike.komet.claude.tools;

import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.document.ComponentText;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One call for many items: {@code search} takes several texts and {@code concept} several
 * identifiers, so a request about ten concepts is one tool call and one answer to read, not ten.
 * In the rehearsals of 2026-12-22 a round of ten or more calls took a median 9.5 seconds for the
 * model to write, against 3.3 seconds for a round of one. Run on the starter set in a store kept
 * in memory, with its own full-text index.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SeveralInOneCallIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    private ViewCalculator view;

    @BeforeAll
    void setup() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        assertTrue(new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute().getTotalCount() > 0);
        view = Calculators.View.Default();
    }

    @AfterAll
    void teardown() {
        PrimitiveData.stop();
    }

    @Test
    void whatIsAskedForIsTheOneTextTheListOrBoth() {
        assertEquals(List.of("influenza"), GraphTools.several(Map.of("query", " influenza "), "query", "queries"));
        assertEquals(List.of("influenza", "pneumonia"),
                GraphTools.several(Map.of("queries", List.of("influenza", "pneumonia")), "query", "queries"));
        assertEquals(List.of("asthma", "influenza", "pneumonia"),
                GraphTools.several(Map.of("query", "asthma", "queries", List.of("influenza", "pneumonia")), "query", "queries"),
                "the single text first, then the list, in the order given");
        Map<String, Object> untidy = new HashMap<>();
        untidy.put("queries", Arrays.asList("influenza", " ", null, "influenza ", "pneumonia"));
        assertEquals(List.of("influenza", "pneumonia"), GraphTools.several(untidy, "query", "queries"), "blanks and repeats are left out");
        assertEquals(List.of(), GraphTools.several(Map.of(), "query", "queries"));
        assertEquals(List.of(), GraphTools.several(Map.of("queries", "influenza"), "query", "queries"), "a list is a list");
    }

    @Test
    void severalConceptsAreResolvedInOneCall() {
        long english = KernelConcept.ENGLISH_LANGUAGE.nid();
        long language = KernelConcept.LANGUAGE.nid();
        String one = run("concept", Map.of("id", ComponentText.identifier(english)));
        String other = run("concept", Map.of("id", ComponentText.identifier(language)));
        assertTrue(one.startsWith(ComponentText.fullyQualifiedName(view, english)) && one.contains("\nParents:\n"), one);

        String both = run("concept", Map.of("ids", List.of(ComponentText.identifier(english), ComponentText.identifier(language))));
        System.out.println("[several in one call] concept with two ids answers:\n" + both);
        assertEquals(one + "\n\n" + other, both, "each concept as a call for it alone gives it, in the order asked");

        String withUnknown = run("concept", Map.of("ids", List.of(ComponentText.identifier(english), "999999999999",
                ComponentText.identifier(language))));
        assertEquals(one + "\n\nNo concept found for '999999999999' (accepts an SCTID or a concept UUID).\n\n" + other, withUnknown,
                "an identifier that names nothing is said so in its place; the others are still answered");
        assertEquals("No id provided: pass id, or ids for several concepts.", run("concept", Map.of()));
    }

    @Test
    void severalTextsAreSearchedInOneCall() {
        String english = run("search", Map.of("query", "English language"));
        String role = run("search", Map.of("query", "Role type"));
        assertTrue(english.contains(ComponentText.fullyQualifiedName(view, KernelConcept.ENGLISH_LANGUAGE.nid()))
                && english.contains(" matches]"), "the starter set is searched as text: " + english);
        assertFalse(english.startsWith("Search \""), "one text is answered as it always was, with no heading: " + english);
        assertTrue(role.contains(ComponentText.fullyQualifiedName(view, KernelConcept.ROLE_TYPE.nid())), role);

        String both = run("search", Map.of("queries", List.of("English language", "Role type"), "limit", 50));
        System.out.println("[several in one call] search with two texts answers:\n" + both);
        assertEquals("Search \"English language\":\n" + english + "\n\nSearch \"Role type\":\n" + role, both,
                "the matches of each text under that text, in the order asked");

        String withNone = run("search", Map.of("queries", List.of("English language", "zzqqxxnomatch")));
        assertTrue(withNone.startsWith("Search \"English language\":\n")
                && withNone.endsWith("Search \"zzqqxxnomatch\":\nNo matches for: zzqqxxnomatch"), withNone);
        assertEquals("No query provided.", run("search", Map.of()));
        assertEquals(15, GraphTools.SEVERAL_LIMIT, "each of several texts gets fewer matches than one text alone, so the answer stays readable");
    }

    private String run(String toolName, Map<String, Object> input) {
        for (AnthropicTool tool : new GraphTools(() -> view).tools()) {
            if (tool.name().equals(toolName)) {
                return tool.execute(input);
            }
        }
        throw new AssertionError("No graph tool named " + toolName);
    }
}
