module sscagent.application {
    requires sscagent.domain;
    requires com.fasterxml.jackson.annotation;
    requires tools.jackson.databind;
    exports com.allancleitonppma.sscagent.application.usecase;
    exports com.allancleitonppma.sscagent.application.ports;
    exports com.allancleitonppma.sscagent.application.services;
    exports com.allancleitonppma.sscagent.application.pickingStrategies;
    exports com.allancleitonppma.sscagent.application.config;
    opens com.allancleitonppma.sscagent.application.config to tools.jackson.databind;
}