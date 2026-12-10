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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelPattern;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * What the tests of the evaluation share (IKE-Network/ike-issues#1445): a specification is written
 * as ECL with each concept named between backquotes, so a test reads as the sets it asks for, and
 * the concepts a specification yields are compared with names worked out by hand.
 */
final class EvaluationTestSupport {

    private static final Pattern NAMED = Pattern.compile("`([^`]+)`");
    private static final Pattern QUALIFIER = Pattern.compile(" \\([^()]*\\)$");

    private EvaluationTestSupport() {
    }

    /**
     * The concepts a test names: each by the text of any of its descriptions, and by that text
     * without a qualifier in brackets at its end. A name two of the concepts share names neither.
     */
    static final class Names {
        private final Map<String, Set<Long>> byName = new HashMap<>();

        /** Names every concept whose latest version under a view is in one module. */
        static Names ofModule(ViewCalculator view, long moduleNid) {
            Set<Long> concepts = ConcurrentHashMap.newKeySet();
            EntityService.get().forEachConceptEntity(concept -> {
                Latest<EntityVersion> latest = view.latest(concept.nid());
                if (latest.isPresent() && latest.get().stamp().moduleNid() == moduleNid) {
                    concepts.add(concept.nid());
                }
            });
            Names names = new Names();
            for (long nid : new TreeSet<>(concepts)) {
                EntityService.get().forEachSemanticForComponentOfPattern(nid, KernelPattern.DESCRIPTION_PATTERN.nid(),
                        semantic -> {
                            Latest<SemanticEntityVersion> description = view.latest(semantic);
                            if (description.isPresent()) {
                                names.add(String.valueOf(description.get().fieldValues().get(1)), nid);
                            }
                        });
            }
            return names;
        }

        /** Names one more concept. */
        Names add(String name, long nid) {
            byName.computeIfAbsent(name, _ -> new TreeSet<>()).add(nid);
            Matcher qualified = QUALIFIER.matcher(name);
            if (qualified.find()) {
                byName.computeIfAbsent(name.substring(0, qualified.start()), _ -> new TreeSet<>()).add(nid);
            }
            return this;
        }

        /** Names one more concept. */
        Names add(String name, ConceptFacade concept) {
            return add(name, concept.nid());
        }

        /** How many concepts are named. */
        int size() {
            Set<Long> named = new TreeSet<>();
            byName.values().forEach(named::addAll);
            return named.size();
        }

        /** The concept a name names; the test fails when none or more than one has it. */
        long nid(String name) {
            Set<Long> found = byName.getOrDefault(name, Set.of());
            if (found.size() != 1) {
                fail(found.isEmpty() ? "No concept here is named " + name
                        : found.size() + " concepts here are named " + name);
            }
            return found.iterator().next();
        }
    }

    /** The ECL text of a template: each name between backquotes becomes that concept's public identifier. */
    static String ecl(String template, Names names) {
        Matcher named = NAMED.matcher(template);
        StringBuilder text = new StringBuilder();
        while (named.find()) {
            ConceptFacade concept = EntityProxy.Concept.make(names.nid(named.group(1)));
            named.appendReplacement(text, Matcher.quoteReplacement("uuid#" + concept.publicId().asUuidArray()[0]));
        }
        named.appendTail(text);
        return text.toString();
    }

    /** The specification a template is, read as ECL. */
    static DiTreeEntity specification(ViewCalculator view, String template, Names names) {
        return EclReader.read(ecl(template, names), new ViewEclConcepts(view));
    }

    /**
     * Evaluates a specification under a view and compares what it yields with the concepts a test
     * names.
     *
     * @param view     the view the specification is read and evaluated under
     * @param names    the concepts the template and the expectation name
     * @param template the specification, as ECL with each concept named between backquotes
     * @param expected the names of the concepts it must yield, and no others
     */
    static void assertYields(ViewCalculator view, Names names, String template, String... expected) {
        ConceptSetSpecificationResult result = new ConceptSetSpecificationEvaluator(view)
                .evaluate(specification(view, template, names));
        assertEquals(view.viewCoordinateRecord(), result.view(), "a result says which view it was computed under");
        Set<Long> wanted = new TreeSet<>();
        for (String name : expected) {
            if (!wanted.add(names.nid(name))) {
                fail("The expectation names one concept twice: " + name);
            }
        }
        Set<Long> yielded = new TreeSet<>();
        result.conceptNids().forEach(yielded::add);
        if (!wanted.equals(yielded)) {
            List<String> missing = new ArrayList<>();
            wanted.stream().filter(nid -> !yielded.contains(nid)).forEach(nid -> missing.add(PrimitiveData.text(nid)));
            List<String> unexpected = new ArrayList<>();
            yielded.stream().filter(nid -> !wanted.contains(nid)).forEach(nid -> unexpected.add(PrimitiveData.text(nid)));
            fail(template + "\n  does not yield: " + missing + "\n  yields, and should not: " + unexpected);
        }
        assertEquals(expected.length, result.size(), template);
    }
}
