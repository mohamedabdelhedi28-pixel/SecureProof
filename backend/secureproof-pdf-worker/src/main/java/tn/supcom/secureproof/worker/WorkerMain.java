package tn.supcom.secureproof.worker;

import tn.supcom.secureproof.engine.EngineProtocol;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/**
 * Entry point of the isolated worker process. Started by WildFly with a fresh, empty job
 * directory, an empty environment (no secret inherited) and JVM limits (heap, metaspace,
 * stack); killed if it exceeds its time limit. See {@link EngineProtocol}.
 *
 * Stdout carries only {@code key=value} lines; diagnostics go to stderr.
 */
public final class WorkerMain {

    private WorkerMain() {}

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        int code;
        try {
            code = run(args, out);
        } catch (Throwable t) { // includes OutOfMemoryError: report, never hang
            out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.ERROR);
            System.err.println("worker failure: " + t.getClass().getName());
            code = EngineProtocol.EXIT_ERROR;
        }
        out.flush();
        System.exit(code);
    }

    static int run(String[] args, PrintStream out) throws Exception {
        if (args.length < 2) return usage(out);
        Path dir = Path.of(args[1]);
        Path in = dir.resolve(EngineProtocol.INPUT_FILE);
        if (!Files.isDirectory(dir) || !Files.isRegularFile(in)) return usage(out);
        try {
            switch (args[0]) {
                case EngineProtocol.OP_PROTECT -> {
                    if (args.length != 3 || !EngineProtocol.UUID_VALUE.matcher(args[2]).matches()) return usage(out);
                    PdfProcessor.ProtectResult r = PdfProcessor.protect(
                            in, dir.resolve(EngineProtocol.OUTPUT_FILE), UUID.fromString(args[2]));
                    out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.OK);
                    out.println(EngineProtocol.KEY_PAGES + "=" + r.pages());
                    for (Technique t : Technique.values()) {
                        out.println(EngineProtocol.KEY_TECHNIQUE_PREFIX + t + "="
                                + (Boolean.TRUE.equals(r.applied().get(t))
                                ? EngineProtocol.TECHNIQUE_APPLIED : EngineProtocol.TECHNIQUE_NOT_APPLICABLE));
                    }
                }
                case EngineProtocol.OP_EXTRACT -> {
                    if (args.length != 2) return usage(out);
                    PdfProcessor.ExtractResult r = PdfProcessor.extract(in);
                    out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.OK);
                    out.println(EngineProtocol.KEY_PAGES + "=" + r.pages());
                    for (Technique t : Technique.values()) {
                        Optional<UUID> id = r.found().getOrDefault(t, Optional.empty());
                        out.println(EngineProtocol.KEY_TECHNIQUE_PREFIX + t + "="
                                + id.map(UUID::toString).orElse(EngineProtocol.TECHNIQUE_NONE));
                    }
                }
                case EngineProtocol.OP_MARK -> {
                    if (args.length != 2) return usage(out);
                    MarkingKeys keys = Params.markingKeys(Params.read(dir));
                    PdfProcessor.MarkResult r = PdfProcessor.mark(in, dir.resolve(EngineProtocol.OUTPUT_FILE), keys);
                    out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.OK);
                    out.println(EngineProtocol.KEY_PAGES + "=" + r.pages());
                    out.println(EngineProtocol.KEY_MARKED_PAGES + "=" + r.markedPages());
                }
                case EngineProtocol.OP_DETECT -> {
                    if (args.length != 2) return usage(out);
                    java.util.List<MarkingKeys> candidates = Params.candidates(Params.read(dir));
                    PdfProcessor.DetectResult r = PdfProcessor.detect(in, candidates);
                    out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.OK);
                    out.println(EngineProtocol.KEY_PAGES + "=" + r.pages());
                    out.println(EngineProtocol.KEY_IMAGES + "=" + r.images());
                    for (int i = 0; i < r.scores().size(); i++) {
                        CarrierLayer.Score sc = r.scores().get(i);
                        long z10 = Math.max(-99999, Math.min(99999, Math.round(sc.z() * 10)));
                        out.println(EngineProtocol.KEY_WM_PREFIX + i + "=" + z10);
                        out.println(EngineProtocol.KEY_FP_PREFIX + i + "=" + sc.agreement());
                    }
                }
                default -> {
                    return usage(out);
                }
            }
            return EngineProtocol.EXIT_OK;
        } catch (IllegalArgumentException e) { // malformed parameters file
            return usage(out);
        } catch (PdfProcessor.RejectedException e) {
            out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.REJECTED);
            out.println(EngineProtocol.KEY_REASON + "=" + e.reason);
            return EngineProtocol.EXIT_REJECTED;
        }
    }

    private static int usage(PrintStream out) {
        out.println(EngineProtocol.KEY_STATUS + "=" + EngineProtocol.Status.ERROR);
        System.err.println("usage: protect <dir> <uuid> | extract <dir> | mark <dir> | detect <dir>");
        return EngineProtocol.EXIT_ERROR;
    }
}
