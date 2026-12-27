module sscagent.desktop {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.graphics;
    requires javafx.base;

    requires sscagent.domain;
    requires sscagent.infrastructure;
    requires sscagent.application;
    requires org.apache.poi.poi;
    requires java.desktop;


    exports com.allancleitonppma.sscagent.desktop.application;
    exports com.allancleitonppma.sscagent.desktop.dto;

    opens com.allancleitonppma.sscagent.desktop.application
            to javafx.fxml;

    opens com.allancleitonppma.sscagent.desktop.dto
            to javafx.base;

    opens com.allancleitonppma.sscagent.desktop.controller
            to javafx.fxml;

    opens com.allancleitonppma.sscagent.desktop.readdressing

            to javafx.fxml;
}