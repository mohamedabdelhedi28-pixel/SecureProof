package tn.supcom.secureproof.worker;

import tn.supcom.secureproof.engine.EngineProtocol;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Strict reader of {@code params.txt} (mark / detect). Anything unexpected: IllegalArgumentException. */
final class Params {

    private Params() {}

    static Map<String, String> read(Path dir) throws IOException {
        Path f = dir.resolve(EngineProtocol.PARAMS_FILE);
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > EngineProtocol.MAX_PARAMS_BYTES) {
            throw new IllegalArgumentException("missing or oversized parameters");
        }
        Map<String, String> kv = new HashMap<>();
        for (String line : Files.readAllLines(f, StandardCharsets.US_ASCII)) {
            if (line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (eq <= 0 || kv.put(line.substring(0, eq), line.substring(eq + 1)) != null) {
                throw new IllegalArgumentException("malformed parameters");
            }
        }
        return kv;
    }

    static MarkingKeys markingKeys(Map<String, String> kv) {
        if (kv.size() != 3) throw new IllegalArgumentException("unexpected parameters");
        return MarkingKeys.parse(req(kv, EngineProtocol.PARAM_WM_SEED), req(kv, EngineProtocol.PARAM_FP_SEED),
                req(kv, EngineProtocol.PARAM_FP_ID));
    }

    static List<MarkingKeys> candidates(Map<String, String> kv) {
        int n = kv.size();
        if (n < 1 || n > EngineProtocol.MAX_CANDIDATES) throw new IllegalArgumentException("bad candidate count");
        List<MarkingKeys> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String[] parts = req(kv, EngineProtocol.PARAM_CANDIDATE_PREFIX + i).split(":", -1);
            if (parts.length != 3) throw new IllegalArgumentException("malformed candidate");
            out.add(MarkingKeys.parse(parts[0], parts[1], parts[2]));
        }
        return out;
    }

    private static String req(Map<String, String> kv, String key) {
        String v = kv.get(key);
        if (v == null) throw new IllegalArgumentException("missing " + key);
        return v;
    }
}
