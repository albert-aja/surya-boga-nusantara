package com.sbn.devseed;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.support.PostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/** Needs Docker. Without the dev-seed profile there is no seed bean. */
class PackagingDevSeedOffIT extends PostgresIT {

    @Autowired ApplicationContext context;

    @Test
    void doesNothingWithoutTheProfile() {
        assertThat(context.getBeansOfType(PackagingDevSeed.class)).isEmpty();
    }
}
