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
package network.ike.komet.claude.block;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A text that is quoted for a block is read back as it was, whatever the text has in it. */
class TokensTest {

    /** The text is written with its quotation marks as expected, and read back as it was. */
    private static void assertQuotedAndReadBack(String text, String quoted) {
        assertEquals(quoted, Tokens.quote(text));
        assertEquals(text, Tokens.unquote(quoted));
        assertEquals(text, Tokens.unquote(Tokens.quote(text)));
    }

    @Test
    @DisplayName("A backslash before the letter n is read back as a backslash and an n, not as a line break")
    void backslashBeforeTheLetterN() {
        assertQuotedAndReadBack("C:\\new folder", "\"C:\\\\new folder\"");
        assertQuotedAndReadBack("\\n", "\"\\\\n\"");
    }

    @Test
    @DisplayName("A backslash before a quotation mark is read back as both")
    void backslashBeforeAQuotationMark() {
        assertQuotedAndReadBack("a \\\"quoted\\\" word", "\"a \\\\\\\"quoted\\\\\\\" word\"");
        assertQuotedAndReadBack("\\\"", "\"\\\\\\\"\"");
    }

    @Test
    @DisplayName("Two backslashes are read back as two, alone and before the letter n")
    void twoBackslashes() {
        assertQuotedAndReadBack("\\\\", "\"\\\\\\\\\"");
        assertQuotedAndReadBack("\\\\server\\share", "\"\\\\\\\\server\\\\share\"");
        assertQuotedAndReadBack("\\\\n", "\"\\\\\\\\n\"");
    }

    @Test
    @DisplayName("A line break is written as a backslash and an n, and read back as a line break")
    void lineBreak() {
        assertQuotedAndReadBack("two\nlines", "\"two\\nlines\"");
        assertQuotedAndReadBack("a backslash\\\nthen a line break", "\"a backslash\\\\\\nthen a line break\"");
        assertQuotedAndReadBack("\n\\n\n", "\"\\n\\\\n\\n\"");
    }

    @Test
    @DisplayName("A backslash at the end is read back as a backslash")
    void backslashAtTheEnd() {
        assertQuotedAndReadBack("C:\\", "\"C:\\\\\"");
        assertQuotedAndReadBack("\\", "\"\\\\\"");
    }

    @Test
    @DisplayName("An empty text is read back as an empty text")
    void emptyText() {
        assertQuotedAndReadBack("", "\"\"");
    }

    @Test
    @DisplayName("A text with no backslash, quotation mark or line break is read back as it was")
    void plainText() {
        assertQuotedAndReadBack("a plain text", "\"a plain text\"");
        assertQuotedAndReadBack(" spaces at both ends ", "\" spaces at both ends \"");
    }

    @Test
    @DisplayName("A quotation mark is written with a backslash before it, and read back without it")
    void quotationMark() {
        assertQuotedAndReadBack("a \"quoted\" word", "\"a \\\"quoted\\\" word\"");
        assertQuotedAndReadBack("\"", "\"\\\"\"");
    }

    @Test
    @DisplayName("In a text an author wrote, a backslash before any other character, and one at the end, stay as they are")
    void backslashThatEscapesNothing() {
        assertEquals("a\\tb", Tokens.unquote("\"a\\tb\""));
        assertEquals("50\\% of", Tokens.unquote("\"50\\% of\""));
        assertEquals("ends with one\\", Tokens.unquote("ends with one\\"));
        assertEquals("\\", Tokens.unquote("\\"));
    }

    @Test
    @DisplayName("A text an author wrote without quotation marks is read with the same escapes")
    void textWithoutQuotationMarks() {
        assertEquals("plain", Tokens.unquote("plain"));
        assertEquals("plain", Tokens.unquote("  plain  "));
        assertEquals("two\nlines", Tokens.unquote("two\\nlines"));
        assertEquals("C:\\new folder", Tokens.unquote("C:\\\\new folder"));
        assertEquals("a \"quoted\" word", Tokens.unquote("a \\\"quoted\\\" word"));
    }

    @Test
    @DisplayName("Every text of up to seven characters from a backslash, an n, a quotation mark, a line break, a letter and a space is read back as it was")
    void everyShortTextIsReadBack() {
        char[] alphabet = {'\\', 'n', '"', '\n', 'a', ' '};
        List<String> texts = new ArrayList<>(List.of(""));
        int from = 0;
        for (int length = 1; length <= 7; length++) {
            int to = texts.size();
            for (int i = from; i < to; i++) {
                for (char c : alphabet) {
                    texts.add(texts.get(i) + c);
                }
            }
            from = to;
        }
        assertEquals(335_923, texts.size());
        for (String text : texts) {
            String quoted = Tokens.quote(text);
            assertEquals(text, Tokens.unquote(quoted), () -> "written as " + quoted);
        }
    }
}
