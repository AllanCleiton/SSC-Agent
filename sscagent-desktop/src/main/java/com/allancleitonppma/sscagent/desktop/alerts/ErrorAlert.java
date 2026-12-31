package com.allancleitonppma.sscagent.desktop.alerts;

import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;

import java.io.PrintWriter;
import java.io.StringWriter;

public class ErrorAlert {

    public static void showError(String title, String header, Throwable error) {

        Alert alert = new Alert(Alert.AlertType.ERROR);

        alert.setTitle(title);

        alert.setHeaderText(header);

        alert.setContentText(error.getMessage());

        StringWriter sw = new StringWriter();

        error.printStackTrace(new PrintWriter(sw));

        TextArea textArea = new TextArea(sw.toString());

        textArea.setEditable(false);

        textArea.setWrapText(true);

        textArea.setMaxWidth(Double.MAX_VALUE);

        textArea.setMaxHeight(Double.MAX_VALUE);

        GridPane.setVgrow(textArea, Priority.ALWAYS);

        GridPane.setHgrow(textArea, Priority.ALWAYS);

        GridPane content = new GridPane();

        content.setMaxWidth(Double.MAX_VALUE);

        content.add(new Label("Detalhes do erro:"), 0, 0);

        content.add(textArea, 0, 1);

        alert.getDialogPane().setExpandableContent(content);

        alert.getDialogPane().setExpanded(true);

        alert.showAndWait();

    }

}