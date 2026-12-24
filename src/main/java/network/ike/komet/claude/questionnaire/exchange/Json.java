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

/**
 * A reader of JSON into {@link Node}. A number keeps the text it was written with, so a record can
 * be written back as it was received. The JDK has no JSON reader, and this scratch code has no
 * dependency.
 */
final class Json {

    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    /** Reads one JSON value; throws {@link IllegalArgumentException} with the place of a fault. */
    static Node parse(String text) {
        Json reader = new Json(text);
        reader.space();
        Node value = reader.value();
        reader.space();
        if (reader.at != text.length()) {
            throw reader.fault("text after the value");
        }
        return value;
    }

    private Node value() {
        if (at >= text.length()) {
            throw fault("the text ends where a value is expected");
        }
        char c = text.charAt(at);
        return switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> new Node.Val(string(), Node.Kind.TEXT);
            case 't' -> word("true", Node.Kind.BOOLEAN);
            case 'f' -> word("false", Node.Kind.BOOLEAN);
            case 'n' -> word("null", Node.Kind.NULL);
            default -> number();
        };
    }

    private Node object() {
        Map<String, Node> fields = new LinkedHashMap<>();
        at++;
        space();
        if (peek('}')) {
            at++;
            return new Node.Obj(fields);
        }
        while (true) {
            space();
            if (!peek('"')) {
                throw fault("a field name is expected");
            }
            String name = string();
            space();
            expect(':');
            space();
            fields.put(name, value());
            space();
            if (peek(',')) {
                at++;
            } else {
                expect('}');
                return new Node.Obj(fields);
            }
        }
    }

    private Node array() {
        List<Node> items = new ArrayList<>();
        at++;
        space();
        if (peek(']')) {
            at++;
            return new Node.Arr(items);
        }
        while (true) {
            space();
            items.add(value());
            space();
            if (peek(',')) {
                at++;
            } else {
                expect(']');
                return new Node.Arr(items);
            }
        }
    }

    private String string() {
        StringBuilder read = new StringBuilder();
        at++;
        while (true) {
            if (at >= text.length()) {
                throw fault("a text is not closed");
            }
            char c = text.charAt(at++);
            if (c == '"') {
                return read.toString();
            }
            if (c != '\\') {
                read.append(c);
                continue;
            }
            char escaped = text.charAt(at++);
            switch (escaped) {
                case 'n' -> read.append('\n');
                case 't' -> read.append('\t');
                case 'r' -> read.append('\r');
                case 'b' -> read.append('\b');
                case 'f' -> read.append('\f');
                case 'u' -> {
                    read.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                    at += 4;
                }
                default -> read.append(escaped);
            }
        }
    }

    private Node word(String word, Node.Kind kind) {
        if (!text.startsWith(word, at)) {
            throw fault("not a value");
        }
        at += word.length();
        return new Node.Val(kind == Node.Kind.NULL ? "" : word, kind);
    }

    private Node number() {
        int start = at;
        while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) {
            at++;
        }
        if (start == at) {
            throw fault("not a value");
        }
        return new Node.Val(text.substring(start, at), Node.Kind.NUMBER);
    }

    private void space() {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
    }

    private boolean peek(char c) {
        return at < text.length() && text.charAt(at) == c;
    }

    private void expect(char c) {
        if (!peek(c)) {
            throw fault("'" + c + "' is expected");
        }
        at++;
    }

    private IllegalArgumentException fault(String what) {
        return new IllegalArgumentException("JSON, character " + at + ": " + what);
    }
}
