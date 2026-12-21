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

import network.ike.komet.claude.block.BlockLines;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.EntryValue;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Settled;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The text of a {@code questionnaire-answers} block: one set of answers to a questionnaire that
 * another block states, in the same document or in another one.
 *
 * <p>A {@code questionnaire} block may keep its answers in its own text, and then the form and
 * one set of answers are one block. This block keeps a set of answers apart from the form: the
 * form is a model in one document, and each set of answers to it, with the ANF statements those
 * answers state, is in a document of its own. The block names the questionnaire it answers by the
 * public id of the questionnaire's document, the id an include names a document by, and by the
 * questionnaire block's {@code id=} within that document:
 *
 * <pre>
 * [questionnaire-answers, id=first-patient]
 * ----
 * questionnaire: "COVID-19 complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications
 *   subject_of_record = k:FirstPatient[The first patient] @id=…
 *   entry: bleeding
 *     answer = Yes
 *   entry: mis
 *     answer = Yes
 *     follow_up = mis-c No
 * ----
 * </pre>
 *
 * The first line names the questionnaire: its title, as a person reads it, the document's public
 * id and the block's name. A set of answers to a questionnaire of its own document leaves
 * {@code document=} out. A value line beneath it is a field every statement of the set has, such
 * as whose answers they are, and it stands over the same field of the form. An {@code entry:}
 * names an entry of the questionnaire and contains the answer given to it, and the answers given to
 * the follow-up questions that answer raised, as a {@code questionnaire} block writes them.
 *
 * <p>The answers are read against the questionnaire as it now is ({@link #merge}): the
 * questionnaire's text, its own answers taken out and this set's put in, is a questionnaire's
 * content, which is read, drawn and written as any other. An answer to an entry the questionnaire
 * no longer has is kept in the set's text and states nothing.
 */
public final class QuestionnaireAnswers {

    /** The style of the block. */
    public static final String STYLE = "questionnaire-answers";

    /** The word of the first line, which names the questionnaire answered. */
    public static final String QUESTIONNAIRE = "questionnaire";

    /** The attribute that names the questionnaire's document, by its public id. */
    public static final String DOCUMENT = "document";

    /** The attribute that names the questionnaire's block within its document, by its {@code id=}. */
    public static final String BLOCK = "block";

    /** The word of a part that contains the answers given to one entry. */
    public static final String ENTRY = "entry";

    /** How an include names a document by its public id, which {@code document=} may write as well. */
    private static final String BY_PUBLIC_ID = "k:uuid=";

    private QuestionnaireAnswers() {
    }

    /**
     * The answer given to one follow-up question.
     *
     * @param name   the name of the statement the question is about
     * @param answer the answer
     */
    public record Settling(String name, Settled answer) {
    }

    /**
     * The answers given to one entry.
     *
     * @param entry    the entry's name in its questionnaire
     * @param answer   the answer given; empty when the part contains none
     * @param followed the answers given to the follow-up questions the answer raised, in the order written
     */
    public record Given(String entry, Optional<String> answer, List<Settling> followed) {
        /** Copies the follow-up answers. */
        public Given {
            followed = List.copyOf(followed);
        }
    }

    /**
     * One set of answers to a questionnaire.
     *
     * @param title    the questionnaire's title, as the set's first line writes it for a person
     * @param document the public id of the questionnaire's document; empty for a questionnaire of
     *                 the set's own document
     * @param block    the name of the questionnaire's block within its document; empty when the
     *                 first line names none
     * @param fields   the fields every statement of the set has, in the order written
     * @param given    the answers, in the order written
     * @param problems what could not be read, each naming its line
     */
    public record Answers(String title, Optional<UUID> document, String block, List<Field> fields, List<Given> given,
                          List<String> problems) {
        /** Copies the fields, the answers and the problems. */
        public Answers {
            fields = List.copyOf(fields);
            given = List.copyOf(given);
            problems = List.copyOf(problems);
        }

        /**
         * @param entry an entry's name
         * @return the answers given to it; empty when the set contains none
         */
        public Optional<Given> of(String entry) {
            return given.stream().filter(each -> each.entry().equals(entry)).findFirst();
        }

        /** @return true when the set answers at least one entry */
        public boolean any() {
            return given.stream().anyMatch(each -> each.answer().isPresent());
        }
    }

    /**
     * A questionnaire's content with one set of answers in it.
     *
     * @param content the content, as a {@code questionnaire} block writes it
     * @param notes   what the set contains that the questionnaire does not ask, each as a sentence
     */
    public record Merged(String content, List<String> notes) {
        /** Copies the notes. */
        public Merged {
            notes = List.copyOf(notes);
        }
    }

    /**
     * @param info a block's info string, its attribute line with spaces for commas
     * @return true when the block is a set of answers
     */
    public static boolean isTagged(String info) {
        if (info == null) {
            return false;
        }
        String first = info.strip().split("[\\s,]+", 2)[0];
        return STYLE.equals(first);
    }

    /**
     * Reads a block's content.
     *
     * @param content the lines between the block's fences
     * @return the set of answers, with whatever could not be read listed as its problems
     */
    public static Answers parse(String content) {
        BlockLines.Parsed lines = BlockLines.parse(content);
        List<String> problems = new ArrayList<>(lines.problems());
        if (lines.roots().size() != 1 || lines.roots().getFirst().form() != BlockLines.Form.VERTEX
                || !QUESTIONNAIRE.equals(lines.roots().getFirst().word())) {
            problems.add("a set of answers is to one questionnaire: its first line is questionnaire: \"title\" document=… block=…,"
                    + " and every other line is beneath it");
            return new Answers("", Optional.empty(), "", List.of(), List.of(), problems);
        }
        BlockLines.Line root = lines.roots().getFirst();
        Optional<UUID> document = Optional.empty();
        Optional<String> named = root.attribute(DOCUMENT).map(Tokens::unquote).map(String::strip).filter(written -> !written.isEmpty());
        if (named.isPresent()) {
            String written = named.get().startsWith(BY_PUBLIC_ID) ? named.get().substring(BY_PUBLIC_ID.length()) : named.get();
            try {
                document = Optional.of(UUID.fromString(written));
            } catch (IllegalArgumentException notAUuid) {
                problems.add("line " + root.number() + ": document= names the questionnaire's document by its public id, a UUID, and "
                        + named.get() + " is not one");
            }
        }
        String block = root.attribute(BLOCK).map(Tokens::unquote).map(String::strip).orElse("");
        if (block.isEmpty()) {
            problems.add("line " + root.number() + ": block= names the questionnaire's block by its id, as block=complications");
        }
        List<Field> fields = new ArrayList<>();
        List<Given> given = new ArrayList<>();
        Set<String> entries = new HashSet<>();
        for (BlockLines.Line line : root.children()) {
            if (line.form() == BlockLines.Form.VALUE) {
                fields.add(new Field(line.word(), line.rest()));
            } else if (!ENTRY.equals(line.word())) {
                problems.add("line " + line.number() + ": a set of answers contains entries, not " + line.word() + ":");
            } else {
                String entry = Tokens.unquote(line.head());
                if (entry.isBlank()) {
                    problems.add("line " + line.number() + ": an entry is named as its questionnaire names it, as entry: bleeding");
                } else if (!entries.add(entry)) {
                    problems.add("line " + line.number() + ": the entry " + entry + " is answered twice; keep one");
                } else {
                    given.add(given(entry, line, problems));
                }
            }
        }
        return new Answers(Tokens.unquote(root.head()), document, block, fields, given, problems);
    }

    /** The answers one {@code entry:} part contains. */
    private static Given given(String entry, BlockLines.Line line, List<String> problems) {
        Optional<String> answer = Optional.empty();
        List<Settling> followed = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE && EntryValue.ANSWER.word().equals(child.word())) {
                answer = Optional.of(Tokens.unquote(child.rest()));
            } else if (child.form() == BlockLines.Form.VALUE && EntryValue.FOLLOW_UP.word().equals(child.word())) {
                String[] written = child.rest().strip().split("\\s+", 2);
                Optional<Settled> settled = written.length == 2 ? Settled.of(Tokens.unquote(written[1])) : Optional.empty();
                if (written[0].isEmpty() || settled.isEmpty()) {
                    problems.add("line " + child.number() + ": a follow-up answer names the statement it settles, then Yes or No, as "
                            + EntryValue.FOLLOW_UP.word() + " = test Yes");
                } else if (followed.stream().anyMatch(each -> each.name().equals(written[0]))) {
                    problems.add("line " + child.number() + ": the follow-up question about " + written[0]
                            + " is answered twice; keep one answer");
                } else {
                    followed.add(new Settling(written[0], settled.get()));
                }
            } else {
                problems.add("line " + child.number() + ": an entry of a set of answers contains its answer and its follow-up answers, not "
                        + child.word());
            }
        }
        if (answer.isEmpty() && !followed.isEmpty()) {
            problems.add("line " + line.number() + ": a follow-up answer belongs to an answered entry, and the entry " + entry
                    + " has no answer");
            followed.clear();
        }
        return new Given(entry, answer, followed);
    }

    /**
     * A set of answers as its block writes it. An entry with no answer is left out.
     *
     * @param answers a set of answers
     * @return the lines between the block's fences
     */
    public static String write(Answers answers) {
        StringBuilder text = new StringBuilder(QUESTIONNAIRE).append(": ").append(Tokens.quote(answers.title()));
        answers.document().ifPresent(document -> text.append(' ').append(DOCUMENT).append('=').append(document));
        if (!answers.block().isEmpty()) {
            text.append(' ').append(BLOCK).append('=').append(plain(answers.block()));
        }
        for (Field field : answers.fields()) {
            text.append("\n  ").append(field.word()).append(" = ").append(field.value());
        }
        for (Given each : answers.given()) {
            if (each.answer().isEmpty()) {
                continue;
            }
            text.append("\n  ").append(ENTRY).append(": ").append(plain(each.entry()));
            text.append("\n    ").append(QuestionnaireText.answerLine(each.answer().get()));
            for (Settling followed : each.followed()) {
                text.append("\n    ").append(QuestionnaireText.followUpLine(followed.name(), followed.answer()));
            }
        }
        return text.toString();
    }

    /** A name as a line writes it: quoted unless it is one plain word. */
    private static String plain(String name) {
        return name.matches("[A-Za-z0-9][A-Za-z0-9._/-]*") ? name : Tokens.quote(name);
    }

    /**
     * A new set of answers to a questionnaire, with nothing answered.
     *
     * @param title    the questionnaire's title
     * @param document the public id of the questionnaire's document; empty for one of the set's own document
     * @param block    the name of the questionnaire's block
     * @return the lines between the block's fences
     */
    public static String blank(String title, Optional<UUID> document, String block) {
        return write(new Answers(title, document, block, List.of(), List.of(), List.of()));
    }

    /**
     * A questionnaire's content with a set of answers in it: the set's fields stand over the
     * form's own, the answers the questionnaire's own text contains are taken out, since they are
     * another set, and each answer of this set is written beneath the entry it is given to.
     *
     * @param model   the questionnaire's content, the lines between its block's fences
     * @param answers a set of answers to it
     * @return the content, and what the set contains that the questionnaire does not ask
     */
    public static Merged merge(String model, Answers answers) {
        String content = withFields(model == null ? "" : model, answers.fields());
        content = QuestionnaireText.withoutAnswers(content, QuestionnaireText.parse(content).entries());
        Form blank = QuestionnaireText.parse(content);
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        List<Entry> entries = new ArrayList<>(blank.entries());
        // from the last entry up, so an entry's line is still its place when lines are added beneath a later one
        entries.sort(Comparator.comparingInt(Entry::line).reversed());
        for (Entry entry : entries) {
            Optional<Given> given = answers.of(entry.id()).filter(each -> each.answer().isPresent());
            if (given.isEmpty()) {
                continue;
            }
            String indent = QuestionnaireText.childIndent(lines, entry.line());
            List<String> added = new ArrayList<>();
            added.add(indent + QuestionnaireText.answerLine(given.get().answer().get()));
            for (Settling each : given.get().followed()) {
                added.add(indent + QuestionnaireText.followUpLine(each.name(), each.answer()));
            }
            lines.addAll(entry.line(), added);
        }
        List<String> notes = new ArrayList<>();
        for (Given each : answers.given()) {
            if (each.answer().isPresent() && blank.entry(each.entry()).isEmpty()) {
                notes.add("The answers contain an answer to " + each.entry() + ", which the questionnaire does not ask."
                        + " It is kept, and states nothing.");
            }
        }
        return new Merged(String.join("\n", lines), notes);
    }

    /**
     * A questionnaire's content with some fields standing over its own: each line directly
     * beneath the form that writes one of their words is taken out, with what stands beneath it,
     * and the fields are written first beneath the form.
     */
    private static String withFields(String content, List<Field> fields) {
        if (fields.isEmpty()) {
            return content;
        }
        BlockLines.Parsed parsed = BlockLines.parse(content);
        if (parsed.roots().size() != 1) {
            return content;
        }
        BlockLines.Line root = parsed.roots().getFirst();
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        Set<String> words = new HashSet<>();
        fields.forEach(field -> words.add(field.word()));
        Set<Integer> gone = new HashSet<>();
        for (BlockLines.Line child : root.children()) {
            if (child.form() == BlockLines.Form.VALUE && words.contains(child.word())) {
                gone.add(child.number());
                // what stands beneath it goes with it
                for (int at = child.number(); at < lines.size(); at++) {
                    String line = lines.get(at);
                    if (line.isBlank() || QuestionnaireText.indentOf(line).length() <= child.indent()) {
                        break;
                    }
                    gone.add(at + 1);
                }
            }
        }
        gone.stream().sorted(Comparator.reverseOrder()).forEach(at -> lines.remove(at - 1));
        String indent = QuestionnaireText.childIndent(lines, root.number());
        List<String> added = new ArrayList<>();
        for (Field field : fields) {
            added.add(indent + field.word() + " = " + field.value());
        }
        lines.addAll(root.number(), added);
        return String.join("\n", lines);
    }

    /**
     * The set of answers a questionnaire's content contains, for the questionnaire a set names: the
     * answer of each entry, and the answers to its follow-up questions. An answer the set held
     * before to an entry the questionnaire does not have is kept, after the others, since the
     * questionnaire may ask it again.
     *
     * @param merged a questionnaire's content, with answers
     * @param before the set as it was: the questionnaire it names, and the fields its statements have
     * @return the set as the content answers it
     */
    public static Answers taken(String merged, Answers before) {
        Form form = QuestionnaireText.parse(merged);
        List<Given> given = new ArrayList<>();
        for (Entry entry : form.entries()) {
            if (entry.answer().isPresent()) {
                given.add(new Given(entry.id(), entry.answer(),
                        entry.followed().stream().map(each -> new Settling(each.name(), each.answer())).toList()));
            }
        }
        for (Given was : before.given()) {
            if (was.answer().isPresent() && form.entry(was.entry()).isEmpty()) {
                given.add(was);
            }
        }
        return new Answers(form.title().isBlank() ? before.title() : form.title(), before.document(), before.block(),
                before.fields(), given, List.of());
    }
}
