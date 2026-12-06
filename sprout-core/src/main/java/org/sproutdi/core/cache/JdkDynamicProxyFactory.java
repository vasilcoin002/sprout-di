package org.sproutdi.core.cache;

import org.sproutdi.core.exception.BeanCreationException;

import java.lang.reflect.Proxy;

public class JdkDynamicProxyFactory implements ProxyFactory {
    @Override
    public Object createCacheProxy(Object target, long defaultTtlMillis) {
        Class<?>[] interfaces = target.getClass().getInterfaces();
        if (interfaces.length == 0) {
            throw new BeanCreationException(
                    "@Cached requires bean to implement at least one interface: " + target.getClass().getName()
            );
        }

        return Proxy.newProxyInstance(
                target.getClass().getClassLoader(),
                interfaces,
                new CachedInvocationHandler(target, defaultTtlMillis)
        );
    }
}
