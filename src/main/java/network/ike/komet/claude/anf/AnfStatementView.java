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
package network.ike.komet.claude.anf;

import dev.ikm.komet.framework.controls.KonceptBadge;
import dev.ikm.komet.framework.dnd.DropHelper;
import dev.ikm.komet.framework.dnd.KometClipboard;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.layout.controls.KlConceptField;
import dev.ikm.tinkar.common.service.PrimitiveData;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.function.Function;

/**
 * Renders a validated {@link AnfStatement} as a read-only JavaFX node — the rich
 * projection of the lift's formal pane. Grounded concepts render with the shared
 * Komet {@link KonceptBadge} atom (identicon + name + taxonomic status glyph, and a
 * Komet-concept <em>drag source</em>), so an ANF concept drags into Komet's concept
 * viewers exactly as a concept dragged from anywhere else in Komet; candidate and
 * clarify values render as distinct badges so the three-way honesty of the lift stays
 * visible.
 *
 * <p>When an {@link Editor} is supplied, each concept value is also a <em>drop
 * target</em>: dropping a Komet concept onto it substitutes that concept for the one
 * the lift proposed (re-resolving the dropped concept through the editor and
 * rebuilding the statement for that value's position).
 */
public final class AnfStatementView {

    /** Concept-chip identicon size (px) and font — the central knob for "make the concepts bigger". */
    private static final double CHIP_ICON_PX = 22;
    private static final String CHIP_FONT_STYLE = "-fx-font-size: 14px;";

    private static final String CANDIDATE_STYLE =
            "-fx-background-color: #fdf3e7; -fx-background-radius: 6; -fx-padding: 1 6 1 4; "
            + "-fx-border-color: #d9a441; -fx-border-radius: 6; -fx-border-style: segments(4, 3);";
    private static final String CLARIFY_STYLE =
            "-fx-background-color: #f3eef7; -fx-background-radius: 6; -fx-padding: 1 6 1 4;";

    private AnfStatementView() {
    }

    /**
     * Renders a statement read-only, with no view (presentation-only badges, no drag).
     *
     * @param s the validated statement; must not be null
     * @return a node for the formal pane
     */
    public static Node render(AnfStatement s) {
        return render(s, null, null);
    }

    /**
     * Renders a statement. Grounded concept chips are Komet concept drag sources
     * whenever {@code view} is non-null. When {@code editor} is non-null, each concept
     * value also accepts a dropped Komet concept and substitutes it for the proposed one.
     *
     * @param s      the validated statement; must not be null
     * @param view   the view for live, draggable badges; null renders presentation-only
     * @param editor the substitution editor, or null for a non-editable view
     * @return a node for the formal pane
     */
    public static Node render(AnfStatement s, ViewProperties view, Editor editor) {
        VBox box = new VBox(6);
        box.setPadding(new Insets(8));
        box.getChildren().add(label(s.statementType().name().toLowerCase(Locale.ROOT) + " statement",
                "-fx-font-weight: bold;"));

        if (s.topic() != null) {
            box.getChildren().add(row("Topic",
                    conceptValueNode(s.topic(), view, editor, g -> withTopic(s, g),
                            s.statementType() == AnfStatement.Type.NARRATIVE)));
        }
        if (s.subjectOfInformation() != null) {
            box.getChildren().add(row("Subject",
                    conceptValueNode(s.subjectOfInformation(), view, editor, g -> withSubject(s, g), true)));
        }
        if (s.subjectOfRecord() != null) {
            addParticipantsRow(box, "Subject of record", java.util.List.of(s.subjectOfRecord()), view);
        }
        addParticipantsRow(box, "Authors", s.authors(), view);
        addReadonlyMeasure(box, "Stated", s.statementTime(), view);
        renderCircumstance(box, s, view, editor);
        return box;
    }

    /** Adds a labelled row of participants, each its concept and, when stated, its role. */
    private static void addParticipantsRow(VBox box, String labelText, java.util.List<AnfStatement.Participant> participants,
                                           ViewProperties view) {
        if (participants == null || participants.isEmpty()) {
            return;
        }
        java.util.List<Node> nodes = new java.util.ArrayList<>();
        for (AnfStatement.Participant participant : participants) {
            nodes.add(chipFor(participant.participant(), view));
            if (participant.role() != null) {
                nodes.add(label("as", "-fx-text-fill: #666666;"));
                nodes.add(chipFor(participant.role(), view));
            }
        }
        box.getChildren().add(row(labelText, nodes.toArray(Node[]::new)));
    }

