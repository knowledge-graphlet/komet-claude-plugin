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

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Store-free locks for the two-layer system prompt ({@code IKE-Network/ike-issues#1039}): the
 * bundled resources carry their halves — the fixed tool contract with the grounding rule and the
 * rendering grammars, the editable instruction seed with the persona — and assembly puts the
 * editable layer first with the contract last (the recency position), never losing either.
 */
class SystemPromptTest {

    private static String resource(String name) throws IOException {
        try (InputStream in = ClaudeCard.class.getResourceAsStream(name)) {
            assertNotNull(in, "bundled prompt resource " + name + " is present");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void theToolContractCoreCarriesTheWiring() throws IOException {
        String core = resource("system-prompt-core.md");
        assertTrue(core.contains("Never state a code, identifier, name"),
                "the grounding rule lives in the fixed core");
        assertTrue(core.contains("koncept-tree"), "the tree grammar lives in the fixed core");
        assertTrue(core.contains("koncept-definition"),
                "the proposed-definition grammar lives in the fixed core (ike-issues#1292)");
        assertTrue(core.contains("k:uuid=<UUID>[Name]"),
                "the Koncept Badge reference rules live in the fixed core");
        assertTrue(core.contains("Label\nidentifier columns")
                        || core.contains("Label identifier columns"),
                "the identifier-column labeling discipline rides the reference rules");
    }

    @Test
    void theInstructionSeedCarriesThePersonaNotTheWiring() throws IOException {
        String instructions = resource("system-prompt-instructions.md");
        assertTrue(instructions.contains("You are the Komet Assistant"),
                "the persona opener seeds the editable layer");
        assertTrue(!instructions.contains("koncept-definition"),
                "no proposed-definition grammar in the editable layer");
        assertTrue(!instructions.contains("koncept-tree"),
                "no rendering grammar in the editable layer — edits cannot sever it");
    }

    @Test
    void theToolContractNamesEveryToolTheCardOffers() throws IOException {
        String core = resource("system-prompt-core.md");
        java.util.List<String> names = ClaudeCard.assistantTools(() -> null, () -> null, () -> null, () -> null,
                        java.util.List::of).stream()
                .map(network.ike.komet.claude.anthropic.AnthropicTool::name)
                .toList();
        assertTrue(names.containsAll(java.util.List.of("search", "axioms", "read_block", "propose_concept",
                "kb_composition", "load_skill")), "the card's tools, from graph reads to skills: " + names);
        java.util.List<String> unnamed = names.stream().filter(name -> !core.contains("`" + name + "`")).toList();
        assertEquals(java.util.List.of(), unnamed,
                "the contract says what each tool is for, so a tool it never names is one the assistant misreads");
    }

    @Test
    void aPairedConversationSaysItsDocumentAndWhatChanged() {
        String prompt = ClaudeCard.pairedPrompt("contract", "decisions/site.adoc", List.of("§3 changed by KEC"));
        assertTrue(prompt.startsWith("contract\n\n## The paired document"), prompt);
        assertTrue(prompt.contains("`decisions/site.adoc`") && prompt.contains("`propose_block_insert`"), prompt);
        assertTrue(prompt.contains("- §3 changed by KEC"), prompt);
        assertTrue(!ClaudeCard.pairedPrompt("contract", "a.adoc", List.of()).contains("read these again"),
                "nothing to read again when nothing changed");
    }

    @Test
    void theContractSaysWhichDocumentsAreEditedAndWhatKeepingAnEditIsCalled() throws IOException {
        String core = resource("system-prompt-core.md");
        assertTrue(core.contains("You edit the documents that are open in this journal, and no others."),
                "an edit goes where the person sees it (KEC 2026-12-22)");
        assertTrue(core.contains("Edits are proposals."), "every edit is the person's to keep or discard");
        assertTrue(core.contains("Say Save where the card says Save."), "the assistant uses the card's own word");
        assertTrue(core.contains("`open_document`") && core.contains("`propose_block_edits`"), "the two tools the rule needs are named");
        int fewRounds = core.indexOf("## Working in few rounds");
        assertTrue(fewRounds > 0 && fewRounds < core.indexOf("## Referencing concepts"), "the contract says how to do the same work in fewer rounds");
        assertTrue(core.contains("`queries`") && core.contains("`ids`") && core.contains("`resolve_identifiers`"),
                "and names what takes many items in one call");
        String instructions = resource("system-prompt-instructions.md");
        assertTrue(instructions.contains("Work in few rounds"), "the editable layer says it as well, so a person reading it knows");
    }

    @Test
    void eachRequestSaysWhichDocumentsAreOpenInTheJournal() {
        String open = "- `plans/site.adoc`: \"Site plan\"; in git, so its card has Save, Commit and Discard…\n"
                + "- `Teaching case`; not in git, so its card has Save and Discard…, and no Commit\n";
        String prompt = ClaudeCard.withOpenDocuments("contract", open);
        assertTrue(prompt.startsWith("contract\n\n## Documents open in this journal\n\n" + open.strip() + "\n\nYou propose edits only to these"), prompt);
        assertTrue(prompt.contains("You may read any other document the knowledge base contains."), prompt);
        assertTrue(prompt.contains("change nothing: say which documents are open here, and ask whether to open the one named")
                && prompt.contains("`open_document`"), prompt);
        assertTrue(prompt.endsWith("Save where the card has no Commit."), prompt);
        assertTrue(ClaudeCard.withOpenDocuments("contract", "No document is open on a card in this journal.")
                .startsWith("contract\n\n## Documents open in this journal\n\nNo document is open on a card in this journal.\n\n"),
                "that none is open is said too, so nothing is edited unseen");
        assertEquals("contract", ClaudeCard.withOpenDocuments("contract", " "), "an assistant in no journal is told nothing");
        assertEquals("contract", ClaudeCard.withOpenDocuments("contract", null));
    }

    @Test
    void aRequestPausedAtItsLimitSaysSoAndTheLimitCanBeSetForARehearsal() {
        assertEquals("Paused after 40 rounds, 3 min 12 s", ClaudeCard.pausedOutcome(40, "3 min 12 s"));
        assertEquals("Continue with what is left.", ClaudeCard.CONTINUE_MESSAGE, "what the Continue button sends for the person");
        String before = System.getProperty(ClaudeCard.ROUND_LIMIT_PROPERTY);
        try {
            System.clearProperty(ClaudeCard.ROUND_LIMIT_PROPERTY);
            assertEquals(40, ClaudeCard.roundLimit(), "forty rounds unless a rehearsal sets another number");
            System.setProperty(ClaudeCard.ROUND_LIMIT_PROPERTY, "6");
            assertEquals(6, ClaudeCard.roundLimit());
            System.setProperty(ClaudeCard.ROUND_LIMIT_PROPERTY, "1");
            assertEquals(2, ClaudeCard.roundLimit(), "never fewer than two: one round of calls and the report");
        } finally {
            if (before == null) {
                System.clearProperty(ClaudeCard.ROUND_LIMIT_PROPERTY);
            } else {
                System.setProperty(ClaudeCard.ROUND_LIMIT_PROPERTY, before);
            }
        }
    }

    @Test
    void assemblyPutsInstructionsFirstAndTheContractLast() {
        assertEquals("persona\n\ncontract",
                ClaudeCard.assembleSystemPrompt("persona\n", "\ncontract"));
        assertEquals("contract", ClaudeCard.assembleSystemPrompt("  ", "contract"),
                "a blank instruction layer leaves the contract alone");
        assertEquals("persona", ClaudeCard.assembleSystemPrompt("persona", null),
                "a missing contract still yields the instructions");
        assertEquals("", ClaudeCard.assembleSystemPrompt(null, null));
    }
}
