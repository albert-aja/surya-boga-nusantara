package com.sbn.packing;

import com.sbn.platform.packaging.PackMatchPort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A factory with no packaging specs. */
class NoPackMatch implements PackMatchPort {
    @Override public boolean required(UUID lotId) { return false; }
    @Override public boolean requiredAtOutput(UUID itemId, UUID woId) { return false; }
    @Override public Facts facts(UUID lotId, List<UUID> ids, List<String> nos) { return new Facts(List.of(), List.of()); }
    @Override public Optional<Instant> lastLineChange(UUID lotId) { return Optional.empty(); }
}
