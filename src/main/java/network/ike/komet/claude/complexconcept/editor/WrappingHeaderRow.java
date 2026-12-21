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
package network.ike.komet.claude.complexconcept.editor;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyDoubleWrapper;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * The controls of a clause's header: on one line where the header is wide enough for all of
 * them, and on as many lines as they need where it is not. In a row that cannot wrap, a narrow
 * card cuts every control short and draws one over another; here no control is cut short while
 * the row is at least as wide as its widest group.
 *
 * <p>The controls come in {@linkplain Group groups} that stay together on a line: a label with
 * what it labels, or the segments of one choice. A choice whose segments are wider than the row
 * is stacked: its segments stand one above another, each as wide as the widest, beside the
 * choice's label. A stacked segment has the pseudo-class {@code stacked}.
 *
 * <p>The row has no content bias, so it is asked for its height with no width. It answers with
 * the height it needs at the width it was last laid out at, and asks to be laid out again when
 * a layout shows that this height has changed. A change of width therefore takes two layout
 * passes to settle, and after them nothing more is asked. Its preferred width is the width of
 * the one line, whatever width it has, so a host that gives it that width never sees it wrap.
 */
final class WrappingHeaderRow extends Pane {

    private static final PseudoClass STACKED = PseudoClass.getPseudoClass("stacked");

    /** The space between two lines. */
    private static final double LINE_GAP = 3;

    /**
     * Controls that stay together on a line.
     *
     * @param lead      what stands before the parts and names them; null when nothing does
     * @param parts     the parts, side by side
     * @param leadGap   the space between the lead and the first part
     * @param partGap   the space between two parts
     * @param stackable whether the parts stand one above another where the row has no room for
     *                  them side by side
     */
    record Group(Node lead, List<? extends Node> parts, double leadGap, double partGap, boolean stackable) {

        /** Copies the parts. */
        Group {
            parts = List.copyOf(parts);
        }

        /**
         * @param control a control
         * @return the control as a group of its own
         */
        static Group of(Node control) {
            return new Group(null, List.of(control), 0, 0, false);
        }

        /**
         * @param label what names the control
         * @param control the control
         * @param gap the space between them
         * @return the label and its control, kept together
         */
        static Group labelled(Node label, Node control, double gap) {
            return new Group(label, List.of(control), gap, 0, false);
        }

        /**
         * @param label     what names the choice; null when nothing does
         * @param segments  the segments of the choice, touching each other
         * @param gap       the space between the label and the first segment
         * @param stackable whether the segments stand one above another in a narrow row
         * @return the segments of one choice, kept together
         */
        static Group choice(Node label, List<? extends Node> segments, double gap, boolean stackable) {
            return new Group(label, segments, gap, 0, stackable);
        }

        private List<Node> nodes() {
            List<Node> nodes = new ArrayList<>(parts.size() + 1);
            if (lead != null) {
                nodes.add(lead);
            }
            nodes.addAll(parts);
            return nodes;
        }
    }

    /** Where a control is put. */
    private record Placed(Node node, double x, double y, double width, double height) {
    }

    /** A group as it is laid out: its size, and the height of its first line. */
    private record Box(Group group, boolean stacked, double width, double height, double firstLine) {
    }

    /** Every control's place at one width. */
    private record Arrangement(List<Placed> placed, List<Group> stacked, double width, double height,
                               double firstLineCenter) {
    }

    private final List<Group> groups;
    private final DoubleSupplier gap;
    private final ReadOnlyDoubleWrapper firstLineCenter = new ReadOnlyDoubleWrapper(this, "firstLineCenter");
    /** The width of the last layout; nothing before the first one. */
    private double laidOutWidth = -1;
    /** The height last answered when asked with no width. */
    private double answeredHeight = -1;
    /** The width and height the row last asked a new layout for, so each is asked for once. */
    private double askedWidth = -1;
    private double askedHeight = -1;

    /**
     * @param gap    the space between two groups on a line, read at each layout
     * @param groups the groups, in reading order
     */
    WrappingHeaderRow(DoubleSupplier gap, List<Group> groups) {
        this.gap = gap;
        this.groups = List.copyOf(groups);
        getStyleClass().add("cc-wrapping-header");
        for (Group group : this.groups) {
            getChildren().addAll(group.nodes());
        }
    }

    /**
     * The middle of the first line, from the top of the row: where a control beside the row
     * stands to be on the line of the row's first control.
     *
     * @return the property
     */
    ReadOnlyDoubleProperty firstLineCenterProperty() {
        return firstLineCenter.getReadOnlyProperty();
    }

    @Override
    protected double computeMinWidth(double height) {
        return leftRight();
    }

    @Override
    protected double computePrefWidth(double height) {
        return leftRight() + arrange(Double.MAX_VALUE).width();
    }

    @Override
    protected double computeMinHeight(double width) {
        return computePrefHeight(width);
    }

    @Override
    protected double computePrefHeight(double width) {
        if (width >= 0) {
            return topBottom() + arrange(width - leftRight()).height();
        }
        answeredHeight = topBottom() + arrange(laidOutWidth < 0 ? Double.MAX_VALUE : laidOutWidth - leftRight()).height();
        return answeredHeight;
    }

