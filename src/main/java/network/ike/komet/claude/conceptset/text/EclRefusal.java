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
package network.ike.komet.claude.conceptset.text;

/**
 * Why a piece of Expression Constraint Language text is not read, or a tree not written, and
 * where (IKE-Network/ike-issues#1312; plan {@code notes/plan-2026-12-09-ecl-editor.adoc}).
 *
 * <p>Two kinds. Text that is not ECL is a fault of the text. A part of ECL the concept set
 * specification leaves out, a description filter for one, is read far enough to name it and is then
 * refused: {@link #leftOut()} tells the two apart. The message names the line and the column, so
 * a person or the model can go to the place.
 */
public final class EclRefusal extends RuntimeException {

    private final String reason;
    private final int offset;
    private final int line;
    private final int column;
    private final boolean leftOut;

    /**
     * A refusal at a place in a text.
     *
     * @param reason  what is wrong, a sentence with no place in it
     * @param text    the whole text being read
     * @param offset  where in the text, counted in characters from zero
     * @param leftOut whether the text is ECL that the concept set specification leaves out
     */
    public EclRefusal(String reason, String text, int offset, boolean leftOut) {
        this(reason, offset, lineOf(text, offset), columnOf(text, offset), leftOut);
    }

    /**
     * A refusal with no place: a tree that has no ECL text.
     *
     * @param reason what is wrong
     */
    public EclRefusal(String reason) {
        this(reason, -1, 0, 0, false);
    }

    private EclRefusal(String reason, int offset, int line, int column, boolean leftOut) {
        super(offset < 0 ? reason : reason + " (line " + line + ", column " + column + ")");
        this.reason = reason;
        this.offset = offset;
        this.line = line;
        this.column = column;
        this.leftOut = leftOut;
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < Math.min(offset, text.length()); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private static int columnOf(String text, int offset) {
        int end = Math.min(offset, text.length());
        return end - (text.lastIndexOf('\n', end - 1) + 1) + 1;
    }

    /** @return what is wrong, without the place */
    public String reason() {
        return reason;
    }

    /** @return where in the text, counted in characters from zero, or -1 when there is no place */
    public int offset() {
        return offset;
    }

    /** @return the line, counted from one, or zero when there is no place */
    public int line() {
        return line;
    }

    /** @return the column, counted from one, or zero when there is no place */
    public int column() {
        return column;
    }

    /** @return whether the text is ECL that the concept set specification leaves out */
    public boolean leftOut() {
        return leftOut;
    }
}
