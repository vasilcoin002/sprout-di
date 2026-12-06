package org.sproutdi.core.cache;

record CacheEntry(Object value, long expiresAtMillis) {
    boolean isExpired() {
        return System.currentTimeMillis() >= expiresAtMillis;
    }
}
