package com.pms.packing;

import java.util.UUID;

record LotRef(UUID lotId, UUID itemId, String status) { }
