package com.codenexa.auth.service;

import com.codenexa.common.exception.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** After 5 wrong passwords for one email, blocks login for 15 minutes. Kept in memory. */
@Service
public class LoginAttemptService {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(15);

    private record State(int failures, Instant lockedUntil) {}

    private final Map<String, State> states = new ConcurrentHashMap<>();

    public void checkNotLocked(String email) {
        State state = states.get(email);
        if (state != null && state.lockedUntil() != null) {
            if (Instant.now().isBefore(state.lockedUntil())) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many failed attempts. Please try again in 15 minutes.");
            }
            states.remove(email);
        }
    }

    public void recordFailure(String email) {
        states.compute(email, (key, state) -> {
            int failures = (state == null ? 0 : state.failures()) + 1;
            return failures >= MAX_FAILURES
                    ? new State(0, Instant.now().plus(LOCK_TIME))
                    : new State(failures, null);
        });
    }

    public void reset(String email) {
        states.remove(email);
    }
}