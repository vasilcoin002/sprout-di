package org.sproutdi.core.scope;

import org.sproutdi.core.definition.BeanDefinition;

import java.util.function.Supplier;

public class PrototypeScopeHandler implements ScopeHandler {
    @Override
    public Object get(BeanDefinition definition, Supplier<Object> objectFactory) {
        return objectFactory.get();
    }
}
