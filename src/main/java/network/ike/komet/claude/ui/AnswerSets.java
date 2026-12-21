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
package network.ike.komet.claude.ui;

import dev.ikm.tinkar.common.id.PublicId;
import javafx.application.Platform;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The questionnaires and the sets of answers that are drawn now, so that a questionnaire in one
 * document and a set of answers to it in another follow each other as a person answers.
 *
 * <p>A {@code questionnaire-answers} block keeps one set of answers apart from the questionnaire
 * it answers. While both are drawn, the questionnaire's control shows the set's answers and takes
 * answers for it, and the set's control shows each answer as it is given, with the ANF statements
 * it states. Neither reads the other's document to do so: a set that is drawn is listed here by
 * the questionnaire it answers, and tells here when its answers change; a questionnaire that is
 * drawn asks here which sets answer it, and is told when they change. The set's own control
 * writes its answers into its own document, as it does when a person answers there, so an answer
 * given in the questionnaire's document is an edit of the set's document and of no other.
 *
 * <p>Nothing here is kept beyond the controls that are drawn: a control is held weakly, and one
 * that has left its scene is not listed. Every method is called on the JavaFX application thread.
 */
final class AnswerSets {

    private AnswerSets() {
    }

    /**
     * A questionnaire, as its sets of answers name it.
     *
     * @param document the anchor of the questionnaire's document, as text
     * @param block    the questionnaire block's {@code id=} within the document
     */
    record Key(String document, String block) {
        /**
         * @param anchor the anchor of a questionnaire's document
         * @param block  the questionnaire block's {@code id=}
         * @return the questionnaire's key
         */
        static Key of(PublicId anchor, String block) {
            return new Key(anchor.asUuidList().stream().map(UUID::toString).sorted().collect(Collectors.joining(",")), block);
        }
    }

    /** A set of answers that is drawn: the control of a {@code questionnaire-answers} block. */
    interface Drawn {
        /** @return the questionnaire the set answers */
        Key questionnaire();

        /** @return the name the set is known by while it is drawn, the same after its block is drawn again */
        String name();

        /** @return the {@code id=} of the set's block, which tells two sets of one document apart for a person */
        String blockId();

        /** @return the nid of the set's block element, which its statements are about; empty for a block of no stored document */
        java.util.OptionalLong block();

        /** @return where the set is kept, as a person reads it: its document's title */
        String where();

        /** @return the answers, as the control now has them */
        QuestionnaireAnswers.Answers answers();

        /** @return true when the set takes an answer: its block is one a person may edit */
        boolean takesAnswers();

        /** @return true while the control stands in a scene that is shown */
        boolean showing();

        /**
         * Takes the answers a questionnaire's content contains as the set's own, and writes them into
         * the set's block.
         *
         * @param content the questionnaire's content, answered
         */
        void take(String content);
    }

    private static final Map<Key, List<WeakReference<Drawn>>> SETS = new HashMap<>();
    private static final Map<Key, List<WeakReference<Runnable>>> FOLLOWING_SETS = new HashMap<>();
    private static final Map<Key, List<WeakReference<Runnable>>> FOLLOWING_QUESTIONNAIRE = new HashMap<>();

    /**
     * Lists a set of answers that is drawn, and tells the questionnaires that follow its sets.
     *
     * @param set the set
     */
    static void drawn(Drawn set) {
        List<WeakReference<Drawn>> sets = SETS.computeIfAbsent(set.questionnaire(), key -> new ArrayList<>());
        sets.removeIf(each -> each.get() == null || each.get() == set);
        sets.add(new WeakReference<>(set));
        tell(FOLLOWING_SETS, set.questionnaire());
    }

    /**
     * Says that a set of answers left its scene. A control that is kept while its document is read
     * again leaves its scene and stands in it again at once, so the set is taken off the list only
     * when it is still out of a scene once the reading is done.
     *
     * @param set the set
     */
    static void left(Drawn set) {
        Platform.runLater(() -> {
            if (set.showing()) {
                return;
            }
            List<WeakReference<Drawn>> sets = SETS.get(set.questionnaire());
            if (sets != null && sets.removeIf(each -> each.get() == null || each.get() == set)) {
                tell(FOLLOWING_SETS, set.questionnaire());
            }
        });
    }

    /**
     * Says that a set's answers changed, so each questionnaire that shows them shows them as they now are.
     *
     * @param set the set
     */
    static void changed(Drawn set) {
        tell(FOLLOWING_SETS, set.questionnaire());
    }

    /**
     * @param questionnaire a questionnaire
     * @return the sets of answers to it that are drawn and shown, in the order they were drawn
     */
    static List<Drawn> of(Key questionnaire) {
        List<Drawn> found = new ArrayList<>();
        List<WeakReference<Drawn>> sets = SETS.get(questionnaire);
        if (sets != null) {
            sets.removeIf(each -> each.get() == null);
            for (WeakReference<Drawn> each : sets) {
                Drawn set = each.get();
                if (set != null && set.showing()) {
                    found.add(set);
                }
            }
        }
        return found;
    }

    /**
     * Has a questionnaire told when the sets of answers to it change: one is drawn, one leaves, or
     * the answers of one change.
     *
     * @param questionnaire the questionnaire
     * @param changed       what to run; held weakly, so the control that follows keeps it
     */
    static void follow(Key questionnaire, Runnable changed) {
        add(FOLLOWING_SETS, questionnaire, changed);
    }

    /**
     * Says that a questionnaire was drawn, as it is when its document is read again after its text
     * changed, so each set of answers to it reads it again.
     *
     * @param questionnaire the questionnaire
     */
    static void questionnaireDrawn(Key questionnaire) {
        tell(FOLLOWING_QUESTIONNAIRE, questionnaire);
    }

    /**
     * Has a set of answers told when the questionnaire it answers is drawn again.
     *
     * @param questionnaire the questionnaire
     * @param drawn         what to run; held weakly, so the control that follows keeps it
     */
    static void followQuestionnaire(Key questionnaire, Runnable drawn) {
        add(FOLLOWING_QUESTIONNAIRE, questionnaire, drawn);
    }

    private static void add(Map<Key, List<WeakReference<Runnable>>> following, Key key, Runnable run) {
        List<WeakReference<Runnable>> list = following.computeIfAbsent(key, each -> new ArrayList<>());
        list.removeIf(each -> each.get() == null || each.get() == run);
        list.add(new WeakReference<>(run));
    }

    private static void tell(Map<Key, List<WeakReference<Runnable>>> following, Key key) {
        List<WeakReference<Runnable>> list = following.get(key);
        if (list == null) {
            return;
        }
        list.removeIf(each -> each.get() == null);
        // a copy: what is told may draw, and a control that is drawn follows
        for (WeakReference<Runnable> each : new ArrayList<>(list)) {
            Runnable run = each.get();
            if (run != null) {
                run.run();
            }
        }
    }
}
