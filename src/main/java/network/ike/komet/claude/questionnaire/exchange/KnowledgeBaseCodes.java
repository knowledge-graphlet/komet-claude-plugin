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
package network.ike.komet.claude.questionnaire.exchange;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.PrimitiveDataSearchResult;
import dev.ikm.tinkar.common.util.uuid.UuidUtil;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.KernelPattern;
import network.ike.komet.document.ComponentText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The concepts of the open knowledge base by the codes of terminologies. A SNOMED CT identifier
 * names its concept by the UUID made from it. Any other code is looked for among the identifiers
 * of the knowledge base with the text index, which reads every identifier, and is taken only when
 * the identifier is that code, letter for letter, and its source is that terminology.
 *
 * <p>Nothing is written, and no component is given a place in the knowledge base by being asked
 * for.
 */
final class KnowledgeBaseCodes implements CodeConcepts {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeBaseCodes.class);

    /** The most texts the index is asked for: an identifier that is one word stands first among them. */
    private static final int MOST_HITS = 200;

    /** The names of one terminology, as a record or a source of identifiers has them, without the words that say it is one. */
    private static final List<Set<String>> ONE_TERMINOLOGY = List.of(
            Set.of("ncit", "nci", "ncithesaurus"),
            Set.of("umls", "umlscui", "cui", "unifiedmedicallanguagesystem"),
            Set.of("rxnorm", "rxcui", "rxnormrxcui"),
            Set.of("snomedct", "snomed", "sctid"));

    private final ViewCalculator view;
    private final Map<String, List<Concept>> asked = new HashMap<>();

    KnowledgeBaseCodes(ViewCalculator view) {
        this.view = view;
    }

    @Override
    public List<Concept> of(String system, String code) {
        String prefix = CdeRecord.prefix(system);
        return asked.computeIfAbsent(prefix + "\n" + code, unasked -> {
            try {
                return look(prefix, code);
            } catch (Exception unread) {
                LOG.warn("The code {}:{} could not be looked up in the knowledge base", prefix, code, unread);
                return List.of();
            }
        });
    }

    private List<Concept> look(String prefix, String code) throws Exception {
        if (prefix.equals("SNOMEDCT") && code.matches("[1-9]\\d{5,17}")) {
            PublicId snomed = PublicIds.of(UuidUtil.fromSNOMED(code));
            if (PrimitiveData.get().hasPublicId(snomed)) {
                return concept(PrimitiveData.nid(snomed)).stream().toList();
            }
        }
        String words = code.replaceAll("[^\\p{L}\\p{N}]+", " ").strip().toLowerCase(Locale.ROOT);
        if (words.isEmpty()) {
            return List.of();
        }
        Set<Long> identified = new TreeSet<>();
        for (PrimitiveDataSearchResult hit : PrimitiveData.get().search("\"" + words + "\"", MOST_HITS)) {
            Latest<EntityVersion> latest = view.latest(hit.nid());
            if (latest.isPresent() && latest.get() instanceof SemanticEntityVersion identifier && identifier.active()
                    && identifier.patternNid() == KernelPattern.IDENTIFIER_PATTERN.nid() && names(identifier, prefix, code)) {
                identified.add(identifier.referencedComponentNid());
            }
        }
        return identified.stream().flatMap(nid -> concept(nid).stream()).toList();
    }

    /** Whether an identifier is the code, and its source the terminology. */
    private boolean names(SemanticEntityVersion identifier, String prefix, String code) {
        boolean same = false;
        boolean source = false;
        for (Object field : identifier.fieldValues()) {
            if (field instanceof String text) {
                same |= text.equals(code);
            } else if (field instanceof EntityFacade terminology) {
                source |= isSource(ComponentText.name(view, terminology.nid()), prefix)
                        || isSource(ComponentText.preferredName(view, terminology.nid()), prefix);
            }
        }
        return same && source;
    }

    /**
     * Whether a source of identifiers is the terminology: "LOINC Code", "LOINC code ID" and "LOINC"
     * are LOINC, "NCI Thesaurus Code" is NCIt and NCIT, and any other terminology is the source of the same name.
     *
     * @param named  the source's name in the knowledge base
     * @param prefix the terminology's short name, as {@link CdeRecord#prefix(String)} gives it
     * @return whether they are one
     */
    static boolean isSource(String named, String prefix) {
        String source = plain(named);
        String terminology = plain(prefix);
        return !source.isEmpty() && (source.equals(terminology)
                || ONE_TERMINOLOGY.stream().anyMatch(names -> names.contains(source) && names.contains(terminology)));
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("\\b(?:codes?|ids?|identifiers?|source|number)\\b", "").replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    /** The concept as Komet names it, when it is one and has a version in the view. */
    private Optional<Concept> concept(long nid) {
        if (!(EntityHandle.get(nid).entity().orElse(null) instanceof ConceptEntity<?>)) {
            return Optional.empty();
        }
        Latest<EntityVersion> latest = view.latest(nid);
        if (!latest.isPresent()) {
            return Optional.empty();
        }
        return ComponentText.leastUuid(nid).map(id -> new Concept(CdeToQuestionnaire.oneLine(ComponentText.preferredName(view, nid)), id,
                latest.get().active()));
    }
}
