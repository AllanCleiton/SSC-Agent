module sscagent.application {
    requires sscagent.domain;

    exports com.allancleitonppma.sscagent.application.usecase;
    exports com.allancleitonppma.sscagent.application.ports;
    exports com.allancleitonppma.sscagent.application.services;
    exports com.allancleitonppma.sscagent.application.pickingStrategies;
    exports com.allancleitonppma.sscagent.application.model;


    opens com.allancleitonppma.sscagent.application.pickingStrategies to tools.jackson.databind;

}