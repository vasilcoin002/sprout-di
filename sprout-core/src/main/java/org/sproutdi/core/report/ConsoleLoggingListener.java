package org.sproutdi.core.report;

import org.sproutdi.core.definition.BeanDefinition;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class ConsoleLoggingListener implements ContainerListener {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    @Override
    public void onBeanCreated(BeanDefinition definition) {
        if (definition == null) {
            return;
        }
        System.out.println(
                "[SPROUT] Bean '" + definition.getName()
                + "' (" + definition.getScope() + ") created at "
                + LocalDateTime.now().format(TIME_FORMAT)
        );
    }

    @Override
    public void onDependencyInjected(InjectionEvent event) {
        if (event == null) {
            return;
        }
        System.out.println(
                "[SPROUT] [" + event.injectionType().name() + "] '"
                + event.injectedBean() + "' -> '" + event.targetBean() + "'"
        );
    }
}
