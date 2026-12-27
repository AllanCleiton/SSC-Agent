module sscagent.domain {
    requires java.desktop;

    exports com.allancleitonppma.sscagent.domain.model.entities.stockEntities;
    exports com.allancleitonppma.sscagent.domain.model.entities.productEntities;
    exports com.allancleitonppma.sscagent.domain.model.entities.orderEntities;
    exports com.allancleitonppma.sscagent.domain.model.entities.pickingEntities;
    exports com.allancleitonppma.sscagent.domain.model.entities.mapResultEntities;
    exports com.allancleitonppma.sscagent.domain.model.entities.clientEntities;
    exports com.allancleitonppma.sscagent.domain.model.enums;
    exports com.allancleitonppma.sscagent.domain.model.serviceInterfaces;
    exports com.allancleitonppma.sscagent.domain.model.warehouse;
}