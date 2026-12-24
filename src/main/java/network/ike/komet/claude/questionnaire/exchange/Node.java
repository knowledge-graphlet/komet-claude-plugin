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

import java.util.List;
import java.util.Map;

/**
 * One value of a repository record as received: an object, a list or a text. The XML reader and
 * the JSON reader both build this tree, so everything after them reads one model, and the writer
 * of stage 2 can start from the record exactly as it came.
 */
sealed interface Node permits Node.Obj, Node.Arr, Node.Val {

    /** What a text was in the source. XML has only TEXT and EMPTY. */
    enum Kind { TEXT, NUMBER, BOOLEAN, NULL, EMPTY }

    /** An object: its fields in the order received. */
    record Obj(Map<String, Node> fields) implements Node {
    }

    /** A list. */
    record Arr(List<Node> items) implements Node {
    }

    /** A text, a number or a boolean, as written in the source. */
    record Val(String text, Kind kind) implements Node {
    }

    /** What a path that leads nowhere gives. */
    Node NONE = new Val("", Kind.NULL);

    /** The value at a path of field names; {@link #NONE} when the path leads nowhere. */
    default Node at(String... path) {
        Node here = this;
        for (String name : path) {
            here = here instanceof Obj(Map<String, Node> fields) ? fields.getOrDefault(name, NONE) : NONE;
        }
        return here;
    }

    /** The text at a path; empty when there is none. */
    default String text(String... path) {
        return at(path) instanceof Val(String text, Kind kind) ? text : "";
    }

    /** The items of the list at a path; a single value is a list of one, and nothing is no items. */
    default List<Node> list(String... path) {
        Node found = at(path);
        return switch (found) {
            case Arr(List<Node> items) -> items;
            case Val value when value.kind() == Kind.NULL || value.kind() == Kind.EMPTY -> List.of();
            default -> List.of(found);
        };
    }

    /** Whether the value at a path is the boolean true. */
    default boolean yes(String... path) {
        return "true".equals(text(path));
    }

    /** A copy that can be changed without changing this: every object and list of it is made again. */
    default Node copy() {
        return switch (this) {
            case Val value -> value;
            case Arr(List<Node> items) -> {
                List<Node> copies = new java.util.ArrayList<>();
                items.forEach(item -> copies.add(item.copy()));
                yield new Arr(copies);
            }
            case Obj(Map<String, Node> fields) -> {
                Map<String, Node> copies = new java.util.LinkedHashMap<>();
                fields.forEach((name, value) -> copies.put(name, value.copy()));
                yield new Obj(copies);
            }
        };
    }

    /** Whether nothing is in it: no text, no items, or an object whose every field is empty. */
    default boolean isEmpty() {
        return switch (this) {
            case Val(String text, Kind kind) -> kind == Kind.NULL || kind == Kind.EMPTY || text.isEmpty();
            case Arr(List<Node> items) -> items.stream().allMatch(Node::isEmpty);
            case Obj(Map<String, Node> fields) -> fields.values().stream().allMatch(Node::isEmpty);
        };
    }
}
