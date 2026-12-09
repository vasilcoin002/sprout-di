package org.sproutdi.core.scope;

import org.sproutdi.core.definition.BeanDefinition;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class SingletonScopeHandler implements ScopeHandler {

    private final Map<String, Object> singletons = new HashMap<>();

    @Override
    public Object get(BeanDefinition definition, Supplier<Object> objectFactory) {
        Object existingSingleton = singletons.get(definition.getName());

        if (existingSingleton != null) {
            return existingSingleton;
        }

        Object singleton = objectFactory.get();
        singletons.put(definition.getName(), singleton);
        return singleton;
    }
}
