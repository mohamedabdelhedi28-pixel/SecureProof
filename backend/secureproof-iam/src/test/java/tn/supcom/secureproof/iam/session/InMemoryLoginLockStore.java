package tn.supcom.secureproof.iam.session;

import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

/** Test double of {@link LoginLockStore}. */
public class InMemoryLoginLockStore implements LoginLockStore {

    final ConcurrentHashMap<String, Long> locks = new ConcurrentHashMap<>();

    @Override
    public OptionalLong lockedUntil(String keyHash) {
        Long until = locks.get(keyHash);
        return until == null ? OptionalLong.empty() : OptionalLong.of(until);
    }

    @Override
    public void lock(String keyHash, long untilEpochMs) {
        locks.merge(keyHash, untilEpochMs, Math::max);
    }

    @Override
    public void unlock(String keyHash) {
        locks.remove(keyHash);
    }
}
