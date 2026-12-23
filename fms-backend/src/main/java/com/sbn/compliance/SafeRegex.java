package com.sbn.compliance;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Whole-string regex match with a time limit, so a bad pattern cannot pin a thread (and a row lock) forever. */
final class SafeRegex {

    enum Result { MATCH, NO_MATCH, TIMED_OUT, INVALID_PATTERN }

    static final long TIMEOUT_NANOS = 100_000_000L; // 100 ms

    private SafeRegex() { }

    static Result matches(String pattern, String input) {
        return matches(pattern, input, TIMEOUT_NANOS);
    }

    static Result matches(String pattern, String input, long timeoutNanos) {
        Pattern p;
        try {
            p = Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            return Result.INVALID_PATTERN;
        }
        try {
            return p.matcher(new Deadline(input == null ? "" : input, System.nanoTime() + timeoutNanos)).matches()
                    ? Result.MATCH : Result.NO_MATCH;
        } catch (MatchTimeout e) {
            return Result.TIMED_OUT;
        }
    }

    private static final class MatchTimeout extends RuntimeException {
        MatchTimeout() {
            super("regex match timed out", null, false, false);
        }
    }

    /** A CharSequence that throws once the deadline has passed; the regex engine reads it through charAt. */
    private static final class Deadline implements CharSequence {
        private final CharSequence inner;
        private final long deadline;
        private int calls;

        Deadline(CharSequence inner, long deadline) {
            this.inner = inner;
            this.deadline = deadline;
        }

        @Override
        public char charAt(int index) {
            if ((++calls & 0x3FF) == 0 && System.nanoTime() > deadline) throw new MatchTimeout();
            return inner.charAt(index);
        }

        @Override
        public int length() {
            return inner.length();
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new Deadline(inner.subSequence(start, end), deadline);
        }

        @Override
        public String toString() {
            return inner.toString();
        }
    }
}
