package com.pms.engine.profile;

import java.util.UUID;

/** What the runner needs from profile storage: fetch one usable (ACTIVE, effective) profile by id. */
public interface ProfileLookup {
    ProcessProfile get(UUID id);
}
