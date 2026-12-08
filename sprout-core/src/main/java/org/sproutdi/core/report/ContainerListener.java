package org.sproutdi.core.report;

import org.sproutdi.core.definition.BeanDefinition;

public interface ContainerListener {
    default void onBeanCreated(BeanDefinition definition) {}
    default void onDependencyInjected(InjectionEvent event) {}
}
