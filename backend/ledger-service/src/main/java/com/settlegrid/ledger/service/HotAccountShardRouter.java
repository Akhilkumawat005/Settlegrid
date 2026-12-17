package com.settlegrid.ledger.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Consistent-hashed shard router that partitions hot system clearing and fee accounts
 * across K shards to avoid single-row PostgreSQL FOR UPDATE serialization bottlenecks.
 */
@Component
public final class HotAccountShardRouter {
    private final int shardCount;

    public HotAccountShardRouter(@Value("${settlegrid.ledger.hot-shard-count:8}") int shardCount) {
        if (shardCount < 1 || shardCount > 64) {
            throw new IllegalArgumentException("hot-shard-count must be between 1 and 64");
        }
        this.shardCount = shardCount;
    }

    public int resolveShard(String routingKey) {
        if (routingKey == null || routingKey.isBlank()) {
            return 0;
        }
        return Math.floorMod(routingKey.hashCode(), shardCount);
    }

    public int getShardCount() {
        return shardCount;
    }
}
