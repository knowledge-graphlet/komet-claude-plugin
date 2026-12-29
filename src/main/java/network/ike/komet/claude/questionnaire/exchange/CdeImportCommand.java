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
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import javafx.application.Platform;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextInputDialog;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import network.ike.komet.document.DocumentCommand;
import network.ike.komet.document.KeptHereDocuments;

import java.io.File;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * <em>New Document from NIH CDE Record…</em> in the journal's Documents tray: asks for a record of
 * the NIH CDE Repository by its identifier or as a file, and makes an IKE Document of it with its
 * questionnaire block, and a second document that keeps the record as received
 * ({@link CdeExchange#bring}). Both are saved only in this knowledge base. A record that is here
 * already is compared instead: the document that is here opens as it is when nothing differs, or
 * when the record could not be fetched, which the status line says.
 *
 * <p>What the import left out or wrote in another way is a list in Warnings and Errors, and so is
 * what differs from the record as it was received before; the tray's status line says in a
 * sentence what was made, or that nothing was. A record that is not brought in is said in
 * a toast and in the same list.
 */
public final class CdeImportCommand implements DocumentCommand {

    /** The id of the command's menu item. */
    public static final String ID = "cdeNewDocumentFromRecord";

    /** The title of what the command says in Warnings and Errors. */
    static final String TITLE = "NIH CDE record brought in";

    /** The title of what it says there when a record is not brought in. */
    static final String NOT_DONE = "NIH CDE record not brought in";

    private static final String CHOSE_FILE = "\u0000file";

    /** Makes the command; a service loader does. */
    public CdeImportCommand() {
    }

    @Override
    public Place place() {
        return Place.TRAY;
    }

    @Override
    public String label() {
        return "New Document from NIH CDE Record\u2026";
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String tooltip() {
        return "Fetch a record of the NIH CDE Repository by its identifier, or read one from a file, and make an IKE Document of it"
                + " with its questionnaire. The record as received is kept in a second document. For a record that is here already,"
                + " open its document and compare the record; make new documents only when the record has changed";
    }

    @Override
    public void run(Context context) {
        Optional<String> refused = KeptHereDocuments.refusedHere();
        if (refused.isPresent()) {
            context.status(refused.get());
            return;
        }
        ask(context.window()).ifPresent(answer -> run(context, answer));
    }

    @Override
    public void run(Context context, String answer) {
        CdeExchange.Asked asked;
        try {
            asked = CdeExchange.asked(answer);
        } catch (CdeExchange.NotDone notOne) {
            CdeExportCommand.notDone(context, NOT_DONE, notOne);
            return;
        }
        context.status(switch (asked) {
            case CdeExchange.Identifier(String id) -> "Fetching " + id + " from the NIH CDE Repository \u2026";
            case CdeExchange.RecordFile(java.nio.file.Path file) -> "Reading " + file.getFileName() + " \u2026";
        });
        EditCoordinate edit = context.edit();
        CompletableFuture.supplyAsync(() -> CdeExchange.bring(asked, edit)).whenComplete((brought, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                CdeExportCommand.notDone(context, NOT_DONE, failure);
                return;
            }
            toWarningsAndErrors(brought);
            context.made(brought.document(), brought.title(), brought.sentence());
        }));
    }

    /**
     * Lists in Warnings and Errors what the author should know of an import, and what differs from
     * the record as it was received before. The differences go last, since the newest stands first
     * there. Call on the JavaFX thread.
     *
     * @param brought what the import gave
     */
    public static void toWarningsAndErrors(CdeExchange.Brought brought) {
        brought.list().ifPresent(list -> AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory(TITLE, list)));
        brought.differences().ifPresent(list -> AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory(CdeCompareCommand.TITLE, list)));
    }

    /**
     * Asks which record: its identifier, typed or pasted, or a file, chosen in the system's file
     * chooser. Call on the JavaFX thread.
     *
     * @param owner the window the dialog belongs to, or null
     * @return the identifier or the file's full path; empty when the person cancelled
     */
    private static Optional<String> ask(Window owner) {
        ButtonType file = new ButtonType("Choose File\u2026", ButtonBar.ButtonData.LEFT);
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("New Document from NIH CDE Record");
        dialog.setHeaderText("Give the record's identifier at the NIH CDE Repository, as FJKBiPuDC, or choose a file of the record.");
        dialog.setContentText("Identifier:");
        dialog.getDialogPane().setId("cdeNewDocumentFromRecordDialog");
        dialog.getEditor().setId("cdeNewDocumentFromRecordIdentifier");
        dialog.getEditor().setPrefColumnCount(32);
        dialog.getDialogPane().getButtonTypes().add(file);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(dialog.getEditor().textProperty().isEmpty());
        dialog.setResultConverter(button -> button == ButtonType.OK ? dialog.getEditor().getText() : button == file ? CHOSE_FILE : null);
        Optional<String> answer = dialog.showAndWait().map(String::strip).filter(text -> !text.isEmpty());
        if (answer.isPresent() && answer.get().equals(CHOSE_FILE.strip())) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose a Record of the NIH CDE Repository");
            chooser.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("NIH CDE record, XML or JSON", "*.xml", "*.json"),
                    new FileChooser.ExtensionFilter("All files", "*.*"));
            File chosen = chooser.showOpenDialog(owner);
            return Optional.ofNullable(chosen).map(File::getAbsolutePath);
        }
        return answer;
    }
}
