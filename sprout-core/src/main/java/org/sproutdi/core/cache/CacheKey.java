package org.sproutdi.core.cache;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

record CacheKey(Method method, List<Object> args) {
    static CacheKey of(Method method, Object[] args) {
        if (args == null) {
            return new CacheKey(method, List.of());
        }

        // not returning simple List.of(args) because it throws NullPointerException
        return new CacheKey(method, Collections.unmodifiableList(Arrays.asList(args)));
    }
}
