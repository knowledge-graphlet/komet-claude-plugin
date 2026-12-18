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

import network.ike.komet.claude.questionnaire.ElementReference.Registry;
import network.ike.komet.claude.questionnaire.ElementReference.Target;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A reference from a form to a registry's data element or form. */
class ElementReferenceTest {

    @Test
    void aReferenceToAKnownRegistryIsNamedAndOpens() {
        ElementReference reference = ElementReference.parse("nih-cde:OuzUhJWlcv");

        assertEquals(new ElementReference(Optional.of(Registry.NIH_CDE), "OuzUhJWlcv"), reference);
        assertEquals("NIH CDE OuzUhJWlcv", reference.text());
        assertEquals(Optional.of("https://cde.nlm.nih.gov/deView?tinyId=OuzUhJWlcv"), reference.url(Target.ELEMENT));
        assertEquals(Optional.of("https://cde.nlm.nih.gov/formView?tinyId=OuzUhJWlcv"), reference.url(Target.FORM));
        assertEquals(reference, ElementReference.parse(" NIH-CDE:OuzUhJWlcv "), "the registry's word is read in either case");
    }

    @Test
    void aReferenceToAnUnknownRegistryIsShownAsWrittenAndOpensNothing() {
        ElementReference reference = ElementReference.parse("caDSR:2179689");

        assertEquals(new ElementReference(Optional.empty(), "caDSR:2179689"), reference);
        assertEquals("caDSR:2179689", reference.text());
        assertEquals(Optional.empty(), reference.url(Target.ELEMENT));
    }

    @Test
    void anIdentifierAnAddressCannotCarryOpensNothing() {
        assertEquals(Optional.empty(), ElementReference.parse("nih-cde:a b&c=d").url(Target.ELEMENT));
        assertEquals(Optional.empty(), ElementReference.parse("nih-cde:").url(Target.FORM));
    }
}
