/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.coordinate.language.LanguageCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.evaluation.ViewNames;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;

import java.util.function.LongFunction;
import java.util.stream.LongStream;

/**
 * How the operators of a concept set specification are named in its outline
 * (IKE-Network/ike-issues#1445). The names are descriptions in the knowledge base, chosen by the
 * language and the dialects of a view, so a way of naming is a view: the starter set gives each
 * ECL construct its ECL spelling as a description that is preferred in the ECL dialect, and a
 * view with that dialect first reads {@code <<} where another reads "Descendant or self of".
 * No JavaFX.
 */
public enum OperatorNames {

    /** The names of the view's own language and dialects: an operator reads by its name. */
    VIEW("Our names"),

    /** The ECL dialect first: an operator reads as ECL spells it, where ECL has a spelling. */
    ECL("ECL symbols");

    private final String label;

    OperatorNames(String label) {
        this.label = label;
    }

    /** @return the words a person picks this way of naming by */
    public String label() {
        return label;
    }

    /**
     * The view that names operators this way.
     *
     * @param view the view a specification is shown under
     * @return the view itself, or the same view with the ECL dialect ahead of its own dialects in
     *         each of its languages
     */
    public ViewCalculator calculator(ViewCalculator view) {
        if (this == VIEW) {
            return view;
        }
        long eclDialect = IkePattern.ECL_DIALECT_PATTERN.nid();
        ViewCoordinateRecord record = view.viewCoordinateRecord();
        MutableList<LanguageCoordinateRecord> languages = Lists.mutable.empty();
        for (LanguageCoordinateRecord language : record.languageCoordinateList()) {
            long[] own = language.dialectPatternPreferenceNidList() == null ? new long[0]
                    : language.dialectPatternPreferenceNidList().toArray();
            long[] dialects = LongStream.concat(LongStream.of(eclDialect),
                    LongStream.of(own).filter(dialect -> dialect != eclDialect)).toArray();
            languages.add(language.withDialectPatternPreferenceNidList(LongIds.list.of(dialects)));
        }
        return ViewCalculatorWithCache.getCalculator(record.withLanguageCoordinateList(languages.toImmutable()));
    }

    /**
     * The names an editor shows, this way of naming: what an editor is given as its description
     * resolver.
     *
     * @param view the view a specification is shown under
     * @return from a component's nid to its name under {@link #calculator(ViewCalculator)}, as
     *         {@link ViewNames} names it: a component that view has no description for, as a
     *         retired concept under a view of active ones or an active one under a view of retired
     *         ones, is named with active and retired versions allowed, and a component with no
     *         description at all reads by its public identifier, never by its nid
     */
    public LongFunction<String> resolver(ViewCalculator view) {
        return ViewNames.of(calculator(view));
    }
}
