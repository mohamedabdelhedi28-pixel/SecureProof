package tn.supcom.secureproof.api.engine;

import tn.supcom.secureproof.engine.EngineProtocol;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Status;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Strict parser of the worker's stdout. The worker handles hostile PDFs, so its output is
 * treated as untrusted input: only the known keys, each at most once, with values matching
 * {@link EngineProtocol#VALUE}, consistent with the exit code. Anything else is a failure
 * (fail closed — never a success by default).
 */
final class EngineOutput {

    static final int MAX_BYTES = 4096;
    private static final int MAX_LINES = 16;

    private EngineOutput() {}

    /** Result of a successful protect run, minus the file itself. */
    record ProtectSummary(int pages, Set<Technique> techniques) {}

    static ProtectSummary parseProtect(String stdout, int exitCode) {
        Map<String, String> kv = parse(stdout, exitCode);
        Set<Technique> applied = EnumSet.noneOf(Technique.class);
        for (Technique t : Technique.values()) {
            String v = require(kv, EngineProtocol.KEY_TECHNIQUE_PREFIX + t);
            if (v.equals(EngineProtocol.TECHNIQUE_APPLIED)) applied.add(t);
            else if (!v.equals(EngineProtocol.TECHNIQUE_NOT_APPLICABLE)) throw invalid();
        }
        if (applied.isEmpty()) throw invalid(); // the worker must have rejected with NO_CAPACITY
        return new ProtectSummary(pages(kv), applied);
    }

    static PdfEngine.Extracted parseExtract(String stdout, int exitCode) {
        Map<String, String> kv = parse(stdout, exitCode);
        Map<Technique, UUID> ids = new EnumMap<>(Technique.class);
        for (Technique t : Technique.values()) {
            String v = require(kv, EngineProtocol.KEY_TECHNIQUE_PREFIX + t);
            if (EngineProtocol.UUID_VALUE.matcher(v).matches()) ids.put(t, UUID.fromString(v));
            else if (!v.equals(EngineProtocol.TECHNIQUE_NONE)) throw invalid();
        }
        return new PdfEngine.Extracted(pages(kv), ids);
    }

    /** Common part: syntax, allowed keys, status / exit code consistency, rejections. */
    private static Map<String, String> parse(String stdout, int exitCode) {
        if (stdout == null || stdout.length() > MAX_BYTES) throw invalid();
        String[] lines = stdout.split("\r?\n", -1);
        if (lines.length > MAX_LINES + 1) throw invalid();
        Map<String, String> kv = new HashMap<>();
        for (String line : lines) {
            if (line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) throw invalid();
            String key = line.substring(0, eq);
            String value = line.substring(eq + 1);
            if (!allowedKey(key) || !EngineProtocol.VALUE.matcher(value).matches()) throw invalid();
            if (kv.put(key, value) != null) throw invalid(); // duplicate key
        }
        Status status = enumValue(Status.class, require(kv, EngineProtocol.KEY_STATUS));
        switch (status) {
            case OK -> {
                if (exitCode != EngineProtocol.EXIT_OK || kv.containsKey(EngineProtocol.KEY_REASON)) throw invalid();
            }
            case REJECTED -> {
                if (exitCode != EngineProtocol.EXIT_REJECTED) throw invalid();
                Rejection reason = enumValue(Rejection.class, require(kv, EngineProtocol.KEY_REASON));
                if (reason == Rejection.TIMEOUT) throw invalid(); // only WildFly decides a timeout
                throw new PdfEngine.Rejected(reason);
            }
            case ERROR -> throw new PdfEngine.Failure("PDF worker reported an error");
        }
        return kv;
    }

    private static boolean allowedKey(String key) {
        if (key.equals(EngineProtocol.KEY_STATUS) || key.equals(EngineProtocol.KEY_REASON)
                || key.equals(EngineProtocol.KEY_PAGES)) return true;
        for (Technique t : Technique.values()) {
            if (key.equals(EngineProtocol.KEY_TECHNIQUE_PREFIX + t)) return true;
        }
        return false;
    }

    private static int pages(Map<String, String> kv) {
        String v = require(kv, EngineProtocol.KEY_PAGES);
        if (!v.matches("[0-9]{1,4}")) throw invalid();
        int pages = Integer.parseInt(v);
        if (pages < 1 || pages > EngineProtocol.MAX_PAGES) throw invalid();
        return pages;
    }

    private static String require(Map<String, String> kv, String key) {
        String v = kv.get(key);
        if (v == null) throw invalid();
        return v;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    private static PdfEngine.Failure invalid() {
        return new PdfEngine.Failure("Invalid output from the PDF worker");
    }
}
