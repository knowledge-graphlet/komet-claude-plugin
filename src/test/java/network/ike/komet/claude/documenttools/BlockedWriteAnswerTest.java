/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.documenttools;

import network.ike.komet.document.StructuredBlockKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the assistant's tools answer the model when a block's text was proposed while a change
 * someone else has pending kept what it states out of the knowledge base
 * (IKE-Network/ike-issues#1501). Told only that the statement "was not written", a reply said that
 * no edit was pending, while the card showed the proposed text as a pending edit.
 */
class BlockedWriteAnswerTest {

    @Test
    void aWriteThatWasMadeIsAnsweredWithItsSentenceAlone() {
        assertEquals("Added ANF statement to the block.", DocumentGraphTools.told(StructuredBlockKind.Written.of("Added ANF statement to the block.")));
    }

    @Test
    void aWriteKeptOutIsAnsweredWithWhatItLeavesAndWhatToTellThePerson() {
        String told = DocumentGraphTools.told(StructuredBlockKind.Written.blocked("The statement stmt-hdl was not written: an edit of it is pending."));
        assertTrue(told.startsWith("The statement stmt-hdl was not written: an edit of it is pending. "), told);
        assertTrue(told.contains("The block\u2019s text is pending in the document all the same"), "the text edit was made: " + told);
        assertTrue(told.contains("Tell the person both: the text edit is pending, and what it states was not written."), told);
        assertTrue(told.endsWith("Once the person has published or discarded the change in the way, in Unpublished changes,"
                + " proposing the same text for the block again writes what it states."), "and what settles it: " + told);
    }
}
