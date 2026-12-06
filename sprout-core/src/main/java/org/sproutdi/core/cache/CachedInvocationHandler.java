package org.sproutdi.core.cache;

import org.sproutdi.core.annotation.Cached;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

class CachedInvocationHandler implements InvocationHandler {
    private final Object target;
    private final long defaultTtlMillis;
    private final Map<CacheKey, CacheEntry> cache = new ConcurrentHashMap<>();
    private final AtomicLong hits = new AtomicLong(0);
    private final AtomicLong misses = new AtomicLong(0);

    CachedInvocationHandler(Object target, long defaultTtlMillis) {
        this.target = target;
        this.defaultTtlMillis = defaultTtlMillis;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        Cached cached = findCachedAnnotation(method);
        if (cached == null) {
            return invokeTarget(method, args);
        }

        long ttl = cached.ttlMillis() > 0 ? cached.ttlMillis() : defaultTtlMillis;
        CacheKey key = CacheKey.of(method, args);

        CacheEntry entry = cache.get(key);
        if (entry != null && !entry.isExpired()) {
            hits.incrementAndGet();
            return entry.value();
        }

        misses.incrementAndGet();
        Object result = invokeTarget(method, args);
        cache.put(key, new CacheEntry(result, System.currentTimeMillis() + ttl));
        return result;
    }

    private Cached findCachedAnnotation(Method method) {
        Cached onInterface = method.getAnnotation(Cached.class);
        if (onInterface != null) {
            return onInterface;
        }
        try {
            Method implMethod = target.getClass().getMethod(method.getName(), method.getParameterTypes());
            return implMethod.getAnnotation(Cached.class);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private Object invokeTarget(Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    long getHits() {
        return hits.get();
    }

    long getMisses() {
        return misses.get();
    }
}