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

import dev.ikm.tinkar.common.alert.AlertObject;
import dev.ikm.tinkar.common.alert.AlertStreams;
import dev.ikm.tinkar.common.id.PublicId;
import javafx.application.Platform;
import network.ike.komet.document.DocumentCommand;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * <em>Compare with NIH CDE Record</em> in the document card's More menu, for an IKE Document that
 * was made from a record of the NIH CDE Repository: fetches the record as the repository has it
 * now and says what differs from the record as received ({@link CdeExchange#compare}). It asks
 * nothing and changes nothing: neither the document nor the one that keeps the record.
 *
 * <p>The card's status line says in a sentence what was found, and the differences are a list in
 * Warnings and Errors. A record that was not fetched is said as every command says that it did
 * nothing, in a toast too: that is not the same as a record in which nothing differs.
 */
public final class CdeCompareCommand implements DocumentCommand {

    /** The id of the command's menu item. */
    public static final String ID = "cdeCompareRecord";

    /** The title of the list of differences in Warnings and Errors. */
    static final String TITLE = "NIH CDE record compared";

    /** The title of what it says there when nothing was compared. */
    static final String NOT_DONE = "NIH CDE record not compared";

    /** Makes the command; a service loader does. */
    public CdeCompareCommand() {
    }

    @Override
    public Place place() {
        return Place.CARD;
    }

    @Override
    public String label() {
        return "Compare with NIH CDE Record";
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String tooltip() {
        return "Fetch the record this document was made from, as the NIH CDE Repository has it now, and list what differs from the"
                + " record as it was received. Nothing is changed";
    }

    @Override
    public boolean offered(Shown shown) {
        return CdeExchange.exportable(shown.lines());
    }

    @Override
    public void run(Context context) {
        Optional<Shown> shown = context.shown();
        if (shown.isEmpty()) {
            context.status("Choose a document first.");
            return;
        }
        PublicId document = shown.get().anchor();
        context.status("Fetching the record from the NIH CDE Repository \u2026");
        CompletableFuture.supplyAsync(() -> CdeExchange.compare(document)).whenComplete((compared, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                CdeExportCommand.notDone(context, NOT_DONE, failure);
                return;
            }
            compared.list().ifPresent(list -> AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory(TITLE, list)));
            context.status(compared.sentence());
        }));
    }

    /** {@inheritDoc} The command asks nothing, so the answer is not looked at. */
    @Override
    public void run(Context context, String answer) {
        run(context);
    }
}
