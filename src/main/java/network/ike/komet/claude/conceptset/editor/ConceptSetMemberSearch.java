/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.tinkar.common.service.PrimitiveDataSearchResult;
import dev.ikm.tinkar.provider.search.Searcher;
import network.ike.komet.claude.conceptset.editor.ConceptSetMemberList.Found;
import network.ike.komet.document.LocalConcepts;
import org.eclipse.collections.api.factory.primitive.LongSets;
import org.eclipse.collections.api.set.primitive.MutableLongSet;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;

/**
 * The search within the members of a concept set, through the knowledge base's text index
 * (IKE-Network/ike-issues#1445).
 *
 * <p>What is typed is read as words. A description is found when it has every one of them, the
 * last as a word or as the start of one, since the last word is the one still being typed; the
 * concept the description is of is what is found. Searching within a set narrows it, so every word
 * is asked for: the index's own reading of plain text, which also finds a description with any one
 * of the words, would keep most of a large set.
 *
 * <p>The index answers with its best matches up to a limit, over the whole knowledge base and not
 * the set alone. When it had more, the answer says so, and a member with the words only in a name
 * other than the one its row shows may be missing from it.
 */
final class ConceptSetMemberSearch {

    /**
     * The most descriptions the index is asked for. On the SOLOR knowledge base a common word has
     * tens of thousands (heart 13,436, disease 48,816), which the index gives in about half a
     * second; a limit of ten thousand would cut both short.
     */
    static final int MOST_HITS = 100_000;

    private ConceptSetMemberSearch() {
    }

    /**
     * The concepts the text index finds for what is typed.
     *
     * @param typed the text of the search field
     * @return the concepts found, and whether the index had more than it was asked for
     */
    static Found found(String typed) {
        return found(typed, MOST_HITS);
    }

    /**
     * The concepts the text index finds for what is typed, from at most so many descriptions.
     *
     * @param typed the text of the search field
     * @param most  the most descriptions the index is asked for
     * @return the concepts found, and whether the index had more than it was asked for
     */
    static Found found(String typed, int most) {
        String query = query(typed);
        MutableLongSet concepts = LongSets.mutable.empty();
        if (query.isEmpty()) {
            return new Found(concepts, false);
        }
        try {
            Searcher searcher = new Searcher();
            try {
                PrimitiveDataSearchResult[] hits = searcher.search(query, most);
                for (PrimitiveDataSearchResult hit : hits) {
                    long concept = LocalConcepts.conceptNid(hit.nid());
                    if (concept != 0) {
                        concepts.add(concept);
                    }
                }
                return new Found(concepts, hits.length >= most);
            } finally {
                searcher.close();
            }
        } catch (IOException notRead) {
            throw new UncheckedIOException(notRead);
        }
    }

    /**
     * What is typed as the index is asked it: each word required, the last as the start of a word.
     * Punctuation is a word break: a bracket or a quotation mark is search syntax, and a name such
     * as {@code Concept set (IkeFoundation)} would pass through an unclosed bracket.
     *
     * @param typed the text of the search field
     * @return the query, empty when nothing is typed but punctuation and spaces
     */
    static String query(String typed) {
        String words = typed == null ? ""
                : typed.replaceAll("\\p{Punct}", " ").replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
        if (words.isEmpty()) {
            return "";
        }
        return "+" + words.replace(" ", " +") + "*";
    }
}
