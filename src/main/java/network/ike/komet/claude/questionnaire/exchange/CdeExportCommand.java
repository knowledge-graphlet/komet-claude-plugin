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

import dev.ikm.komet.kview.controls.Toast;
import dev.ikm.tinkar.common.alert.AlertObject;
import dev.ikm.tinkar.common.alert.AlertStreams;
import dev.ikm.tinkar.common.id.PublicId;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.stage.FileChooser;
import network.ike.komet.document.DocumentCommand;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * <em>Export NIH CDE XML…</em> in the document card's More menu, for an IKE Document that was made
 * from a record of the NIH CDE Repository: writes the record as NLM's XML to a file the person
 * chooses ({@link CdeExchange#prepare} and {@link CdeExchange#write}). The file is the record as
 * received; where the record's fields do not give the document's questionnaire back, the
 * questionnaire is kept beside them, in the record's properties.
 *
 * <p>The card's status line says in a sentence what was written, and what the author should know
 * of is a list in Warnings and Errors. A document that is not exported is said in a toast and in
 * the same list.
 */
public final class CdeExportCommand implements DocumentCommand {

    /** The id of the command's menu item. */
    public static final String ID = "cdeExportRecordXml";

    /** The title of what the command says in Warnings and Errors. */
    static final String TITLE = "NIH CDE XML exported";

    /** The title of what it says there when nothing is written. */
    static final String NOT_DONE = "NIH CDE XML not exported";

    /** Makes the command; a service loader does. */
    public CdeExportCommand() {
    }

    @Override
    public Place place() {
        return Place.CARD;
    }

    @Override
    public String label() {
        return "Export NIH CDE XML\u2026";
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String tooltip() {
        return "Write the record of the NIH CDE Repository that this document was made from to a file, as the repository's XML:"
                + " the record as received, with this document's questionnaire kept beside it where the record's fields do not give it back";
    }

    @Override
    public boolean offered(Shown shown) {
        return CdeExchange.exportable(shown.lines());
    }

    @Override
    public void run(Context context) {
        export(context, prepared -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Export NIH CDE XML");
            chooser.setInitialFileName(prepared.fileName());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("XML", "*.xml"));
            File chosen = chooser.showSaveDialog(context.window());
            return Optional.ofNullable(chosen).map(File::toPath);
        });
    }

    /**
     * {@inheritDoc}
     *
     * <p>The answer is the file to write, or a folder, in which the file gets the name the chooser
     * would offer.
     */
    @Override
    public void run(Context context, String answer) {
        export(context, prepared -> {
            try {
                Path given = Path.of(answer.strip());
                if (!given.isAbsolute()) {
                    throw new CdeExchange.NotDone("Give the full path of the file or the folder to write to.");
                }
                return Optional.of(Files.isDirectory(given) ? given.resolve(prepared.fileName()) : given);
            } catch (InvalidPathException notAPath) {
                throw new CdeExchange.NotDone("\"" + answer + "\" is not the path of a file or a folder.");
            }
        });
    }

    /** Makes the record off the JavaFX thread, asks on it where the file goes, and writes the file off it. */
    private void export(Context context, Function<CdeExchange.Prepared, Optional<Path>> where) {
        Optional<Shown> shown = context.shown();
        if (shown.isEmpty()) {
            context.status("Choose a document first.");
            return;
        }
        if (shown.get().pending()) {
            context.status("Save or discard the edit first: the file has the document as last saved.");
            return;
        }
        PublicId document = shown.get().anchor();
        context.status("Making the record's XML \u2026");
        CompletableFuture.supplyAsync(() -> CdeExchange.prepare(document)).whenComplete((prepared, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                notDone(context, NOT_DONE, failure);
                return;
            }
            Optional<Path> file;
            try {
                file = where.apply(prepared);
            } catch (CdeExchange.NotDone notGiven) {
                notDone(context, NOT_DONE, notGiven);
                return;
            }
            if (file.isEmpty()) {
                context.status("Nothing was written.");
                return;
            }
            CompletableFuture.supplyAsync(() -> CdeExchange.write(prepared, file.get())).whenComplete((written, notWritten) -> Platform.runLater(() -> {
                if (notWritten != null) {
                    notDone(context, NOT_DONE, notWritten);
                    return;
                }
                written.list().ifPresent(list -> AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory(TITLE, list)));
                context.status(written.sentence());
            }));
        }));
    }

    /**
     * Says why a command did nothing: on the status line, in a toast, and in Warnings and Errors.
     * Call on the JavaFX thread.
     *
     * @param context where the command ran
     * @param title   the title in Warnings and Errors
     * @param failure the failure, whose message is the reason in words for the person
     */
    static void notDone(Context context, String title, Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && !(cause instanceof CdeExchange.NotDone)) {
            cause = cause.getCause();
        }
        String reason = cause.getMessage() == null || cause.getMessage().isBlank() ? cause.getClass().getSimpleName() : cause.getMessage();
        context.status(reason);
        AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory(title, reason));
        Node from = context.node();
        if (from != null && from.getScene() != null && from.getScene().getWindow() != null) {
            new Toast(from).show(Toast.Status.FAILURE, reason);
        }
    }
}
