package com.crowdfund.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe in-memory token bucket rate limiter with bounded capacity and TTL eviction.
 * Protects against brute-force login attempts, webhook flooding, and API denial-of-service.
 */
@Service
public class RateLimiterService {

    static final int MAX_BUCKETS = 10_000;
    private static final Duration BUCKET_TTL = Duration.ofMinutes(15);

    @Value("${crowdfund.ratelimit.enabled:true}")
    private boolean enabled;

    @Value("${crowdfund.ratelimit.requests-per-minute:60}")
    private int defaultRequestsPerMinute;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public static class RateLimitResult {
        private final boolean allowed;
        private final int remainingTokens;
        private final long retryAfterSeconds;

        public RateLimitResult(boolean allowed, int remainingTokens, long retryAfterSeconds) {
            this.allowed = allowed;
            this.remainingTokens = remainingTokens;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public boolean isAllowed() {
            return allowed;
        }

        public int getRemainingTokens() {
            return remainingTokens;
        }

        public long getRetryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    private static class Bucket {
        final int capacity;
        final double refillRatePerSecond;
        final AtomicReference<Double> tokens;
        final AtomicReference<Instant> lastRefill;
        volatile Instant lastAccessed;

        Bucket(int capacity, Duration refillPeriod) {
            this.capacity = capacity;
            this.refillRatePerSecond = (double) capacity / Math.max(1L, refillPeriod.toSeconds());
            Instant now = Instant.now();
            this.tokens = new AtomicReference<>((double) capacity);
            this.lastRefill = new AtomicReference<>(now);
            this.lastAccessed = now;
        }

        synchronized RateLimitResult tryConsume(int count) {
            lastAccessed = Instant.now();
            refill();
            double currentTokens = tokens.get();
            if (currentTokens >= count) {
                tokens.set(currentTokens - count);
                return new RateLimitResult(true, (int) Math.floor(tokens.get()), 0);
            } else {
                double needed = count - currentTokens;
                long retryAfterSec = Math.max(1, (long) Math.ceil(needed / refillRatePerSecond));
                return new RateLimitResult(false, (int) Math.floor(currentTokens), retryAfterSec);
            }
        }

        private void refill() {
            Instant now = Instant.now();
            Instant prev = lastRefill.get();
            long elapsedMillis = Duration.between(prev, now).toMillis();
            if (elapsedMillis > 0) {
                double tokensToAdd = (elapsedMillis / 1000.0) * refillRatePerSecond;
                double newTokens = Math.min(capacity, tokens.get() + tokensToAdd);
                tokens.set(newTokens);
                lastRefill.set(now);
            }
        }
    }

    /**
     * Checks rate limit using default policy (e.g. 60 req/min).
     */
    public RateLimitResult checkRateLimit(String key) {
        return checkRateLimit(key, defaultRequestsPerMinute, Duration.ofMinutes(1));
    }

    /**
     * Checks rate limit with custom capacity and time window.
     */
    public RateLimitResult checkRateLimit(String key, int capacity, Duration period) {
        if (!enabled) {
            return new RateLimitResult(true, capacity, 0);
        }
        if (!buckets.containsKey(key) && buckets.size() >= MAX_BUCKETS) {
            evictStaleBuckets();
        }
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(capacity, period));
        return bucket.tryConsume(1);
    }

    /**
     * Specialized rate limiter for login attempts (e.g. 5 attempts / minute).
     */
    public RateLimitResult checkLoginAttempt(String ipOrUsername) {
        return checkRateLimit("login:" + ipOrUsername, 5, Duration.ofMinutes(1));
    }

    /**
     * Reset key (e.g. upon successful authentication).
     */
    public void reset(String key) {
        buckets.remove(key);
    }

    public int getTrackedBucketCount() {
        return buckets.size();
    }

    private void evictStaleBuckets() {
        Instant cutoff = Instant.now().minus(BUCKET_TTL);
        buckets.entrySet().removeIf(entry -> entry.getValue().lastAccessed.isBefore(cutoff));

        // Hard cap fallback so rotating keys cannot exhaust JVM heap
        if (buckets.size() >= MAX_BUCKETS) {
            Iterator<String> it = buckets.keySet().iterator();
            int toRemove = Math.max(1, buckets.size() - MAX_BUCKETS + 1);
            while (it.hasNext() && toRemove > 0) {
                it.next();
                it.remove();
                toRemove--;
            }
        }
    }
}
