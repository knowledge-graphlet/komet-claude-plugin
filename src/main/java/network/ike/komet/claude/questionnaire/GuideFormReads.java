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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a {@code questionnaire} block for the export of an HL7 guide: what of its form FHIR's
 * Questionnaire has a place for. The block is read by {@link QuestionnaireText}, as everywhere
 * else in Komet.
 */
public final class GuideFormReads implements GuideFormReader {

    /** A concept as a block writes it, {@code k:Kilogram[kg] @id=258683005}: its label and its identifier. */
    private static final Pattern CONCEPT = Pattern.compile("^k:[^\\[\\s]+\\[([^\\]]*)\\](?:\\s*@id=(\\S+))?");

    /** Public no-arg constructor required by {@link java.util.ServiceLoader}. */
    public GuideFormReads() {
    }

    @Override
    public String style() {
        return QuestionnaireText.STYLE;
    }

    @Override
    public Form read(String content) {
        QuestionnaireText.Form form = QuestionnaireText.parse(content);
        List<Item> items = new ArrayList<>();
        for (QuestionnaireText.Item item : form.items()) {
            items.add(switch (item) {
                case QuestionnaireText.Entry entry -> question(entry, form);
                case QuestionnaireText.Group group -> new Group(group.label(), elements(form, group.element()),
                        group.entries().stream().map(entry -> question(entry, form)).toList());
            });
        }
        return new Form(form.title(), form.source().orElse(""), items, form.problems());
    }

    private static Question question(QuestionnaireText.Entry entry, QuestionnaireText.Form form) {
        return switch (entry.answering()) {
            case QuestionnaireText.Choices offered -> new Question(entry.id(), entry.label(), elements(form, entry.element(), offered.element()),
                    entry.code().orElse(""), offered.list().orElse(""),
                    offered.choices().stream().map(choice -> new Choice(choice.label(), choice.code().orElse(""))).toList(), null, entry.line());
            case QuestionnaireText.Quantity quantity -> new Question(entry.id(), entry.label(), elements(form, entry.element()),
                    entry.code().orElse(""), "", List.of(), unit(quantity.unit()), entry.line());
        };
    }

    /** The data elements named, each once, with the name the form states for it. */
    @SafeVarargs
    private static List<Element> elements(QuestionnaireText.Form form, Optional<String>... named) {
        Set<String> references = new LinkedHashSet<>();
        for (Optional<String> one : named) {
            one.ifPresent(references::add);
        }
        return references.stream().map(reference -> new Element(reference, form.element(reference).map(QuestionnaireText.Element::name).orElse(""))).toList();
    }

    private static Unit unit(String written) {
        Matcher concept = CONCEPT.matcher(written.strip());
        if (!concept.find()) {
            return new Unit("", "", written.strip());
        }
        String id = concept.group(2) == null ? "" : concept.group(2);
        return new Unit(id.isEmpty() ? "" : id.matches("\\d+") ? "sctid" : "uuid", id, concept.group(1).strip());
    }
}
