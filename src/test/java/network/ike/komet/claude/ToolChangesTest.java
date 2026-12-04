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

import network.ike.komet.claude.json.Json;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the assistant is told when Komet, or its tools, changed while a conversation was open:
 * the case of 2026-12-04, where a tool arrived with a newer Komet and the assistant, asked
 * again in the same conversation, repeated the refusals it had made without it.
 */
class ToolChangesTest {

    private static final ToolChanges.Made BEFORE = new ToolChanges.Made("26.1203.1802", List.of("list_windows", "read_document"));
    private static final ToolChanges.Made AFTER = new ToolChanges.Made("26.1204.1821",
            List.of("read_document", "open_document_in_own_journal", "list_windows"));

    private static final List<Map<String, Object>> TURNS = List.of(
            Map.of("role", "user", "content", "Can you open this document in an independent window?"),
            Map.of("role", "assistant", "content", "I can't: every window I open is inside the journal."));

    /** A conversation's file, as this Komet reads it. */
    record File(String id, List<Map<String, Object>> turns, Map<String, Object> madeWith, List<Map<String, Object>> toolChanges) {
    }

    /** A conversation's file, as a Komet from before the record of tools reads it. */
    record EarlierFile(String id, List<Map<String, Object>> turns) {
    }

    private static Map<String, Object> file(ToolChanges.Made made, List<ToolChanges.Change> changes) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", "c1");
        dto.put("turns", TURNS);
        if (made != null) {
            dto.put("madeWith", ToolChanges.saved(made));
        }
        if (changes != null) {
            dto.put("toolChanges", ToolChanges.saved(changes));
        }
        return dto;
    }

    @Test
    void aNewConversationHasNoChange() {
        assertEquals(Optional.empty(), ToolChanges.change(null, AFTER, 0));
        assertEquals(Optional.empty(), ToolChanges.change(BEFORE, AFTER, 0), "nothing was said with the earlier tools");
    }

    @Test
    void theSameKometWithTheSameToolsIsNoChange() {
        assertEquals(Optional.empty(), ToolChanges.change(AFTER, new ToolChanges.Made("26.1204.1821", AFTER.tools()), 2));
        // the order the tools are offered in is not a change
        assertEquals(Optional.empty(), ToolChanges.change(new ToolChanges.Made("", List.of("b", "a")), new ToolChanges.Made("", List.of("a", "b")), 2));
    }

    @Test
    void aNewerKometWithAToolTheEarlierOneLackedIsAChange() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        assertEquals(2, change.before(), "it came before the turn the person is sending");
        assertEquals("26.1203.1802", change.fromKomet());
        assertEquals("26.1204.1821", change.toKomet());
        assertEquals(List.of("open_document_in_own_journal"), change.gained());
        assertEquals(List.of(), change.lost());
        assertFalse(change.unrecorded());
    }

    @Test
    void aToolThatIsGoneIsAChangeToo() {
        ToolChanges.Change change = ToolChanges.change(AFTER, BEFORE, 4).orElseThrow();
        assertEquals(List.of(), change.gained());
        assertEquals(List.of("open_document_in_own_journal"), change.lost());
    }

    @Test
    void aNewerKometWithTheSameToolNamesIsAChange() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, new ToolChanges.Made("26.1204.1821", BEFORE.tools()), 2).orElseThrow();
        assertEquals(List.of(), change.gained());
        assertEquals(List.of(), change.lost());
        assertTrue(ToolChanges.section(List.of(change), TURNS, "And now?").contains("same names as before"));
    }

    @Test
    void aConversationFromAKometThatKeptNoRecordIsSaidToBeOne() {
        ToolChanges.Change change = ToolChanges.change(null, AFTER, 2).orElseThrow();
        assertTrue(change.unrecorded());
        String section = ToolChanges.section(List.of(change), TURNS, "How about now?");
        assertTrue(section.contains("kept no record of its version or its tools"), section);
        assertTrue(section.contains("you are now in Komet 26.1204.1821"), section);
    }

    @Test
    void theSectionSaysWhereTheChangeCameAndWhatItWas() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        String section = ToolChanges.section(List.of(change), TURNS, "How about now?  Can you work with an\nindependent window now?");
        assertTrue(section.startsWith("\n\n## What changed in Komet during this conversation\n\n"), section);
        assertTrue(section.contains("- Before the message you are answering now, \"How about now? Can you work with an independent window now?\": "
                + "Komet 26.1203.1802 became Komet 26.1204.1821. Tools you have now and did not have before: "
                + "`open_document_in_own_journal`."), section);
        assertTrue(section.contains("do not repeat an earlier refusal"), section);
    }

    @Test
    void aLaterRequestStillSaysWhichMessageTheChangeCameBefore() {
        // two turns on: the change is the conversation's, at the turn it came before
        List<Map<String, Object>> turns = new ArrayList<>(TURNS);
        turns.add(Map.of("role", "user", "content", "How about now?"));
        turns.add(Map.of("role", "assistant", "content", "Yes: I can show it in a journal of its own."));
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        String section = ToolChanges.section(List.of(change), turns, "Then do it.");
        assertTrue(section.contains("- Before the message, \"How about now?\": Komet 26.1203.1802 became"), section);
    }

    @Test
    void aLongMessageIsQuotedByItsBeginning() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        String section = ToolChanges.section(List.of(change), TURNS, "x".repeat(200) + " \"quoted\"");
        assertTrue(section.contains("which begins \"" + "x".repeat(70) + "…\""), section);
    }

    @Test
    void aKometWithNoVersionIsNamedAsOne() {
        // a development run before and after: the tools differ, the version is blank both times
        ToolChanges.Change change = ToolChanges.change(new ToolChanges.Made("", List.of("a")), new ToolChanges.Made("", List.of("a", "b")), 2).orElseThrow();
        String section = ToolChanges.section(List.of(change), TURNS, "now?");
        assertTrue(section.contains("Komet was started again with other tools (it is a Komet with no version recorded)."), section);
        assertTrue(section.contains("did not have before: `b`."), section);
    }

    @Test
    void noChangesIsNoSection() {
        assertEquals("", ToolChanges.section(List.of(), TURNS, "hello"));
        assertEquals("", ToolChanges.section(null, TURNS, "hello"));
    }

    @Test
    void onlyTheLatestChangesAreListed() {
        List<ToolChanges.Change> changes = new ArrayList<>();
        for (int i = 0; i < ToolChanges.LISTED + 3; i++) {
            changes.add(new ToolChanges.Change(0, "v" + i, "v" + (i + 1), List.of(), List.of(), false));
        }
        String section = ToolChanges.section(changes, TURNS, "now?");
        assertTrue(section.contains("The latest " + ToolChanges.LISTED + " of " + changes.size() + " changes"), section);
        assertFalse(section.contains("Komet v0 became"), section);
        assertTrue(section.contains("Komet v" + (changes.size() - 1) + " became Komet v" + changes.size() + "."), section);
    }

    @Test
    void theFileKeepsWhatTheLatestReplyWasMadeWithAndEachChange() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        File read = Json.parse(Json.stringify(file(AFTER, List.of(change))), File.class);
        assertEquals(AFTER, ToolChanges.made(read.madeWith()));
        assertEquals(List.of(change), ToolChanges.changes(read.toolChanges(), read.turns().size()));
    }

    @Test
    void aFileFromBeforeTheRecordReadsWithNone() {
        File read = Json.parse(Json.stringify(file(null, null)), File.class);
        assertNull(ToolChanges.made(read.madeWith()));
        assertEquals(List.of(), ToolChanges.changes(read.toolChanges(), read.turns().size()));
    }

    @Test
    void anEarlierKometReadsAFileWithTheRecord() {
        ToolChanges.Change change = ToolChanges.change(BEFORE, AFTER, 2).orElseThrow();
        EarlierFile read = Json.parse(Json.stringify(file(AFTER, List.of(change))), EarlierFile.class);
        assertEquals(2, read.turns().size());
    }

    @Test
    void aChangeRecordedPastTheLastTurnIsLeftOut() {
        // a file whose turns were cut back by hand, or damaged: a change that names no turn says nothing true
        ToolChanges.Change late = new ToolChanges.Change(9, "a", "b", List.of("t"), List.of(), false);
        assertEquals(List.of(), ToolChanges.changes(ToolChanges.saved(List.of(late)), 2));
    }
}
