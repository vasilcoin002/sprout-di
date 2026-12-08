package org.sproutdi.core.report;

public record InjectionEvent(
        String targetBean,
        String injectedBean,
        InjectionType injectionType
) {
}
