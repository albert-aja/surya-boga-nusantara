package com.pms.packing;

import java.util.Optional;
import java.util.UUID;

interface LotLookup {
    Optional<LotRef> find(UUID lotId);
}