    /**
     * Renders the statement's circumstance — exhaustively over the sealed {@link Circumstance}
     * kind, so a new kind is a compile error here. Single concept-value fields are drop targets
     * that substitute the value; list and timing fields render their chips (draggable) without
     * substitution.
     */
    private static void renderCircumstance(VBox box, AnfStatement s, ViewProperties view, Editor editor) {
        switch (s.circumstance()) {
            case Circumstance.Performance p -> {
                if (p.result() != null) {
                    box.getChildren().add(measureRow("Result", p.result(), view, editor,
                            m -> perf(s, p, "result", m)));
                }
                addConceptValueRow(box, "Disposition", p.disposition(), view, editor, g -> perf(s, p, "disposition", g));
                addConceptValueRow(box, "Body site", p.bodySite(), view, editor, g -> perf(s, p, "bodySite", g));
                addConceptValueRow(box, "Method", p.method(), view, editor, g -> perf(s, p, "method", g));
                addConceptValueRow(box, "Device", p.device(), view, editor, g -> perf(s, p, "device", g));
                addConceptValueRow(box, "Approach", p.approach(), view, editor, g -> perf(s, p, "approach", g));
                addConceptValueRow(box, "Laterality", p.laterality(), view, editor, g -> perf(s, p, "laterality", g));
                addConceptValueRow(box, "Specimen", p.specimenType(), view, editor, g -> perf(s, p, "specimenType", g));
                addConceptValueRow(box, "Specimen site", p.specimenSourceSite(), view, editor,
                        g -> perf(s, p, "specimenSourceSite", g));
                addConceptValueRow(box, "Place of service", p.placeOfService(), view, editor,
                        g -> perf(s, p, "placeOfService", g));
                addConceptValueRow(box, "Health risk", p.healthRisk(), view, editor, g -> perf(s, p, "healthRisk", g));
                if (p.normalRange() != null) {
                    box.getChildren().add(measureRow("Normal range", p.normalRange(), view, editor,
                            m -> perf(s, p, "normalRange", m)));
                }
                addParticipantsRow(box, "Participants", p.participants(), view);
                addListRow(box, "Purpose", p.purpose(), view);
                addReadonlyMeasure(box, "Timing", p.timing(), view);
            }
            case Circumstance.Request r -> {
                if (r.requestedResult() != null) {
                    box.getChildren().add(measureRow("Requested", r.requestedResult(), view, editor,
                            m -> req(s, r, "requestedResult", m)));
                }
                addConceptValueRow(box, "Priority", r.priority(), view, editor, g -> req(s, r, "priority", g));
                addConceptValueRow(box, "Disposition", r.disposition(), view, editor, g -> req(s, r, "disposition", g));
                addConceptValueRow(box, "Method", r.method(), view, editor, g -> req(s, r, "method", g));
                addConceptValueRow(box, "Device", r.device(), view, editor, g -> req(s, r, "device", g));
                addConceptValueRow(box, "Body site", r.bodySite(), view, editor, g -> req(s, r, "bodySite", g));
                addConceptValueRow(box, "Laterality", r.laterality(), view, editor, g -> req(s, r, "laterality", g));
                addConceptValueRow(box, "Place of service", r.placeOfService(), view, editor,
                        g -> req(s, r, "placeOfService", g));
                addConceptValueRow(box, "Specimen", r.specimenType(), view, editor, g -> req(s, r, "specimenType", g));
                addConceptValueRow(box, "Specimen site", r.specimenSourceSite(), view, editor,
                        g -> req(s, r, "specimenSourceSite", g));
                addListRow(box, "Triggers", r.conditionalTrigger(), view);
                renderRepetition(box, r.repetition(), view);
                addParticipantsRow(box, "Participants", r.participants(), view);
                addListRow(box, "Purpose", r.purpose(), view);
                addReadonlyMeasure(box, "Timing", r.timing(), view);
            }
            case Circumstance.Narrative n -> {
                box.getChildren().add(row("Narrative", label(n.text(), "")));
                addConceptValueRow(box, "Place of service", n.placeOfService(), view, editor,
                        g -> s.withCircumstance(new Circumstance.Narrative(n.timing(), n.purpose(), n.text(), g)));
                addListRow(box, "Purpose", n.purpose(), view);
                addReadonlyMeasure(box, "Timing", n.timing(), view);
            }
        }
    }

