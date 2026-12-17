package com.pms.engine.profile;

import java.util.UUID;

/** Test-only door to the package-private activation, for tests in other packages. */
public final class ProfileTestSupport {
    private ProfileTestSupport() { }

    public static void activate(ProcessProfileService service, UUID id) {
        service.activate(id);
    }
}
