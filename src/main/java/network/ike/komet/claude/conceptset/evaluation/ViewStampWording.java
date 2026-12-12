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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.util.time.DateTimeUtil;
import dev.ikm.tinkar.coordinate.stamp.StampCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.terms.EntityFacade;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import java.util.regex.Pattern;

/**
 * The STAMP coordinate of a view in words: its path, its position on the path, its modules and the
 * states it allows (IKE-Network/ike-issues#1445).
 *
 * <p>A concept set specification has no members of its own: it has the members a view gives it. A
 * count of them means little without the view it was counted under, so the count is shown with this
 * line, and the line changes when the view does:
 * <pre>
 * Path: Development path · Position on path: Latest · Modules: all · Allowed states: Active
 * </pre>
 * The line reads as the view's STAMP coordinate menu does. Each part is named by the concept that
 * names that property of the coordinate there, by its regular name under the view, and the parts
 * are in the menu's order. The position is {@code Latest} or the time itself; no module named is
 * {@code all}, since a version in any module is then seen; modules left out and an order of
 * modules are said only when the coordinate has them.
 */
public final class ViewStampWording {

    /** Between two parts of the line. */
    static final String BETWEEN = " \u00B7 ";

    /** What a qualified name ends in, as in "Position on path (SOLOR)"; a part's name is said without it. */
    private static final Pattern TAG = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

    private ViewStampWording() {
    }

    /**
     * The STAMP coordinate of a view in words, with its time in the time zone of this machine. Its
     * states, modules and path are named as {@link ViewNames} names them, so a view of retired
     * concepts only still reads by names.
     *
     * @param view the view
     * @return the line
     */
    public static String of(ViewCoordinateRecord view) {
        ViewCalculator calculator = ViewCalculatorWithCache.getCalculator(view);
        return of(view.stampCoordinate(), ViewNames.regularOf(calculator), ViewNames.of(calculator),
                ZoneId.systemDefault());
    }

    /**
     * The STAMP coordinate of a view in words.
     *
     * @param stamp the STAMP coordinate of the view
     * @param parts the name of a concept that names a property of the coordinate, as its menu
     *              names it
     * @param names the name of a concept, for a state, a module and the path
     * @param zone  the time zone a time other than the latest is written in
     * @return the line
     */
    public static String of(StampCoordinateRecord stamp, LongFunction<String> parts, LongFunction<String> names,
                            ZoneId zone) {
        List<String> line = new ArrayList<>();
        line.add(part(KometConcept.PATH_FOR_PATH_COORDINATE, parts)
                + names.apply(stamp.stampPosition().getPathForPositionNid()));
        line.add(part(KometConcept.POSITION_ON_PATH, parts)
                + DateTimeUtil.format(stamp.stampPosition().time(), DateTimeUtil.FORMATTER, zone));
        // No module named is no restriction: a version in any module is seen.
        line.add(part(KometConcept.MODULES_FOR_STAMP_COORDINATE, parts)
                + (stamp.moduleNids().isEmpty() ? "all" : sorted(stamp.moduleNids().toArray(), names)));
        if (!stamp.excludedModuleNids().isEmpty()) {
            line.add(part(KometConcept.MODULE_EXCLUSION_SET_FOR_STAMP_COORDINATE, parts)
                    + sorted(stamp.excludedModuleNids().toArray(), names));
        }
        line.add(part(KometConcept.ALLOWED_STATES_FOR_STAMP_COORDINATE, parts) + states(stamp.allowedStates(), names));
        if (!stamp.modulePriorityNidList().isEmpty()) {
            // An order is said in its order.
            line.add(part(KometConcept.MODULE_PREFERENCE_ORDER_FOR_STAMP_COORDINATE, parts)
                    + String.join(", ", named(stamp.modulePriorityNidList().toArray(), names)));
        }
        return String.join(BETWEEN, line);
    }

    private static String part(EntityFacade property, LongFunction<String> parts) {
        return TAG.matcher(parts.apply(property.nid())).replaceFirst("") + ": ";
    }

    private static String states(StateSet allowed, LongFunction<String> names) {
        List<String> named = new ArrayList<>();
        allowed.toEnumSet().forEach(state -> named.add(names.apply(state.nid())));
        return named.isEmpty() ? "none" : String.join(", ", named);
    }

    private static String sorted(long[] nids, LongFunction<String> names) {
        List<String> named = named(nids, names);
        named.sort(String.CASE_INSENSITIVE_ORDER);
        return String.join(", ", named);
    }

    private static List<String> named(long[] nids, LongFunction<String> names) {
        List<String> named = new ArrayList<>();
        for (long nid : nids) {
            named.add(names.apply(nid));
        }
        return named;
    }
}
