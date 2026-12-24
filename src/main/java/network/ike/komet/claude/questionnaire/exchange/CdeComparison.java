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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Compares a record of the NIH CDE Repository as it was received with the same record as the
 * repository gives it later, and lists what differs. Neither record is changed.
 *
 * <p>The two may come in different forms, the one received as XML and the later one as JSON, so
 * what only the form decides is no difference:
 * <ul>
 *   <li>a field that is absent, empty, or an empty list or object in one and not in the other, and
 *       a field that is absent in one and {@code false} in the other;</li>
 *   <li>a date written in two ways, compared to the second;</li>
 *   <li>the order of the fields of an object.</li>
 * </ul>
 * Nor is what the repository keeps for itself: how often a record was read ({@code views}), its
 * internal identifiers ({@code _id}, {@code __v}), and its own account of a change ({@code history},
 * {@code updated}, {@code updatedBy}, {@code imported}). When the repository says that a record was
 * last changed is given apart, as {@link CdeRecord#updated()} reads it.
 *
 * <p>The order of a list is a difference only where a person sees it: the questions and sections of
 * a form, and the answers of a question. It is then one difference, however many items moved.
 *
 * <p>A text that the repository hides from a reader who is not signed in ({@link CdeRecord#HIDDEN})
 * says nothing about the text behind it, so a field hidden in either record is counted as not
 * compared, and is no difference.
 */
final class CdeComparison {

    /**
     * One difference.
     *
     * @param what     what differs, as a person reads it: the status, a definition, a question added
     * @param place    where in the record, as the question or the answer it is in; empty for the record itself
     * @param received what the record as received has; empty when it has nothing there
     * @param now      what the repository has; empty when it has nothing there
     */
    record Difference(String what, String place, String received, String now) {

        /** @return the place and the two texts, as the end of a line that begins with {@link #what()} */
        String detail() {
            String texts = received.isEmpty() ? "now " + quoted(now)
                    : now.isEmpty() ? "received " + quoted(received) : "received " + quoted(received) + ", now " + quoted(now);
            return place.isEmpty() ? texts : received.isEmpty() && now.isEmpty() ? place : place + ": " + texts;
        }
    }

    /**
     * What a comparison of one record found.
     *
     * @param differences what differs, in the order of the record's fields
     * @param hidden      how many fields were not compared because the repository hides them
     */
    record Found(List<Difference> differences, int hidden) {
        Found {
            differences = List.copyOf(differences);
        }
    }

    /** What the repository keeps for itself, wherever it stands in a record. */
    private static final Set<String> NOT_COMPARED = Set.of("_id", "__v", "views", "history", "updated", "updatedBy", "imported");

    /** The lists whose order a person sees. */
    private static final Set<String> ORDERED = Set.of("formElements", "answers", "permissibleValues");

    /** How an item of a list is known among the others: the fields that name it, together. */
    private static final Map<String, List<List<String>>> NAMED_BY = Map.of(
            "designations", List.of(List.of("designation")),
            "definitions", List.of(List.of("definition")),
            "ids", List.of(List.of("source"), List.of("id")),
            "properties", List.of(List.of("source"), List.of("key")),
            "classification", List.of(List.of("stewardOrg", "name")),
            "elements", List.of(List.of("name")),
            "concepts", List.of(List.of("origin"), List.of("originId")),
            "sources", List.of(List.of("sourceName")));

    /** How an answer is known, one field after another: an answer with another permissible value is found by its concept. */
    private static final List<String> ANSWER_NAMED_BY = List.of("permissibleValue", "conceptId", "valueMeaningCode", "valueMeaningName");

    /** What a field is called for a person; a field that is not here is called by the repository's name for it. */
    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry("designations", "a name of the record"),
            Map.entry("designations.designation", "a name of the record"),
            Map.entry("definitions", "a definition"),
            Map.entry("definitions.definition", "a definition"),
            Map.entry("stewardOrg.name", "the steward"),
            Map.entry("registrationState.registrationStatus", "the status"),
            Map.entry("nihEndorsed", "whether NIH endorses the record"),
            Map.entry("archived", "whether the record is archived"),
            Map.entry("isCopyrighted", "whether the record is marked as copyrighted"),
            Map.entry("noRenderAllowed", "whether the record is marked as not to be rendered"),
            Map.entry("changeNote", "the note on the last change"),
            Map.entry("valueDomain.datatype", "the kind of answer"),
            Map.entry("valueDomain.uom", "the unit"),
            Map.entry("valueDomain.permissibleValues", "an answer"),
            Map.entry("question.answers", "an answer"),
            Map.entry("question.cde.permissibleValues", "an answer in the form's copy of the element"),
            Map.entry("permissibleValue", "the permissible value of an answer"),
            Map.entry("valueMeaningName", "the name of an answer"),
            Map.entry("valueMeaningCode", "the code of an answer"),
            Map.entry("valueMeaningDefinition", "the definition of an answer"),
            Map.entry("codeSystemName", "the code system of an answer"),
            Map.entry("conceptId", "the concept of an answer"),
            Map.entry("label", "the text of a question or a section"),
            Map.entry("instructions.value", "the instructions of a question or a section"),
            Map.entry("skipLogic.condition", "the condition a question is asked on"),
            Map.entry("question.datatype", "the kind of answer to a question"));

    private final List<Difference> differences = new ArrayList<>();
    private int hidden;

    private CdeComparison() {
    }

    /**
     * Compares two readings of one record.
     *
     * @param received the record as received
     * @param now      the record as the repository gives it now
     * @return what differs
     */
    static Found between(CdeRecord received, CdeRecord now) {
        CdeComparison comparison = new CdeComparison();
        comparison.compare(received.root(), now.root(), "", "");
        return new Found(comparison.differences, comparison.hidden);
    }

    private void compare(Node received, Node now, String path, String place) {
        if (hidden(received) || hidden(now)) {
            hidden++;
            return;
        }
        if (nothing(received) && nothing(now)) {
            return;
        }
        if (received instanceof Node.Arr || now instanceof Node.Arr) {
            lists(items(received), items(now), path, place);
        } else if (received instanceof Node.Obj(Map<String, Node> one) && now instanceof Node.Obj(Map<String, Node> other)) {
            Set<String> names = new LinkedHashSet<>(one.keySet());
            names.addAll(other.keySet());
            for (String name : names) {
                if (!NOT_COMPARED.contains(name)) {
                    compare(one.getOrDefault(name, Node.NONE), other.getOrDefault(name, Node.NONE), path.isEmpty() ? name : path + "." + name, place);
                }
            }
        } else if (!(received instanceof Node.Val(String one, Node.Kind kind) && now instanceof Node.Val(String other, Node.Kind otherKind)
                && same(one, other))) {
            differences.add(new Difference(called(path), place, text(received), text(now)));
        }
    }

    private static boolean hidden(Node node) {
        return node instanceof Node.Val(String text, Node.Kind kind) && CdeRecord.hidden(text);
    }

    /** Whether a value says nothing: nothing is in it, or it is the boolean false, as a field that is absent. */
    private static boolean nothing(Node node) {
        return node.isEmpty() || node instanceof Node.Val(String text, Node.Kind kind) && "false".equals(text);
    }

    private static List<Node> items(Node node) {
        return switch (node) {
            case Node.Arr(List<Node> items) -> items;
            case Node one when nothing(one) -> List.of();
            default -> List.of(node);
        };
    }

    /** Whether two texts are one: letter for letter, or as two numbers, or as two ways to write one moment. */
    private static boolean same(String one, String other) {
        if (one.equals(other)) {
            return true;
        }
        Optional<Instant> first = CdeRecord.instant(one);
        Optional<Instant> second = CdeRecord.instant(other);
        if (first.isPresent() && second.isPresent()) {
            return first.get().truncatedTo(ChronoUnit.SECONDS).equals(second.get().truncatedTo(ChronoUnit.SECONDS));
        }
        try {
            return new BigDecimal(one.strip()).compareTo(new BigDecimal(other.strip())) == 0;
        } catch (NumberFormatException notNumbers) {
            return false;
        }
    }

    // ---- lists ----------------------------------------------------------------------------------

    /**
     * Compares two lists. An item is paired with the item of the same name; items with one name,
     * as a question a form asks twice, are paired in their order. Where one item is then left on
     * each side, the two are one item with a new name, as a definition in other words. Two parts
     * of a form are never paired so: a question that asks another element is another question.
     */
    private void lists(List<Node> received, List<Node> now, String path, String place) {
        String list = path.substring(path.lastIndexOf('.') + 1);
        int[] pair = new int[received.size()];
        Arrays.fill(pair, -1);
        boolean[] taken = new boolean[now.size()];
        for (Function<Node, String> name : names(list)) {
            Map<String, Deque<Integer>> places = new HashMap<>();
            for (int j = 0; j < taken.length; j++) {
                if (!taken[j]) {
                    places.computeIfAbsent(name.apply(now.get(j)), each -> new ArrayDeque<>()).add(j);
                }
            }
            for (int i = 0; i < pair.length; i++) {
                String named = name.apply(received.get(i));
                if (pair[i] < 0 && !named.isBlank() && places.getOrDefault(named, new ArrayDeque<>()).pollFirst() instanceof Integer found) {
                    pair[i] = found;
                    taken[found] = true;
                }
            }
        }
        List<Integer> left = new ArrayList<>();
        List<Integer> added = new ArrayList<>();
        for (int i = 0; i < pair.length; i++) {
            if (pair[i] < 0) {
                left.add(i);
            }
        }
        for (int j = 0; j < taken.length; j++) {
            if (!taken[j]) {
                added.add(j);
            }
        }
        if (left.size() == 1 && added.size() == 1 && !"formElements".equals(list)) {
            pair[left.getFirst()] = added.removeFirst();
        }

        int before = -1;
        boolean moved = false;
        for (int i = 0; i < pair.length; i++) {
            Node item = received.get(i);
            if (pair[i] < 0) {
                differences.add(one(list, path, place, item, true));
                continue;
            }
            moved |= pair[i] < before;
            before = pair[i];
            // a question, a section and an answer are places of their own; what is in them is named from there
            boolean ofItsOwn = ORDERED.contains(list);
            compare(item, now.get(pair[i]), ofItsOwn ? "" : path, ofItsOwn ? within(place, title(list, item)) : place);
        }
        for (int j : added) {
            differences.add(one(list, path, place, now.get(j), false));
        }
        if (moved && ORDERED.contains(list)) {
            differences.add(new Difference("formElements".equals(list) ? "the order of the questions and sections" : "the order of the answers",
                    place.isEmpty() ? "in the record" : place, "", ""));
        }
    }

    /** An item that only one of the records has. A question and a section are places of the record, so what is said of one is where it is. */
    private static Difference one(String list, String path, String place, Node item, boolean received) {
        String done = received ? " taken out" : " added";
        String title = title(list, item);
        if ("formElements".equals(list)) {
            return new Difference("question".equals(item.text("elementType")) ? "a question" + done : "a section or a form" + done, within(place, title), "", "");
        }
        return new Difference(called(path) + done, place, received ? title : "", received ? "" : title);
    }

    /** The ways an item of a list is known, tried one after another; a blank name names nothing. */
    private static List<Function<Node, String>> names(String list) {
        return switch (list) {
            case "formElements" -> List.of(item -> {
                String element = item.text("question", "cde", "tinyId");
                return item.text("elementType") + "\n" + (element.isEmpty() ? item.text("label") : element);
            });
            case "answers", "permissibleValues" -> ANSWER_NAMED_BY.stream()
                    .<Function<Node, String>>map(field -> item -> CdeRecord.shown(item.text(field))).toList();
            default -> List.of(item -> {
                StringBuilder name = new StringBuilder();
                if (item instanceof Node.Obj) {
                    NAMED_BY.getOrDefault(list, List.of()).forEach(path -> name.append(item.text(path.toArray(String[]::new))).append('\n'));
                }
                return name.isEmpty() || name.toString().isBlank() ? whole(item) : name.toString();
            });
        };
    }

    private static String whole(Node item) {
        StringBuilder whole = new StringBuilder();
        walk(item, "", (path, text) -> whole.append(path).append('=').append(text).append('\n'));
        return whole.toString();
    }

    /** Every text of an item that is compared, with the path to it, the fields of an object in the order of their names. */
    private static void walk(Node node, String path, BiConsumer<String, String> each) {
        switch (node) {
            case Node.Val(String text, Node.Kind kind) -> {
                if (!nothing(node)) {
                    each.accept(path, CdeRecord.instant(text).map(at -> at.truncatedTo(ChronoUnit.SECONDS).toString()).orElse(text));
                }
            }
            case Node.Arr(List<Node> items) -> items.forEach(item -> walk(item, path + "[]", each));
            case Node.Obj(Map<String, Node> fields) -> fields.keySet().stream().filter(name -> !NOT_COMPARED.contains(name)).sorted()
                    .forEach(name -> walk(fields.get(name), path + "." + name, each));
        }
    }

    // ---- words ----------------------------------------------------------------------------------

    /** An item of a list as a person knows it. */
    private static String title(String list, Node item) {
        if ("formElements".equals(list)) {
            String element = item.text("question", "cde", "tinyId");
            String kind = item.text("elementType");
            return (kind.isEmpty() ? "a part" : kind) + " \"" + CdeToQuestionnaire.oneLine(item.text("label")) + "\""
                    + (element.isEmpty() ? "" : " " + CdeToQuestionnaire.REGISTRY + element);
        }
        if (ORDERED.contains(list)) {
            return CdeRecord.Answer.of(item).label();
        }
        return text(item);
    }

    private static String within(String place, String title) {
        return place.isEmpty() ? title : place + ", " + title;
    }

    /** A value as one line: a text as it is, and an object or a list as its texts, one after another. */
    private static String text(Node node) {
        if (node instanceof Node.Val(String text, Node.Kind kind)) {
            return text;
        }
        List<String> texts = new ArrayList<>();
        walk(node, "", (path, text) -> texts.add(text));
        return String.join(", ", texts);
    }

    private static String called(String path) {
        String words = WORDS.get(path);
        return words != null ? words : path.isEmpty() ? "the record" : "the field " + path;
    }

    /** The longest text a difference gives whole. */
    private static final int LONGEST = 160;

    private static String quoted(String text) {
        String line = CdeToQuestionnaire.oneLine(text);
        return "\"" + (line.length() <= LONGEST ? line : line.substring(0, LONGEST).stripTrailing() + "\u2026") + "\"";
    }
}
