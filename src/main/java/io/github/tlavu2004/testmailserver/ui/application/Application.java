/*
 * Copyright 2024 (c) Truong Le Anh Vu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.tlavu2004.testmailserver.ui.application;

import java.io.IOException;
import java.util.Objects;

import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.tlavu2004.testmailserver.MailServer;
import io.github.tlavu2004.testmailserver.ui.event.UIEventBus;
import io.github.tlavu2004.testmailserver.ui.i18n.FxMessages;
import io.github.tlavu2004.testmailserver.ui.i18n.I18n;
import io.github.tlavu2004.testmailserver.ui.pane.MailboxesPane;
import io.github.tlavu2004.testmailserver.ui.pane.POP3Pane;
import io.github.tlavu2004.testmailserver.ui.pane.SMTPPane;

/**
 * A JavaFX application for MailServer.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class Application extends javafx.application.Application {
    private static final Logger logger = LoggerFactory.getLogger(Application.class);

    private static String resourceUrl(String path) {
        return Objects.requireNonNull(Application.class.getResource(path), path).toExternalForm();
    }

    @Override
    public void start(Stage stage) {
        UIEventBus.setEnabled(true);

        final SMTPPane smtpPane = new SMTPPane();
        final Tab smtpTab = new Tab();
        smtpTab.textProperty().bind(FxMessages.text("smtp.tab"));
        smtpTab.setContent(smtpPane);
        smtpTab.setClosable(false);

        final POP3Pane pop3Pane = new POP3Pane();
        final Tab pop3Tab = new Tab();
        pop3Tab.textProperty().bind(FxMessages.text("pop3.tab"));
        pop3Tab.setContent(pop3Pane);
        pop3Tab.setClosable(false);

        final MailboxesPane mailboxesPane = new MailboxesPane();
        final Tab mailboxesTab = new Tab();
        mailboxesTab.textProperty().bind(FxMessages.text("mailboxes.title"));
        mailboxesTab.setContent(mailboxesPane);
        mailboxesTab.setClosable(false);

        final BorderPane root = new BorderPane(new TabPane(smtpTab, pop3Tab, mailboxesTab));
        root.setTop(languageMenu());
        final Scene scene = new Scene(root, 960, 600);
        scene.getStylesheets().add(resourceUrl("/styles/application.css"));
        stage.setScene(scene);
        stage.titleProperty().bind(FxMessages.text("app.title"));
        stage.getIcons().add(new Image(resourceUrl("/icons/application/icon.png")));
        stage.show();
        logger.info("Desktop window opened: {}", stage.getTitle());
    }

    private MenuBar languageMenu() {
        var menu = new Menu();
        menu.textProperty().bind(FxMessages.text("language.menu"));
        var group = new ToggleGroup();
        addLanguage(menu, group, "en", "English");
        addLanguage(menu, group, "vi", "Tiếng Việt");
        addLanguage(menu, group, "ru", "Русский");
        return new MenuBar(menu);
    }

    private void addLanguage(Menu menu, ToggleGroup group, String code, String name) {
        var item = new RadioMenuItem(name);
        item.setToggleGroup(group);
        item.setSelected(code.equals(I18n.language()));
        item.setOnAction(_ -> {
            item.setSelected(true);
            FxMessages.select(code);
            try {
                I18n.rememberLanguage();
            } catch (IOException | SecurityException ex) {
                var alert = new Alert(Alert.AlertType.WARNING, I18n.get("language.saveError"),
                    new ButtonType(I18n.get("server.error.close"), ButtonBar.ButtonData.OK_DONE));
                alert.setTitle(I18n.get("language.menu"));
                alert.setHeaderText(null);
                alert.showAndWait();
            }
        });
        menu.getItems().add(item);
    }

    @Override
    public void stop() throws Exception {
        MailServer.getInstance().shutdown();
        UIEventBus.setEnabled(false);
        super.stop();
    }
}
