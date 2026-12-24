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

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A record of the NIH CDE Repository as received, a data element or a form, with the readings the
 * exchange needs. The tree is the record; nothing here changes it.
 *
 * @param kind         a data element or a form
 * @param format       what it was read from
 * @param root         the record as received
 * @param unknownLists names that repeat in the XML and that NLM's schemas do not declare as lists
 */
record CdeRecord(Kind kind, Format format, Node root, List<String> unknownLists) {

    enum Kind { ELEMENT, FORM }

    enum Format { XML, JSON }

    /** What the repository writes in place of a LOINC name or code for a reader who is not signed in. */
    static final String HIDDEN = "Login to see the value.";

    /** Whether a text is the repository's placeholder. */
    static boolean hidden(String text) {
        return HIDDEN.equals(text.strip());
    }

    /** A text of the record; nothing where the repository hid it. */
    static String shown(String text) {
        return hidden(text) ? "" : text;
    }

    /** The identifier the repository names the record by. */
    String tinyId() {
        return root.text("tinyId");
    }

    /** The record's name: its first designation. */
    String name() {
        List<Node> designations = root.list("designations");
        return designations.isEmpty() ? "" : designations.getFirst().text("designation");
    }

    /** An element's preferred question text: the designation tagged so, when it has one. */
    Optional<String> questionText() {
        for (Node designation : root.list("designations")) {
            for (Node tag : designation.list("tags")) {
                if (tag instanceof Node.Val(String text, Node.Kind kind) && "Preferred Question Text".equals(text)) {
                    return Optional.of(designation.text("designation"));
                }
            }
        }
        return Optional.empty();
    }

    /** The record's first definition; empty when it has none. */
    String definition() {
        List<Node> definitions = root.list("definitions");
        return definitions.isEmpty() ? "" : definitions.getFirst().text("definition");
    }

    /** Who keeps the record. */
    String steward() {
        return root.text("stewardOrg", "name");
    }

    /** Whether NIH endorsed the record. */
    boolean endorsed() {
        return root.yes("nihEndorsed");
    }

    /**
     * The marks the repository puts on a form whose words belong to someone else: that it is
     * copyrighted ({@code isCopyrighted}), and that it is not to be drawn as a form
     * ({@code noRenderAllowed}). Each is named as a person reads it, with the record's field.
     */
    List<String> licenceMarks() {
        List<String> marks = new ArrayList<>();
        if (root.yes("isCopyrighted")) {
            marks.add("copyrighted (isCopyrighted)");
        }
        if (root.yes("noRenderAllowed")) {
            marks.add("not to be rendered (noRenderAllowed)");
        }
        return marks;
    }

    /** Where the record stands, as the forms written by hand say it: "Qualified, NIH-endorsed". */
    String status() {
        String status = root.text("registrationState", "registrationStatus");
        return endorsed() ? (status.isEmpty() ? "NIH-endorsed" : status + ", NIH-endorsed") : status;
    }

    /** When the record was last changed, when it says so. */
    Optional<Instant> updated() {
        return instant(root.text("updated"));
    }

    /** An element's kind of answer: Value List, Number, Text, Date and others. */
    String datatype() {
        return root.text("valueDomain", "datatype");
    }

    /** An element's unit of measure, as its record writes it. */
    String unit() {
        return root.text("valueDomain", "uom");
    }

    /** An element's permissible values. */
    List<Answer> values() {
        return root.list("valueDomain", "permissibleValues").stream().map(Answer::of).toList();
    }

    /** A form's sections and questions, in order. */
    List<Part> parts() {
        return parts(root);
    }

    private static List<Part> parts(Node within) {
        List<Part> parts = new ArrayList<>();
        for (Node node : within.list("formElements")) {
            String type = node.text("elementType");
            switch (type) {
                case "section" -> parts.add(new Section(node.text("label"), node.text("instructions", "value"), parts(node), node));
                case "question" -> {
                    Node question = node.at("question");
                    parts.add(new Question(node.text("label"), node.text("instructions", "value"),
                            question.text("cde", "tinyId"), question.text("cde", "name"), question.text("datatype"),
                            question.list("answers").stream().map(Answer::of).toList(),
                            question.list("cde", "permissibleValues").stream().map(Answer::of).toList(),
                            question.list("unitsOfMeasure"), node));
                }
                default -> parts.add(new Other(type, node));
            }
        }
        return parts;
    }

    /** A part of a form. */
    sealed interface Part permits Section, Question, Other {
        Node node();
    }

    /** A section: its label, its instructions and what is in it. */
    record Section(String label, String instructions, List<Part> parts, Node node) implements Part {
    }