    /** Adds a labelled row for a single concept value, droppable to substitute it, when present. */
    private static void addConceptValueRow(VBox box, String labelText, AnfValue conceptValue, ViewProperties view,
                                   Editor editor, Function<AnfValue.Grounded, AnfStatement> rebuild) {
        if (conceptValue != null) {
            box.getChildren().add(row(labelText, conceptValueNode(conceptValue, view, editor, rebuild, true)));
        }
    }

    /** A measure row: the interval plus a drop-to-substitute measure-semantic chip. */
    private static HBox measureRow(String labelText, AnfStatement.Result result, ViewProperties view,
                                   Editor editor, Function<AnfStatement.Result, AnfStatement> rebuild) {
        if (presence(result).isPresent()) {
            return row(labelText, presenceLabel(result));
        }
        return row(labelText, label(interval(result), ""),
                conceptValueNode(result.measureSemantic(), view, editor,
                        g -> rebuild.apply(withMeasureSemantic(result, g)), false));
    }

    /** Adds a read-only measure row (no substitution), when the measure is present. */
    private static void addReadonlyMeasure(VBox box, String labelText, AnfStatement.Result result,
                                           ViewProperties view) {
        if (result != null) {
            box.getChildren().add(presence(result).isPresent()
                    ? row(labelText, presenceLabel(result))
                    : row(labelText, label(interval(result), ""), chipFor(result.measureSemantic(), view)));
        }
    }

    /** Adds a labelled row of chips for a list of values (draggable, not substitutable), when non-empty. */
    private static void addListRow(VBox box, String labelText, java.util.List<AnfValue> conceptValues,
                                   ViewProperties view) {
        if (conceptValues != null && !conceptValues.isEmpty()) {
            Node[] chips = new Node[conceptValues.size()];
            for (int i = 0; i < conceptValues.size(); i++) {
                chips[i] = chipFor(conceptValues.get(i), view);
            }
            box.getChildren().add(row(labelText, chips));
        }
    }

    /** Renders a request's repetition schedule as read-only measure rows. */
    private static void renderRepetition(VBox box, Circumstance.Repetition repetition, ViewProperties view) {
        if (repetition == null) {
            return;
        }
        addReadonlyMeasure(box, "Period start", repetition.periodStart(), view);
        addReadonlyMeasure(box, "Period duration", repetition.periodDuration(), view);
        addReadonlyMeasure(box, "Event separation", repetition.eventSeparation(), view);
        addReadonlyMeasure(box, "Event duration", repetition.eventDuration(), view);
        addReadonlyMeasure(box, "Event frequency", repetition.eventFrequency(), view);
    }

    // ── Statement rebuilders for drop-to-substitute (records are immutable) ──────

    private static AnfStatement withTopic(AnfStatement s, AnfValue.Grounded topic) {
        return s.withTopic(topic);
    }

    private static AnfStatement withSubject(AnfStatement s, AnfValue.Grounded subject) {
        return s.withSubjectOfInformation(subject);
    }

    private static AnfStatement.Result withMeasureSemantic(AnfStatement.Result r, AnfValue.Grounded m) {
        return new AnfStatement.Result(r.lowerBound(), r.upperBound(),
                r.includeLowerBound(), r.includeUpperBound(), m, r.resolution());
    }

    /** A performance with one attribute replaced: {@code slot} names it, the rest are kept. */
    private static AnfStatement perf(AnfStatement s, Circumstance.Performance p, String slot, Object v) {
        return s.withCircumstance(new Circumstance.Performance(p.timing(), p.purpose(),
                pick(slot, "disposition", v, p.disposition()),
                slot.equals("result") ? (AnfStatement.Result) v : p.result(),
                pick(slot, "healthRisk", v, p.healthRisk()),
                slot.equals("normalRange") ? (AnfStatement.Result) v : p.normalRange(),
                pick(slot, "bodySite", v, p.bodySite()),
                pick(slot, "method", v, p.method()),
                pick(slot, "laterality", v, p.laterality()),
                pick(slot, "device", v, p.device()),
                pick(slot, "approach", v, p.approach()),
                pick(slot, "specimenType", v, p.specimenType()),
                pick(slot, "specimenSourceSite", v, p.specimenSourceSite()),
                pick(slot, "placeOfService", v, p.placeOfService()),
                p.participants()));
    }

