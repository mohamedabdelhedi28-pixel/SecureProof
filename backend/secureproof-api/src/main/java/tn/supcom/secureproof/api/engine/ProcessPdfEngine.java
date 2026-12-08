package tn.supcom.secureproof.api.engine;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.engine.EngineProtocol;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Runs each PDF operation in a separate, short-lived JVM (SEC-DOC-09, SEC-RES-02).
 *
 * Isolation of one job:
 * <ul>
 *   <li>own process: a parser crash, a hang or an exploit in PDFBox does not reach WildFly,
 *       its memory, its keys or its database connections;</li>
 *   <li>EMPTY environment: no secret passed through environment variables is inherited;</li>
 *   <li>memory: heap 512 MiB, metaspace 128 MiB, code cache 32 MiB, direct memory 32 MiB
 *       (about 720 MiB in total, within the 768 MiB budget); exit on OutOfMemoryError;</li>
 *   <li>time: killed (with any child) after {@code timeout-seconds} (30 s) → TIMEOUT;</li>
 *   <li>files: works in a fresh private job directory ({@code java.io.tmpdir} points to it),
 *       deleted afterwards whatever happens;</li>
 *   <li>network: every TCP connection goes through an unreachable SOCKS proxy (fails at
 *       once). For full OS-level isolation in production, set {@code command-prefix} to a
 *       sandbox launcher, e.g. on Linux
 *       {@code systemd-run,--user,--scope,--quiet,-p,MemoryMax=768M,-p,IPAddressDeny=any}
 *       or {@code unshare,--net,--map-root-user};</li>
 *   <li>output: parsed strictly ({@link EngineOutput}); the protected PDF is size-capped and
 *       re-checked.</li>
 * </ul>
 * Concurrency: at most {@code max-concurrent} (2) jobs at once and {@code max-queued} (20)
 * waiting; beyond that, or after {@code queue-wait-seconds} in the queue, {@link Busy} (→ 503).
 *
 * Settings ({@code secureproof.engine.*}): work-dir, worker-jar, java, command-prefix,
 * timeout-seconds, max-concurrent, max-queued, queue-wait-seconds.
 */
@ApplicationScoped
public class ProcessPdfEngine implements PdfEngine {

    private static final System.Logger LOG = System.getLogger(ProcessPdfEngine.class.getName());

    static final String WORKER_RESOURCE = "/engine/secureproof-pdf-worker.jar";
    /** Hiding adds content: allow the protected file to be somewhat larger than the limit. */
    static final long MAX_OUTPUT_BYTES = 2 * PdfMagicBytesValidator.MAX_PDF_SIZE_BYTES;
    private static final String STDOUT = "stdout.txt";
    private static final String STDERR = "stderr.txt";

    static final List<String> JVM_OPTIONS = List.of(
            "-Xms32m", "-Xmx512m", "-Xss1m",
            "-XX:MaxMetaspaceSize=128m", "-XX:ReservedCodeCacheSize=32m", "-XX:MaxDirectMemorySize=32m",
            "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:+ExitOnOutOfMemoryError", "-XX:-UsePerfData",
            "-Djava.awt.headless=true", "-Dfile.encoding=UTF-8",
            // defence in depth against network use: all sockets via a closed local port
            "-DsocksProxyHost=127.0.0.1", "-DsocksProxyPort=9", "-Djava.net.useSystemProxies=false");

    public record Config(Path java, Path workerJar, Path workRoot, List<String> commandPrefix,
                         Duration timeout, int maxConcurrent, int maxQueued, Duration queueWait) {}

    private Config config;
    private AdmissionControl admission;

    public ProcessPdfEngine() {
        // for CDI
    }

    /** For tests. */
    public ProcessPdfEngine(Config config) {
        init(config);
    }

    @PostConstruct
    void init() {
        Path workRoot = Settings.get("secureproof.engine.work-dir").map(Path::of).orElseGet(() -> {
            String jbossTmp = System.getProperty("jboss.server.temp.dir");
            return Path.of(jbossTmp != null ? jbossTmp : System.getProperty("java.io.tmpdir"), "secureproof-engine");
        });
        createPrivateDirectories(workRoot);
        Path jar = Settings.get("secureproof.engine.worker-jar").map(Path::of)
                .orElseGet(() -> extractBundledWorker(workRoot));
        if (!Files.isRegularFile(jar)) throw new IllegalStateException("PDF worker jar not found: " + jar);
        Path java = Settings.get("secureproof.engine.java").map(Path::of).orElseGet(ProcessPdfEngine::currentJava);
        int timeout = Settings.getInt("secureproof.engine.timeout-seconds", 30);
        init(new Config(java, jar, workRoot,
                Settings.getList("secureproof.engine.command-prefix", List.of()),
                Duration.ofSeconds(timeout),
                Settings.getInt("secureproof.engine.max-concurrent", 2),
                Settings.getInt("secureproof.engine.max-queued", 20),
                Duration.ofSeconds(Settings.getInt("secureproof.engine.queue-wait-seconds", 2 * timeout))));
        removeLeftoverJobs(workRoot);
    }

