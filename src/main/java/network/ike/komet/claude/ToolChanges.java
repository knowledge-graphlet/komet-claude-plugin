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
package network.ike.komet.claude;

import network.ike.komet.claude.anthropic.AnthropicTool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * What changed in Komet while a conversation was open, said to the assistant with each request.
 *
 * <p>A conversation outlives the Komet it began in: the person installs a newer Komet and goes
 * on in the same conversation. The replies above were written with the tools the earlier Komet
 * had, and an assistant keeps to what it has said. On 2026-12-04 it had told a person three
 * times that no tool could show a document in a window of its own; a Komet with that tool was
 * installed, and asked again in the same conversation it still said no. Nothing had told it
 * that its tools were other than when it last answered.
 *
 * <p>So each conversation keeps what its latest reply was made with ({@link Made}): the Komet's
 * version and the names of the tools. A request made with another Komet or other tools is a
 * {@link Change}, kept with the conversation at the turn it came before, and
 * {@link #section(List, List, String)} lists the conversation's changes in the system prompt of
 * every request from then on, so a later turn still reads which of the replies above came
 * from which tools.
 */
final class ToolChanges {

    /** How many changes a request lists: the latest ones. */
    static final int LISTED = 6;
    /** How much of a message is quoted to say where a change came. */
    private static final int QUOTED = 70;

    private ToolChanges() {
    }

    /**
     * What a reply was made with.
     *
     * @param komet the version of the Komet; blank for one that recorded none
     * @param tools the names of the tools the assistant had, in order of name
     */
    record Made(String komet, List<String> tools) {
        Made {
            komet = komet == null ? "" : komet.strip();
            tools = tools == null ? List.of() : List.copyOf(new TreeSet<>(tools));
        }
    }

    /**
     * One change of Komet, or of the assistant's tools, during a conversation.
     *
     * @param before     how many turns the conversation had when the change came: the index of the turn it came before
     * @param fromKomet  the version of the Komet the replies before it were made in; blank when none was recorded
     * @param toKomet    the version of the Komet the replies after it are made in; blank when none was recorded
     * @param gained     the tools the assistant has after it and had not before
     * @param lost       the tools the assistant had before it and has no longer
     * @param unrecorded whether the replies before it were made by a Komet that kept no record of its tools
     */
    record Change(int before, String fromKomet, String toKomet, List<String> gained, List<String> lost, boolean unrecorded) {
        Change {
            fromKomet = fromKomet == null ? "" : fromKomet.strip();
            toKomet = toKomet == null ? "" : toKomet.strip();
            gained = gained == null ? List.of() : List.copyOf(gained);
            lost = lost == null ? List.of() : List.copyOf(lost);
        }
    }

    /**
     * What a request is made with now.
     *
     * @param komet the version of the Komet that is running; blank when it recorded none
     * @param tools the tools the request offers
     * @return the version and the tools' names
     */
    static Made now(String komet, List<AnthropicTool> tools) {
        List<String> names = new ArrayList<>();
        if (tools != null) {
            tools.forEach(tool -> names.add(tool.name()));
        }
        return new Made(komet, names);
    }

    /**
     * The change a request brings to a conversation, if it brings one.
     *
     * @param then  what the conversation's latest reply was made with; {@code null} when it was not recorded
     * @param now   what this request is made with
     * @param turns how many turns the conversation has
     * @return the change; empty for a conversation with no turns, and when the Komet and the tools' names are as before
     */
    static Optional<Change> change(Made then, Made now, int turns) {
        if (turns <= 0 || now == null) {
            return Optional.empty();
        }
        if (then == null) {
            return Optional.of(new Change(turns, "", now.komet(), List.of(), List.of(), true));
        }
        List<String> gained = new ArrayList<>(now.tools());
        gained.removeAll(then.tools());
        List<String> lost = new ArrayList<>(then.tools());
        lost.removeAll(now.tools());
        if (gained.isEmpty() && lost.isEmpty() && then.komet().equals(now.komet())) {
            return Optional.empty();
        }
        return Optional.of(new Change(turns, then.komet(), now.komet(), gained, lost, false));
    }

    /**
     * The section of a request's system prompt that lists a conversation's changes.
     *
     * @param changes the conversation's changes, the one this request brings last
     * @param turns   the conversation's turns, each a map with {@code role} and {@code content}
     * @param sending the message this request sends, which is the turn after the conversation's last
     * @return the section, beginning with a blank line, to append to a system prompt; empty when there are no changes
     */
    static String section(List<Change> changes, List<Map<String, Object>> turns, String sending) {
        if (changes == null || changes.isEmpty()) {
            return "";
        }
        StringBuilder section = new StringBuilder("\n\n## What changed in Komet during this conversation\n\n"
                + "Komet was updated, or started again with other tools, while this conversation was open. Each reply of "
                + "yours in it was written with the tools Komet had then, so what an earlier reply says you can or cannot "
                + "do may no longer be true. Go by the tools this request gives you and by the tool contract, not by "
                + "your earlier replies: do not repeat an earlier refusal, and do not rely on an earlier claim, without "
                + "checking them against what you have now. When the person asks whether you can do something, answer "
                + "for now, and say so plainly when the answer has changed.\n\n");
        List<Change> listed = changes.size() > LISTED ? changes.subList(changes.size() - LISTED, changes.size()) : changes;
        if (listed.size() < changes.size()) {
            section.append("The latest ").append(listed.size()).append(" of ").append(changes.size()).append(" changes:\n\n");
        }
        for (Change change : listed) {
            section.append("- ").append(where(change, turns, sending)).append(": ").append(what(change)).append('\n');
        }
        return section.toString().stripTrailing();
    }

    /** Where in the conversation a change came, by the message it came before. */
    private static String where(Change change, List<Map<String, Object>> turns, String sending) {
        int count = turns == null ? 0 : turns.size();
        String message = null;
        if (change.before() == count) {
            message = sending;
        } else if (change.before() >= 0 && change.before() < count && turns.get(change.before()).get("content") instanceof String said) {
            message = said;
        }
        if (message == null || message.isBlank()) {
            return "Earlier in this conversation";
        }
        String flat = message.strip().replaceAll("\\s+", " ").replace('"', '\'');
        boolean whole = flat.length() <= QUOTED;
        return (change.before() == count ? "Before the message you are answering now" : "Before the message")
                + (whole ? ", \"" + flat + "\"" : ", which begins \"" + flat.substring(0, QUOTED).stripTrailing() + "…\"");
    }

    /** What a change was. */
    private static String what(Change change) {
        String now = named(change.toKomet());
        if (change.unrecorded()) {
            return "the replies before it were written in a Komet that kept no record of its version or its tools; "
                    + "you are now in " + now + ". Treat what those replies say you can or cannot do as possibly out of date.";
        }
        StringBuilder what = new StringBuilder();
        if (change.fromKomet().equals(change.toKomet())) {
            what.append("Komet was started again with other tools (it is ").append(now).append(").");
        } else {
            what.append(capitalized(named(change.fromKomet()))).append(" became ").append(now).append('.');
        }
        if (!change.gained().isEmpty()) {
            what.append(" Tools you have now and did not have before: ").append(ticked(change.gained())).append('.');
        }
        if (!change.lost().isEmpty()) {
            what.append(" Tools you had before and do not have now: ").append(ticked(change.lost())).append('.');
        }
        if (change.gained().isEmpty() && change.lost().isEmpty()) {
            what.append(" Your tools have the same names as before; what a tool does, and the tool contract, may have been "
                    + "reworded, so read them as they are now.");
        }
        return what.toString();
    }

    private static String named(String komet) {
        return komet.isBlank() ? "a Komet with no version recorded" : "Komet " + komet;
    }

    private static String capitalized(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String ticked(List<String> names) {
        List<String> ticked = new ArrayList<>();
        names.forEach(name -> ticked.add("`" + name + "`"));
        return String.join(", ", ticked);
    }

    /**
     * What a reply was made with, as a conversation's file records it.
     *
     * @param made what the reply was made with; {@code null} when not known
     * @return the record; {@code null} for {@code null}
     */
    static Map<String, Object> saved(Made made) {
        if (made == null) {
            return null;
        }
        Map<String, Object> saved = new LinkedHashMap<>();
        saved.put("komet", made.komet());
        saved.put("tools", made.tools());
        return saved;
    }

    /**
     * What a conversation's file records its latest reply was made with.
     *
     * @param saved the record; {@code null} in a file written before this was kept
     * @return what the reply was made with; {@code null} when the file records nothing
     */
    static Made made(Map<String, Object> saved) {
        if (saved == null) {
            return null;
        }
        return new Made(saved.get("komet") instanceof String komet ? komet : "", names(saved.get("tools")));
    }

    /**
     * A conversation's changes, as its file records them.
     *
     * @param changes the changes
     * @return one record for each
     */
    static List<Map<String, Object>> saved(List<Change> changes) {
        List<Map<String, Object>> saved = new ArrayList<>();
        for (Change change : changes) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("before", change.before());
            one.put("from", change.fromKomet());
            one.put("to", change.toKomet());
            one.put("gained", change.gained());
            one.put("lost", change.lost());
            one.put("unrecorded", change.unrecorded());
            saved.add(one);
        }
        return saved;
    }

    /**
     * The changes a conversation's file records.
     *
     * @param saved the records; {@code null} in a file written before they were kept
     * @param turns how many turns the conversation has: a change recorded after its last turn is left out
     * @return the changes, in the order recorded
     */
    static List<Change> changes(List<Map<String, Object>> saved, int turns) {
        List<Change> changes = new ArrayList<>();
        if (saved == null) {
            return changes;
        }
        for (Map<String, Object> one : saved) {
            if (one == null || !(one.get("before") instanceof Number before)) {
                continue;
            }
            int at = before.intValue();
            if (at < 0 || at > turns) {
                continue;
            }
            changes.add(new Change(at, one.get("from") instanceof String from ? from : "",
                    one.get("to") instanceof String to ? to : "", names(one.get("gained")), names(one.get("lost")),
                    Boolean.TRUE.equals(one.get("unrecorded")) || "true".equals(one.get("unrecorded"))));
        }
        return changes;
    }

    private static List<String> names(Object saved) {
        List<String> names = new ArrayList<>();
        if (saved instanceof List<?> list) {
            for (Object name : list) {
                if (name instanceof String text && !text.isBlank()) {
                    names.add(text);
                }
            }
        }
        return names;
    }
}
