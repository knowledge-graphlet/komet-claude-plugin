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

import network.ike.komet.claude.conceptset.ConceptSetMemberExport;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;

/**
 * What the editor's Export… writes the members of the set through, as a file of tab-separated
 * text: the host knows which concept names the set that is being specified and the view a member's
 * status is read under ({@link ConceptSetMemberExport} does the work).
 */
public interface ConceptSetMemberExporter {

    /**
     * A name to offer for the file, from the name of the set. Called on the JavaFX application
     * thread, before a person is asked where the file goes.
     *
     * @return the file name, with its extension
     */
    String fileName();

    /**
     * Writes the members to a file. Called off the JavaFX application thread: a set can have
     * hundreds of thousands of members.
     *
     * @param file      the file to write; one that is there already is replaced
     * @param members   the members, and the view they were worked out under
     * @param eclText   the ECL text of the specification the members are of; null when it has none
     * @param names     the name of a concept as the list of members shows it; asked from several
     *                  threads at once
     * @param cancelled whether the export is given up; an export given up leaves no file
     * @return what was written, or why nothing was
     */
    ConceptSetMemberExport.Exported export(Path file, ConceptSetSpecificationResult members, String eclText,
                                           LongFunction<String> names, BooleanSupplier cancelled);
}
