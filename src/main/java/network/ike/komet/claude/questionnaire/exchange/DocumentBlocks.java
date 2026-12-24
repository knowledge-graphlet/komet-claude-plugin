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

import network.ike.komet.claude.questionnaire.QuestionnaireText;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The questionnaire blocks of an IKE Document, found in its AsciiDoc text: a line
 * {@code [questionnaire, id=name]}, a delimiter of hyphens, the block's lines, and the same
 * delimiter again. The header's attributes are an AsciiDoc header's, so the document's header
 * attributes are read here too.
 */
public final class DocumentBlocks {

    private DocumentBlocks() {
    }

    /**
     * A questionnaire block of an IKE Document.
     *
     * @param id   the block's id; empty when its header names none
     * @param text the lines between the two delimiters, each ending with a line break
     */
    public record Found(String id, String text) {
    }

    private static final Pattern DELIMITER = Pattern.compile("^-{2,}$");
    private static final Pattern BLOCK_ID = Pattern.compile("\\bid=([A-Za-z0-9_.-]+)");
    private static final Pattern ATTRIBUTE = Pattern.compile("^:([A-Za-z0-9_-]+):\\s*(.*)$");

    /**
     * @param document an IKE Document's text
     * @return its questionnaire blocks, in order
     */
    public static List<Found> blocks(String document) {
        List<Found> found = new ArrayList<>();
        String[] lines = document.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (!opens(lines, i)) {
                continue;
            }
            String delimiter = lines[i + 1].strip();
            StringBuilder text = new StringBuilder();
            int close = i + 2;
            while (close < lines.length && !lines[close].strip().equals(delimiter)) {
                text.append(lines[close]).append('\n');
                close++;
            }
            Matcher id = BLOCK_ID.matcher(lines[i].strip());
            found.add(new Found(id.find() ? id.group(1) : "", text.toString()));
            i = close;
        }
        return found;
    }

    /**
     * @param document an IKE Document's text
     * @param which    the place of a questionnaire block among the document's, from zero
     * @param text     the block's new lines, each ending with a line break
     * @return the document with that block's lines replaced
     */
    public static String withBlock(String document, int which, String text) {
        String[] lines = document.split("\n", -1);
        StringBuilder out = new StringBuilder();
        int block = -1;
        for (int i = 0; i < lines.length; i++) {
            if (opens(lines, i) && ++block == which) {
                String delimiter = lines[i + 1].strip();
                out.append(lines[i]).append('\n').append(lines[i + 1]).append('\n').append(text);
                int close = i + 2;
                while (close < lines.length && !lines[close].strip().equals(delimiter)) {
                    close++;
                }
                i = close - 1;
                continue;
            }
            out.append(lines[i]);
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out.toString();
    }

    /**
     * @param document an IKE Document's text
     * @param name     the name of an attribute of its header, as {@code cde-record}
     * @return the attribute's value; empty when the header has no such attribute
     */
    public static Optional<String> attribute(String document, String name) {
        boolean first = true;
        for (String line : document.split("\n", -1)) {
            if (first) {
                first = false;
                if (line.startsWith("= ")) {
                    continue;
                }
            }
            if (line.isBlank()) {
                break;                                           // the header ends at the first blank line
            }
            Matcher attribute = ATTRIBUTE.matcher(line.strip());
            if (attribute.matches() && attribute.group(1).equals(name)) {
                return Optional.of(attribute.group(2).strip());
            }
        }
        return Optional.empty();
    }

    /** Whether a questionnaire block opens at a line: its header, with a delimiter on the next line. */
    private static boolean opens(String[] lines, int at) {
        String header = lines[at].strip();
        if (!header.startsWith("[") || !header.endsWith("]") || at + 1 >= lines.length) {
            return false;
        }
        return QuestionnaireText.isTagged(header.substring(1, header.length() - 1)) && DELIMITER.matcher(lines[at + 1].strip()).matches();
    }
}
