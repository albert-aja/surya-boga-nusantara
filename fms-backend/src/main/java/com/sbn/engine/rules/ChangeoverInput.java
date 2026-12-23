package com.sbn.engine.rules;

import java.util.Set;

/** Tags are generic: allergens now, HALAL / NON_HALAL in a later plan. */
public record ChangeoverInput(Set<String> previousTags, Set<String> nextTags, boolean wetCleanDone) { }