    /**
     * A question of a form.
     *
     * @param label         the question as the form asks it
     * @param instructions  the form's instructions for it
     * @param elementId     the identifier of the element it asks
     * @param elementName   the element's name, as the form copied it
     * @param datatype      the kind of answer
     * @param answers       the answers the form offers
     * @param elementValues the element's whole answer list, as the form copied it
     * @param units         the units the form offers
     * @param node          the question as received
     */
    record Question(String label, String instructions, String elementId, String elementName, String datatype,
                    List<Answer> answers, List<Answer> elementValues, List<Node> units, Node node) implements Part {
    }

    /** A part that is neither a section nor a question, as a form inside a form. */
    record Other(String type, Node node) implements Part {
    }

    /**
     * One answer of a list: a permissible value and what it means.
     *
     * @param value         the permissible value
     * @param name          the name of its meaning
     * @param code          the code of its meaning
     * @param system        the code system of that code
     * @param conceptId     the concept, one code or several joined by colons
     * @param conceptSource the terminology of the concept
     * @param definition    the definition of its meaning
     * @param node          the answer as received
     */
    record Answer(String value, String name, String code, String system, String conceptId, String conceptSource,
                  String definition, Node node) {

        static Answer of(Node node) {
            return new Answer(node.text("permissibleValue"), node.text("valueMeaningName"), node.text("valueMeaningCode"),
                    node.text("codeSystemName"), node.text("conceptId"), node.text("conceptSource"),
                    node.text("valueMeaningDefinition"), node);
        }

        /** What a person reads: the name of the meaning, or the permissible value where no name is shown. */
        String label() {
            String shown = shown(name).strip();
            return shown.isEmpty() ? value.strip() : shown;
        }

        /** The code of the value's meaning, as {@code NCIt:C16210}; the concept's code where the meaning has none shown. */
        Optional<String> codeToken() {
            Optional<String> meaning = token(system, code);
            return meaning.isPresent() ? meaning : token(conceptSource, conceptId);
        }

        /** The concept's code, when it is another than the code of the meaning. */
        Optional<String> secondCode() {
            Optional<String> meaning = token(system, code);
            Optional<String> concept = token(conceptSource, conceptId);
            return meaning.isPresent() && concept.isPresent() && !meaning.equals(concept) ? concept : Optional.empty();
        }

        /** How many of the answer's texts the repository hid. */
        int hiddenFields() {
            int hiddenFields = 0;
            if (node instanceof Node.Obj(var fields)) {
                for (Node field : fields.values()) {
                    if (field instanceof Node.Val(String text, Node.Kind kind) && hidden(text)) {
                        hiddenFields++;
                    }
                }
            }
            return hiddenFields;
        }

        /** Whether a code carries the mark the repository puts on the primary concept of several. */
        boolean marksPrimary() {
            return code.contains(PRIMARY) || conceptId.contains(PRIMARY);
        }
    }

    /** The mark on the primary concept of a code of several parts. */
    static final String PRIMARY = "(Primary)";

    /** A code as the block writes it: the system's short name, a colon, and the code with the primary mark taken off. */
    static Optional<String> token(String system, String code) {
        String plain = shown(code).replace(PRIMARY, "").strip();
        String named = shown(system).strip();
        if (plain.isEmpty() || named.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(prefix(named) + ":" + plain);
    }

    /** The short name a code system is written by. Only the first four are known; any other keeps its letters and digits. */
    static String prefix(String system) {
        return switch (system) {
            case "NCI Thesaurus", "NCI", "NCIt" -> "NCIt";
            case "LOINC" -> "LOINC";
            case "UMLS" -> "UMLS";
            case "SNOMEDCT US", "SNOMED CT", "SNOMEDCT", "SNOMED" -> "SNOMEDCT";
            default -> system.replaceAll("[^A-Za-z0-9]+", "");
        };
    }

    private static final Pattern CLOCK =
            Pattern.compile("^\\w{3} (\\w{3} \\d{1,2} \\d{4} \\d{2}:\\d{2}:\\d{2}) GMT([+-]\\d{4})(?: \\(.*\\))?$");
    private static final DateTimeFormatter CLOCK_FORM = DateTimeFormatter.ofPattern("MMM d yyyy HH:mm:ss Z", Locale.ENGLISH);

    /**
     * A moment as the record writes it. The JSON, and the XML of a form, write ISO 8601. The XML of
     * an element writes a clock form with the name of a time zone, to the second.
     */
    static Optional<Instant> instant(String written) {
        String text = written.strip();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Instant.parse(text));
        } catch (DateTimeParseException notIso) {
            Matcher clock = CLOCK.matcher(text);
            if (clock.matches()) {
                try {
                    return Optional.of(OffsetDateTime.parse(clock.group(1) + " " + clock.group(2), CLOCK_FORM).toInstant());
                } catch (DateTimeParseException notClock) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    }
}
