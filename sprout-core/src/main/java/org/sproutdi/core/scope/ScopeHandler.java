package org.sproutdi.core.scope;

import org.sproutdi.core.definition.BeanDefinition;

import java.util.function.Supplier;

public interface ScopeHandler {
    Object get(BeanDefinition definition, Supplier<Object> objectFactory);
}
