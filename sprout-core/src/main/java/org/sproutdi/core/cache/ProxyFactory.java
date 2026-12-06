package org.sproutdi.core.cache;

public interface ProxyFactory {
    Object createCacheProxy(Object target, long defaultTtlMillis);
}
