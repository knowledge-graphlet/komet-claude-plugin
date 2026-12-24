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
package network.ike.komet.claude.questionnaire.exchange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds the concept that a code of a record names. A knowledge base answers
 * ({@link KnowledgeBaseCodes}); an import that has none asks {@link #NONE}, and its report says
 * nothing of concepts.
 *
 * <p>A record is written with the codes it has, whatever is found: a found concept gives the name
 * of an answer that the repository hides from a reader who is not signed in, and a row of the
 * report. A name that the repository shows stays as it is.
 */
@FunctionalInterface
interface CodeConcepts {

    /**
     * A concept of a knowledge base.
     *
     * @param name   the concept's name, as the person reads it in Komet
     * @param id     the one UUID that stands for it
     * @param active whether the knowledge base has it as active; a code of a concept since retired still means that concept
     */
    record Concept(String name, UUID id, boolean active) {

        /** The concept as a row of a report names it. */
        private String told() {
            return "\"" + name + "\" " + id + (active ? "" : ", not active");
        }
    }

    /** No knowledge base to ask. */
    CodeConcepts NONE = (system, code) -> List.of();

    /**
     * @param system the code's terminology, as the record names it
     * @param code   the code
     * @return the concepts the knowledge base identifies by that code of that terminology: none, one, or several, as
     *         where LOINC and the LOINC extension of SNOMED CT both have a concept for a code
     */
    List<Concept> of(String system, String code);

    /** A code with the name of its terminology, as a record gives them. */
    record Code(String system, String code) {

        /** The code as a questionnaire writes it, as {@code NCIt:C16210}. */
        String token() {
            return CdeRecord.token(system, code).orElse("");
        }

        private static void add(List<Code> codes, String system, String code) {
            Code one = new Code(CdeRecord.shown(system).strip(), CdeRecord.shown(code).replace(CdeRecord.PRIMARY, "").strip());
            if (!one.token().isEmpty() && !codes.contains(one)) {
                codes.add(one);
            }
        }
    }

    /** How LOINC writes the code of an answer: LA, digits, a hyphen and a check digit. */
    Pattern LOINC_ANSWER = Pattern.compile("LA\\d+-\\d");

    /**
     * How SNOMED CT writes the identifier of a concept: 6 to 18 digits, the two before the last being 00, or 10 for a
     * concept of an extension.
     */
    Pattern SNOMED_CONCEPT = Pattern.compile("[1-9]\\d{2,14}[01]0\\d");

    /**
     * The codes an answer has: of its meaning, then of its concept, and then, where the repository
     * hides its name, its permissible value when that has the form of a code itself: a LOINC answer
     * code, as LA33-6, or the SNOMED CT identifier of a concept, as 371908008. The repository hides
     * the terminology with the name, so only the form of the value says which it is.
     */
    static List<Code> codes(CdeRecord.Answer answer) {
        List<Code> codes = new ArrayList<>();
        Code.add(codes, answer.system(), answer.code());
        Code.add(codes, answer.conceptSource(), answer.conceptId());
        if (CdeRecord.hidden(answer.name())) {
            String value = answer.value().strip();
            if (LOINC_ANSWER.matcher(value).matches()) {
                Code.add(codes, "LOINC", value);
            } else if (SNOMED_CONCEPT.matcher(value).matches()) {
                Code.add(codes, "SNOMED CT", value);
            }
        }
        return codes;
    }

    /**
     * The name of an answer that the repository hides, from the first of its codes that names one concept. A code
     * that names several gives no name, since nothing says which of them is meant.
     */
    default Optional<String> hiddenName(CdeRecord.Answer answer) {
        if (!CdeRecord.hidden(answer.name())) {
            return Optional.empty();
        }
        return codes(answer).stream().map(code -> of(code.system(), code.code())).filter(concepts -> concepts.size() == 1)
                .map(concepts -> concepts.getFirst().name()).findFirst();
    }

    /** The fields whose items are answers. */
    List<String> ANSWERS = List.of("answers", "permissibleValues");

    /**
     * Looks every code of the records up and says in the report which have a concept and which
     * have none, a row to a code, with how many places of the records have it.
     *
     * @param records the record brought in and the records of the elements it asks
     * @param report  the report
     */
    default void report(List<CdeRecord> records, CdeExchangeReport report) {
        Map<String, Integer> places = new LinkedHashMap<>();
        Map<String, Code> codes = new LinkedHashMap<>();
        records.forEach(record -> walk(record.root(), "", code -> {
            places.merge(code.token(), 1, Integer::sum);
            codes.putIfAbsent(code.token(), code);
        }));
        codes.forEach((token, code) -> {
            List<Concept> concepts = of(code.system(), code.code());
            report.note(concepts.isEmpty() ? "no-concept" : "concept", token, places.get(token),
                    concepts.stream().map(Concept::told).collect(Collectors.joining("; ")));
        });
    }

    private static void walk(Node node, String field, Consumer<Code> each) {
        switch (node) {
            case Node.Val value -> { }
            case Node.Obj(Map<String, Node> fields) -> {
                if (ANSWERS.contains(field)) {
                    codes(CdeRecord.Answer.of(node)).forEach(each);
                } else if (field.equals("concepts")) {
                    List<Code> codes = new ArrayList<>();
                    Code.add(codes, node.text("origin"), node.text("originId"));
                    codes.forEach(each);
                }
                fields.forEach((name, value) -> walk(value, name, each));
            }
            case Node.Arr(List<Node> items) -> items.forEach(item -> walk(item, field, each));
        }
    }
}
