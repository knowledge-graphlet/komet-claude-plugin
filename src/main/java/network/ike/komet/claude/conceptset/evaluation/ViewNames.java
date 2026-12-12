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

import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.terms.State;
import network.ike.komet.document.ComponentText;

import java.util.Optional;
import java.util.function.LongFunction;

/**
 * The names a reader of a view is shown for the members of a concept set, for the concepts its
 * specification names, and for the status, modules and path of the view itself
 * (IKE-Network/ike-issues#1445).
 *
 * <p>A view names a concept by a description it sees, and a view does not see every description:
 * a view of retired concepts only sees no active description, and the descriptions of a retired
 * concept are as a rule still active, as are those of the view's own status, modules and path. Read
 * by that view alone, each would be shown by its identifier. So a concept the view has no
 * description for is named as the same view names it with active and retired versions in any module
 * allowed: the view's language, time and path still choose the name. A concept with no description
 * at all reads by its public identifier, never by its nid.
 *
 * <p>A view that allows no active version is not asked at all. A description is read through its
 * pattern, an active component such a view does not see, and the read of a retired description
 * fails there for want of it.
 */
public final class ViewNames {

    private ViewNames() {
    }

    /**
     * The names under a view.
     *
     * @param view the view a reader is looking through
     * @return from a component's nid to its name
     */
    public static LongFunction<String> of(ViewCalculator view) {
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        ViewCalculator whateverStatus = ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE)
                        .withModuleNids(LongIds.set.empty()).withExcludedModuleNids(LongIds.set.empty())));
        boolean readsDescriptions = coordinate.stampCoordinate().allowedStates().contains(State.ACTIVE);
        return nid -> (readsDescriptions ? named(view, nid) : Optional.<String>empty())
                .or(() -> named(whateverStatus, nid))
                .orElseGet(() -> ComponentText.identifier(nid));
    }

    /**
     * The regular names under a view: the name the view's coordinate menus give a concept that
     * names a property of a coordinate, whatever kind of name the view prefers elsewhere. A concept
     * with no regular name the view sees is named as {@link #of(ViewCalculator)} names it.
     *
     * @param view the view a reader is looking through
     * @return from a component's nid to its regular name
     */
    public static LongFunction<String> regularOf(ViewCalculator view) {
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        // Read with active versions allowed, for the reason the class gives.
        ViewCalculator reading = coordinate.stampCoordinate().allowedStates().contains(State.ACTIVE) ? view
                : ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                        coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE)));
        LongFunction<String> otherwise = of(view);
        return nid -> reading.getRegularDescriptionText(nid).filter(text -> !text.isBlank())
                .orElseGet(() -> otherwise.apply(nid));
    }

    /**
     * The names under a view, from its coordinate.
     *
     * @param view the coordinate of the view a reader is looking through
     * @return from a component's nid to its name
     */
    public static LongFunction<String> of(ViewCoordinateRecord view) {
        return of(ViewCalculatorWithCache.getCalculator(view));
    }

    private static Optional<String> named(ViewCalculator view, long nid) {
        return view.getDescriptionText(nid).filter(text -> !text.isBlank());
    }
}