    /** A request with one attribute replaced: {@code slot} names it, the rest are kept. */
    private static AnfStatement req(AnfStatement s, Circumstance.Request r, String slot, Object v) {
        return s.withCircumstance(new Circumstance.Request(r.timing(), r.purpose(),
                pick(slot, "priority", v, r.priority()),
                slot.equals("requestedResult") ? (AnfStatement.Result) v : r.requestedResult(),
                r.repetition(), r.conditionalTrigger(),
                pick(slot, "method", v, r.method()),
                pick(slot, "disposition", v, r.disposition()),
                pick(slot, "device", v, r.device()),
                pick(slot, "bodySite", v, r.bodySite()),
                pick(slot, "laterality", v, r.laterality()),
                pick(slot, "placeOfService", v, r.placeOfService()),
                pick(slot, "specimenType", v, r.specimenType()),
                pick(slot, "specimenSourceSite", v, r.specimenSourceSite()),
                r.participants()));
    }

    private static AnfValue pick(String slot, String name, Object replacement, AnfValue kept) {
        return slot.equals(name) ? (AnfValue) replacement : kept;
    }

    /**
     * Editing hooks for a rendered statement: resolve a dropped concept and receive the
     * substituted statement. Lives here so the renderer can build the drop targets while
     * the host (which owns the view and the current statement) does the resolution and
     * re-render.
     */
    public interface Editor {
        /**
         * Resolves a dropped concept nid to a grounded value in the host's view.
         *
         * @param conceptNid the dropped concept's nid
         * @return the grounded value, or null if it does not resolve
         */
        AnfValue.Grounded resolve(long conceptNid);

        /**
         * Receives the statement after a STRUCTURAL change (drop substitution, load), to store and
         * re-render the card.
         *
         * @param updated the new statement
         */
        void onEdited(AnfStatement updated);

        /**
         * Receives the statement after a single-field edit (an editable concept field's substitute
         * or clear). The host stores it but does <strong>not</strong> re-render the card — the field
         * already shows its own new state, so re-rendering would destroy sibling fields mid-edit.
         *
         * @param updated the new statement
         */
        void onFieldEdited(AnfStatement updated);

        /**
         * The type-ahead concept search backend for the editable fields.
         *
         * @return a completer, or null when editing is unavailable
         */
        dev.ikm.komet.layout.controls.KlConceptField.Completer completer();
    }

    /**
     * The node for a concept value: an editable {@link KlConceptField} when an {@link Editor} is
     * present and the value is grounded (clear to empty, type to re-search, drop to substitute,
     * right-click for the host's menu); otherwise the existing drop-substitutable badge (read-only contexts, or
     * candidate/clarify values which have no concept to edit).
     *
     * @param conceptValue      the value to render
     * @param view      the view for live badges/search
     * @param editor    the editor, or null for read-only
     * @param rebuild   rebuilds the statement for this value position; receives a grounded concept,
     *                  or {@code null} when the field is cleared
     * @param clearable whether the field offers the clear (X) — false for a typed topic / a unit
     * @return the value node
     */
    private static Node conceptValueNode(AnfValue conceptValue, ViewProperties view, Editor editor,
                                 Function<AnfValue.Grounded, AnfStatement> rebuild, boolean clearable) {
        if (editor != null && editor.completer() != null && conceptValue instanceof AnfValue.Grounded grounded) {
            return conceptField(grounded, view, editor, rebuild, clearable);
        }
        return droppable(chipFor(conceptValue, view), editor, rebuild);
    }

    /** Builds an editable {@link KlConceptField} bound to a value position. */
    private static KlConceptField conceptField(AnfValue.Grounded conceptValue, ViewProperties view, Editor editor,
                                               Function<AnfValue.Grounded, AnfStatement> rebuild, boolean clearable) {
        KlConceptField field = new KlConceptField();
        field.viewPropertiesProperty().set(view);
        field.completerProperty().set(editor.completer());
        field.iconSizeProperty().set(CHIP_ICON_PX);
        field.setClearable(clearable);
        field.setValue(new KlConceptField.Value.Concept(conceptValue.nid(), conceptValue.label()));
        field.onSelectedProperty().set(concept -> {
            AnfValue.Grounded grounded = editor.resolve(concept.nid());
            if (grounded != null) {
                editor.onFieldEdited(rebuild.apply(grounded));
                // Normalize the displayed value to the resolved label (quiet — fires no callback).
                field.setValue(new KlConceptField.Value.Concept(grounded.nid(), grounded.label()));
            }
        });
        field.onClearedProperty().set(() -> editor.onFieldEdited(rebuild.apply(null)));
        return field;
    }