    @Override
    protected void layoutChildren() {
        double left = snappedLeftInset();
        double top = snappedTopInset();
        laidOutWidth = getWidth();
        Arrangement arrangement = arrange(laidOutWidth - leftRight());
        for (Placed placed : arrangement.placed()) {
            placed.node().resizeRelocate(left + placed.x(), top + placed.y(), placed.width(), placed.height());
        }
        for (Group group : groups) {
            if (group.stackable()) {
                boolean stacked = arrangement.stacked().contains(group);
                group.parts().forEach(part -> part.pseudoClassStateChanged(STACKED, stacked));
            }
        }
        firstLineCenter.set(top + arrangement.firstLineCenter());
        // The height was answered before this width was known. The hosts above ask again only
        // when told to, and a request made during their layout does not reach them.
        double needed = topBottom() + arrangement.height();
        if (needed != answeredHeight && (laidOutWidth != askedWidth || needed != askedHeight)) {
            askedWidth = laidOutWidth;
            askedHeight = needed;
            Platform.runLater(this::requestLayout);
        }
    }

    private double leftRight() {
        return snappedLeftInset() + snappedRightInset();
    }

    private double topBottom() {
        return snappedTopInset() + snappedBottomInset();
    }

    private double widthOf(Node node) {
        return snapSizeX(node.prefWidth(-1));
    }

    private double heightOf(Node node) {
        return snapSizeY(node.prefHeight(-1));
    }

    /** A group's size: side by side where that fits or the group cannot stack, stacked otherwise. */
    private Box box(Group group, double available) {
        double lead = group.lead() == null ? 0 : widthOf(group.lead()) + group.leadGap();
        double leadHeight = group.lead() == null ? 0 : heightOf(group.lead());
        double side = lead + group.partGap() * (group.parts().size() - 1);
        double tallest = leadHeight;
        double widest = 0;
        double column = 0;
        for (Node part : group.parts()) {
            side += widthOf(part);
            tallest = Math.max(tallest, heightOf(part));
            widest = Math.max(widest, widthOf(part));
            column += heightOf(part);
        }
        if (!group.stackable() || group.parts().size() < 2 || side <= available) {
            return new Box(group, false, side, tallest, tallest);
        }
        double firstLine = Math.max(leadHeight, heightOf(group.parts().getFirst()));
        double firstPartTop = snapPositionY((firstLine - heightOf(group.parts().getFirst())) / 2);
        return new Box(group, true, lead + widest, firstPartTop + column, firstLine);
    }

    /** Every control's place when the row has this much room for them. */
    private Arrangement arrange(double available) {
        double between = gap.getAsDouble();
        List<List<Box>> lines = new ArrayList<>();
        List<Box> line = new ArrayList<>();
        double x = 0;
        for (Group group : groups) {
            Box box = box(group, available);
            if (!line.isEmpty() && x + box.width() > available) {
                lines.add(line);
                line = new ArrayList<>();
                x = 0;
            }
            line.add(box);
            x += box.width() + between;
        }
        if (!line.isEmpty()) {
            lines.add(line);
        }
        List<Placed> placed = new ArrayList<>();
        List<Group> stacked = new ArrayList<>();
        double width = 0;
        double y = 0;
        double center = 0;
        for (int i = 0; i < lines.size(); i++) {
            double firstLine = 0;
            for (Box box : lines.get(i)) {
                firstLine = Math.max(firstLine, box.firstLine());
            }
            double lineHeight = 0;
            x = 0;
            for (Box box : lines.get(i)) {
                double boxTop = y + snapPositionY((firstLine - box.firstLine()) / 2);
                place(box, x, boxTop, available, placed);
                if (box.stacked()) {
                    stacked.add(box.group());
                }
                lineHeight = Math.max(lineHeight, boxTop - y + box.height());
                x += box.width() + between;
            }
            width = Math.max(width, x - between);
            if (i == 0) {
                center = firstLine / 2;
            }
            y += lineHeight + LINE_GAP;
        }
        return new Arrangement(placed, stacked, width, Math.max(0, y - LINE_GAP), center);
    }

    /** Places a group's controls; a control that would pass the row's edge ends at the edge. */
    private void place(Box box, double x, double top, double available, List<Placed> placed) {
        Group group = box.group();
        double nextX = x;
        if (group.lead() != null) {
            double height = heightOf(group.lead());
            placed.add(new Placed(group.lead(), nextX, top + snapPositionY((box.firstLine() - height) / 2),
                    fit(widthOf(group.lead()), nextX, available), height));
            nextX += widthOf(group.lead()) + group.leadGap();
        }
        if (box.stacked()) {
            double widest = box.width() - (nextX - x);
            double partTop = top + snapPositionY((box.firstLine() - heightOf(group.parts().getFirst())) / 2);
            for (Node part : group.parts()) {
                double height = heightOf(part);
                placed.add(new Placed(part, nextX, partTop, fit(widest, nextX, available), height));
                partTop += height;
            }
            return;
        }
        for (Node part : group.parts()) {
            double height = heightOf(part);
            placed.add(new Placed(part, nextX, top + snapPositionY((box.height() - height) / 2),
                    fit(widthOf(part), nextX, available), height));
            nextX += widthOf(part) + group.partGap();
        }
    }

    private static double fit(double width, double x, double available) {
        return Math.min(width, Math.max(0, available - x));
    }
}
