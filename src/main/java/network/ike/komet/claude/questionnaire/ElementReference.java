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
package network.ike.komet.claude.questionnaire;

import java.util.Locale;
import java.util.Optional;

/**
 * A reference from a form to what it was taken from in a registry of data elements: a data
 * element, or a form, written {@code registry:id}, as {@code nih-cde:OuzUhJWlcv}. The registry is
 * one this class knows, so the reference can be shown by the registry's name and opened in it; a
 * reference to a registry it does not know is shown as written, and opens nothing.
 *
 * @param registry the registry, when the reference names one this class knows
 * @param id       the identifier within the registry; the whole reference when no registry is known
 */
public record ElementReference(Optional<Registry> registry, String id) {

    /** The registries a reference may name. */
    public enum Registry {
        /** The NIH Common Data Element Repository, which names an element and a form by a tiny id. */
        NIH_CDE("nih-cde", "NIH CDE", "https://cde.nlm.nih.gov/deView?tinyId=", "https://cde.nlm.nih.gov/formView?tinyId=");

        private final String scheme;
        private final String name;
        private final String elementUrl;
        private final String formUrl;

        Registry(String scheme, String name, String elementUrl, String formUrl) {
            this.scheme = scheme;
            this.name = name;
            this.elementUrl = elementUrl;
            this.formUrl = formUrl;
        }

        /** @return the word a reference names the registry by, before the colon */
        public String scheme() {
            return scheme;
        }

        /** @return the registry's name, as a person reads it */
        public String displayName() {
            return name;
        }
    }

    /** What a reference is to. */
    public enum Target {
        /** One data element. */
        ELEMENT,
        /** A form, or a bundle of elements. */
        FORM
    }

    /**
     * Reads a reference.
     *
     * @param written the reference as the block writes it
     * @return the reference
     */
    public static ElementReference parse(String written) {
        String text = written == null ? "" : written.strip();
        int colon = text.indexOf(':');
        if (colon > 0) {
            String scheme = text.substring(0, colon).toLowerCase(Locale.ROOT);
            for (Registry registry : Registry.values()) {
                if (registry.scheme().equals(scheme)) {
                    return new ElementReference(Optional.of(registry), text.substring(colon + 1).strip());
                }
            }
        }
        return new ElementReference(Optional.empty(), text);
    }

    /** @return the reference as a person reads it: the registry's name and the identifier */
    public String text() {
        return registry.map(known -> known.displayName() + " " + id).orElse(id);
    }

    /**
     * Where the reference opens.
     *
     * @param target whether it is to an element or to a form
     * @return the address in the registry; empty when the registry is not known, or the identifier
     *         is not one a registry's address can carry
     */
    public Optional<String> url(Target target) {
        if (registry.isEmpty() || !id.matches("[A-Za-z0-9_-]+")) {
            return Optional.empty();
        }
        return Optional.of(switch (target) {
            case ELEMENT -> registry.get().elementUrl;
            case FORM -> registry.get().formUrl;
        } + id);
    }
}