    /**
     * Renders a value as a chip node, reused by the statement card and the discovered-
     * concept inventory list. A grounded concept becomes the shared {@link KonceptBadge}
     * atom (a Komet concept drag source; presentation-only when {@code view} is null);
     * candidate and clarify values become distinct labelled badges.
     *
     * @param s    the value to render
     * @param view the view for a live, draggable badge; null renders presentation-only
     * @return the chip node
     */
    public static Node chipFor(AnfValue s, ViewProperties view) {
        return switch (s) {
            case AnfValue.Grounded g -> {
                KonceptBadge badge = (view != null)
                        ? new KonceptBadge(g.nid(), view)
                        : new KonceptBadge(PrimitiveData.publicId(g.nid()), g.label());
                badge.setIconSize(CHIP_ICON_PX);
                badge.setStyle(CHIP_FONT_STYLE);
                yield badge;
            }
            case AnfValue.Candidate c -> badge(c.provisionalLabel(),
                    CANDIDATE_STYLE + CHIP_FONT_STYLE, "candidate · " + c.disposition());
            case AnfValue.Clarify c -> badge("? " + c.field(), CLARIFY_STYLE + CHIP_FONT_STYLE, c.question());
        };
    }

    private static HBox row(String labelText, Node... nodes) {
        Label l = label(labelText + ":", "-fx-text-fill: #666666;");
        l.setMinWidth(70);
        HBox h = new HBox(6, l);
        h.setAlignment(Pos.CENTER_LEFT);
        h.getChildren().addAll(nodes);
        return h;
    }

    private static Node badge(String text, String style, String tooltip) {
        Label l = new Label(text);
        l.setStyle(style);
        if (tooltip != null && !tooltip.isBlank()) {
            l.setTooltip(new Tooltip(tooltip));
        }
        return l;
    }

    /**
     * A result as a reader says it: "Present" or "Absent" on the Presence scale, otherwise the
     * interval.
     */
    private static String interval(AnfStatement.Result r) {
        return presence(r).orElseGet(() -> bounds(r));
    }

    /**
     * "Present" or "Absent" when the result is on the Presence scale: absence is {@code [0, 0]} and
     * presence is a lower bound of one or more. The scale is known by its label, the one name the
     * record keeps for a grounded value.
     *
     * @param r the result
     * @return the word, or empty when the result is not a presence determination
     */
    public static java.util.Optional<String> presence(AnfStatement.Result r) {
        if (!(r.measureSemantic() instanceof AnfValue.Grounded g)
                || !g.label().strip().toLowerCase(Locale.ROOT).startsWith("presence")) {
            return java.util.Optional.empty();
        }
        if (r.lowerBound() != null && r.lowerBound() == 0 && r.upperBound() != null && r.upperBound() == 0) {
            return java.util.Optional.of("Absent");
        }
        if (r.lowerBound() != null && r.lowerBound() >= 1) {
            return java.util.Optional.of("Present");
        }
        return java.util.Optional.empty();
    }

    /** "Present" or "Absent", with the interval on the Presence scale as its tooltip. */
    private static Label presenceLabel(AnfStatement.Result result) {
        Label word = label(interval(result), "-fx-font-weight: bold;");
        word.setTooltip(new Tooltip(bounds(result) + " on the Presence scale"));
        return word;
    }

    private static String bounds(AnfStatement.Result r) {
        String lower = r.lowerBound() == null
                ? "(-∞"
                : (r.includeLowerBound() ? "[" : "(") + trim(r.lowerBound());
        String upper = r.upperBound() == null
                ? "∞)"
                : trim(r.upperBound()) + (r.includeUpperBound() ? "]" : ")");
        return lower + ", " + upper;
    }

    private static String trim(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d)) {
            return Long.toString((long) d);
        }
        return Double.toString(d);
    }

    private static Label label(String text, String style) {
        Label l = new Label(text);
        if (style != null && !style.isBlank()) {
            l.setStyle(style);
        }
        return l;
    }

    /**
     * Wraps a value node as a concept drop target when {@code editor} is non-null, using
     * Komet's {@link DropHelper}: a dropped Komet concept is resolved and {@code rebuild}
     * produces the substituted statement, which the editor stores and re-renders.
     */
    private static Node droppable(Node node, Editor editor, Function<AnfValue.Grounded, AnfStatement> rebuild) {
        if (editor != null && node instanceof Region region) {
            new DropHelper(region,
                    dragboard -> KometClipboard.conceptNid(dragboard).ifPresent(nid -> {
                        AnfValue.Grounded grounded = editor.resolve(nid);
                        if (grounded != null) {
                            editor.onEdited(rebuild.apply(grounded));
                        }
                    }),
                    event -> true,
                    () -> false);
        }
        return node;
    }
}
