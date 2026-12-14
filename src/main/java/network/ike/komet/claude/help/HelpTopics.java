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
package network.ike.komet.claude.help;

import dev.ikm.komet.layout.help.KlHelp;
import dev.ikm.komet.layout.help.KlHelpTopic;

/**
 * The help topics this plugin's cards open: topics of Using Komet, the IKE user guide's book, which Komet's
 * desktop provides. The topics are written in the user guide, not in this plugin.
 */
public final class HelpTopics {

    /** The Komet Assistant card's topic. */
    public static final KlHelpTopic KOMET_ASSISTANT = new KlHelpTopic(KlHelp.USING_KOMET, "komet-assistant");

    /** The Instruction Editor card's topic. */
    public static final KlHelpTopic INSTRUCTION_EDITOR = new KlHelpTopic(KlHelp.USING_KOMET, "komet-instruction-editor");

    /** The Knowledge Base Composition card's topic. */
    public static final KlHelpTopic KNOWLEDGE_BASE_COMPOSITION =
            new KlHelpTopic(KlHelp.USING_KOMET, "komet-knowledge-base-composition");

    /** The Rules card's topic. */
    public static final KlHelpTopic RULES = new KlHelpTopic(KlHelp.USING_KOMET, "komet-rules");

    private HelpTopics() {
    }
}
