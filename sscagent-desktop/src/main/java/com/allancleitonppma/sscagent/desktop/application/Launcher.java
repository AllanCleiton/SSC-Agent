
package com.allancleitonppma.sscagent.desktop.application;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;

public class Launcher extends Application {

    private static Scene mainScene;

    @Override
    public void start(Stage primaryStage) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/gui/MainView.fxml")
            );

            BorderPane borderPane = loader.load();

            primaryStage.initStyle(StageStyle.UNDECORATED);

            mainScene = new Scene(borderPane);
            primaryStage.setScene(mainScene);
            primaryStage.setTitle("SSC-Agent");

            // Resolução disponível do monitor
            Rectangle2D bounds = Screen.getPrimary().getVisualBounds();

            double screenWidth = bounds.getWidth();
            double screenHeight = bounds.getHeight();

            // Tamanho inicial proporcional à tela
            double windowWidth = screenWidth * 0.90;
            double windowHeight = screenHeight * 0.90;

            // Limites mínimos proporcionais à resolução
            primaryStage.setMinWidth(Math.min(1100, screenWidth * 0.75));
            primaryStage.setMinHeight(Math.min(650, screenHeight * 0.75));

            primaryStage.setWidth(windowWidth);
            primaryStage.setHeight(windowHeight);

            // Centraliza a janela
            primaryStage.setX(
                    bounds.getMinX() + (screenWidth - windowWidth) / 2
            );

            primaryStage.setY(
                    bounds.getMinY() + (screenHeight - windowHeight) / 2
            );

            primaryStage.show();

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void main(String[] args) {
        Application.launch(Launcher.class, args);
    }

    public static Scene getMainScene() {
        return mainScene;
    }
}