    private void init(Config c) {
        if (c.maxConcurrent() < 1 || c.maxQueued() < 0 || c.timeout().isNegative() || c.timeout().isZero()) {
            throw new IllegalStateException("Invalid PDF engine settings");
        }
        this.config = c;
        this.admission = new AdmissionControl(c.maxConcurrent(), c.maxQueued(), c.queueWait());
    }

    @Override
    public Protected protect(byte[] pdf, UUID embeddedId) {
        return admit(() -> runProtect(pdf, embeddedId));
    }

    @Override
    public Extracted extract(byte[] pdf) {
        return admit(() -> runExtract(pdf));
    }

    @Override
    public Marked mark(byte[] pdf, MarkingKeys keys) {
        String[] p = keys.encode().split(":");
        String params = EngineProtocol.PARAM_WM_SEED + "=" + p[0] + "\n"
                + EngineProtocol.PARAM_FP_SEED + "=" + p[1] + "\n"
                + EngineProtocol.PARAM_FP_ID + "=" + p[2] + "\n";
        return admit(() -> runMark(pdf, params));
    }

    @Override
    public Detected detect(byte[] pdf, List<MarkingKeys> candidates) {
        if (candidates.isEmpty() || candidates.size() > EngineProtocol.MAX_CANDIDATES) {
            throw new IllegalArgumentException("Between 1 and " + EngineProtocol.MAX_CANDIDATES + " candidates");
        }
        StringBuilder params = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            params.append(EngineProtocol.PARAM_CANDIDATE_PREFIX).append(i).append('=')
                    .append(candidates.get(i).encode()).append('\n');
        }
        int n = candidates.size();
        return admit(() -> runDetect(pdf, params.toString(), n));
    }

    // ---- admission control (SEC-RES-02) ---------------------------------------------------

    private <T> T admit(AdmissionControl.Job<T> job) {
        try {
            return admission.admit(job);
        } catch (Busy | Rejected | Failure e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failure("Interrupted while waiting for the PDF worker");
        } catch (IOException e) {
            throw new Failure("PDF worker I/O error", e);
        } catch (Exception e) {
            throw new Failure("PDF worker error", e);
        }
    }

    // ---- one job ----------------------------------------------------------------------------

    private Protected runProtect(byte[] pdf, UUID id) throws IOException, InterruptedException {
        Path job = newJobDirectory();
        try {
            int exit = runWorker(job, pdf, EngineProtocol.OP_PROTECT, id.toString());
            EngineOutput.ProtectSummary summary = EngineOutput.parseProtect(readStdout(job), exit);
            byte[] out = readOutput(job.resolve(EngineProtocol.OUTPUT_FILE));
            return new Protected(out, summary.pages(), summary.techniques());
        } finally {
            deleteRecursively(job);
        }
    }

    private Extracted runExtract(byte[] pdf) throws IOException, InterruptedException {
        Path job = newJobDirectory();
        try {
            int exit = runWorker(job, pdf, EngineProtocol.OP_EXTRACT, null);
            return EngineOutput.parseExtract(readStdout(job), exit);
        } finally {
            deleteRecursively(job);
        }
    }

    private Marked runMark(byte[] pdf, String params) throws IOException, InterruptedException {
        Path job = newJobDirectory();
        try {
            writeParams(job, params);
            int exit = runWorker(job, pdf, EngineProtocol.OP_MARK, null);
            EngineOutput.MarkSummary summary = EngineOutput.parseMark(readStdout(job), exit);
            byte[] out = readOutput(job.resolve(EngineProtocol.OUTPUT_FILE));
            return new Marked(out, summary.pages(), summary.markedPages());
        } finally {
            deleteRecursively(job); // also removes the seeds
        }
    }

    private Detected runDetect(byte[] pdf, String params, int candidates) throws IOException, InterruptedException {
        Path job = newJobDirectory();
        try {
            writeParams(job, params);
            int exit = runWorker(job, pdf, EngineProtocol.OP_DETECT, null);
            return EngineOutput.parseDetect(readStdout(job), exit, candidates);
        } finally {
            deleteRecursively(job);
        }
    }

    /** Seeds go through a file of the private job directory, never through argv (visible in ps). */
    private static void writeParams(Path job, String params) throws IOException {
        byte[] b = params.getBytes(StandardCharsets.US_ASCII);
        if (b.length > EngineProtocol.MAX_PARAMS_BYTES) throw new Failure("Too many marking parameters");
        Files.write(job.resolve(EngineProtocol.PARAMS_FILE), b, StandardOpenOption.CREATE_NEW);
    }

    private int runWorker(Path job, byte[] pdf, String op, String arg) throws IOException, InterruptedException {
        Files.write(job.resolve(EngineProtocol.INPUT_FILE), pdf, StandardOpenOption.CREATE_NEW);
        List<String> cmd = new ArrayList<>(config.commandPrefix());
        cmd.add(config.java().toString());
        cmd.addAll(JVM_OPTIONS);
        cmd.add("-Djava.io.tmpdir=" + job);
        cmd.add("-Duser.home=" + job);
        cmd.add("-Dpdfbox.fontcache=" + config.workRoot().resolve("fontcache"));
        cmd.add("-jar");
        cmd.add(config.workerJar().toString());
        cmd.add(op);
        cmd.add(job.toString());
        if (arg != null) cmd.add(arg);

        ProcessBuilder pb = new ProcessBuilder(cmd)
                .directory(job.toFile())
                .redirectInput(ProcessBuilder.Redirect.from(nullDevice()))
                .redirectOutput(job.resolve(STDOUT).toFile())
                .redirectError(job.resolve(STDERR).toFile());
        sanitizeEnvironment(pb.environment(), job);

        Process p = pb.start();
        if (!p.waitFor(config.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
            kill(p);
            throw new Rejected(Rejection.TIMEOUT);
        }
        int exit = p.exitValue();
        if (exit != EngineProtocol.EXIT_OK) logDiagnostics(job, exit);
        return exit;
    }

    /** Only what a JVM needs to start; never DB passwords, keys or any other secret. */
    static void sanitizeEnvironment(Map<String, String> env, Path job) {
        String systemRoot = env.get("SystemRoot"); // Windows: needed by the JVM's native libraries
        env.clear();
        if (systemRoot != null) env.put("SystemRoot", systemRoot);
        env.put("TMP", job.toString());
        env.put("TEMP", job.toString());
        env.put("TMPDIR", job.toString());
        env.put("LANG", "C.UTF-8");
    }

    private static void kill(Process p) throws InterruptedException {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
        p.waitFor(5, TimeUnit.SECONDS);
    }

    private static String readStdout(Path job) throws IOException {
        Path out = job.resolve(STDOUT);
        if (!Files.isRegularFile(out) || Files.size(out) > EngineOutput.MAX_BYTES) {
            throw new Failure("Invalid output from the PDF worker");
        }
        return Files.readString(out, StandardCharsets.UTF_8);
    }

    private static byte[] readOutput(Path out) throws IOException {
        if (!Files.isRegularFile(out, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new Failure("PDF worker produced no file");
        }
        long size = Files.size(out);
        if (size > MAX_OUTPUT_BYTES) throw new Failure("PDF worker output too large");
        byte[] bytes = Files.readAllBytes(out);
        if (bytes.length != size || !startsWithPdfSignature(bytes)) {
            throw new Failure("PDF worker output is not a PDF");
        }
        return bytes;
    }

    static boolean startsWithPdfSignature(byte[] b) {
        return b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-';
    }

    private static void logDiagnostics(Path job, int exit) {
        try {
            Path err = job.resolve(STDERR);
            String tail = "";
            if (Files.isRegularFile(err)) {
                byte[] b = Files.readAllBytes(err);
                tail = new String(b, Math.max(0, b.length - 512), Math.min(512, b.length), StandardCharsets.UTF_8)
                        .replaceAll("[\\p{Cntrl}&&[^\\n]]", "?");
            }
            LOG.log(System.Logger.Level.DEBUG, "PDF worker exit {0}: {1}", exit, tail);
        } catch (IOException ignored) {
            // diagnostics only
        }
    }

    // ---- directories --------------------------------------------------------------------------

    private Path newJobDirectory() throws IOException {
        return posix()
                ? Files.createTempDirectory(config.workRoot(), "job-", ownerOnly())
                : Files.createTempDirectory(config.workRoot(), "job-");
    }

    private static void createPrivateDirectories(Path dir) {
        try {
            if (posix() && !Files.exists(dir)) Files.createDirectories(dir, ownerOnly());
            else Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create the PDF engine work directory", e);
        }
    }

    private static Path extractBundledWorker(Path workRoot) {
        try (InputStream in = ProcessPdfEngine.class.getResourceAsStream(WORKER_RESOURCE)) {
            if (in == null) throw new IllegalStateException("PDF worker not bundled (build with 'mvn package')");
            Path target = workRoot.resolve("secureproof-pdf-worker.jar");
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot extract the PDF worker", e);
        }
    }

    /** Jobs interrupted by a crash or a restart may have left files behind. */
    private static void removeLeftoverJobs(Path workRoot) {
        try (Stream<Path> s = Files.list(workRoot)) {
            s.filter(p -> p.getFileName().toString().startsWith("job-")).forEach(ProcessPdfEngine::deleteRecursively);
        } catch (IOException ignored) {
            // best effort
        }
    }

    static void deleteRecursively(Path dir) {
        if (!Files.exists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file); // a symlink is deleted, never followed
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path d, IOException exc) throws IOException {
                    Files.deleteIfExists(d);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not delete PDF job directory {0}", dir.getFileName());
        }
    }

    private static boolean posix() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }

    private static FileAttribute<?> ownerOnly() {
        return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
    }

    private static java.io.File nullDevice() {
        return new java.io.File(System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null");
    }

    static Path currentJava() {
        String exe = System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", exe);
    }

    Optional<Config> config() {
        return Optional.ofNullable(config);
    }
}
