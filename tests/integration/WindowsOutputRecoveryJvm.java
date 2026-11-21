import dev.ponkotuapps.picTsumu.appJvm.DesktopRender;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Exercises the real Desktop renderer client and Windows recovery CLI on an isolated directory. */
public final class WindowsOutputRecoveryJvm {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("expected renderer and work directory");
        Path base = Path.of(args[1]).toAbsolutePath();
        Files.createDirectories(base);
        Path root = Files.createTempDirectory(base, "recovery-");
        Path work = Files.createDirectory(root.resolve("work"));
        Path destination = Files.createDirectory(root.resolve("destination"));
        Path record = work.resolve(".pictsumu-output-record-1-2-3.json");
        Files.writeString(record, "incomplete");
        try (DesktopRender renderer = new DesktopRender(Path.of(args[0]))) {
            var failed = renderer.recoverOutputRecords$dev_ponkotuapps_picTsumu_appJvm_appJvm(work).await();
            if (failed.getExitCode() == null || failed.getExitCode() == 0 ||
                    !failed.getLog().contains("Invalid output record") || !Files.exists(record)) {
                throw new AssertionError("invalid record was not reported and preserved: " + failed);
            }
            Files.delete(record);
            var success = renderer.recoverOutputRecords$dev_ponkotuapps_picTsumu_appJvm_appJvm(work).await();
            if (success.getExitCode() == null || success.getExitCode() != 0 ||
                    !success.getLog().contains("OUTPUT_RECOVERY 0 0 0 0")) {
                throw new AssertionError("empty recovery failed: " + success);
            }

            Path output = destination.resolve("image.png");
            Path existing = destination.resolve("existing.png");
            Path unrelated = destination.resolve("unrelated");
            Files.writeString(existing, "complete");
            Files.writeString(unrelated, "keep");
            String workJson = work.toString().replace("\\", "\\\\");
            String outputJson = output.toString().replace("\\", "\\\\");
            String json = "{\"version\":1,\"output\":{\"filePath\":\"" + outputJson +
                    "\",\"format\":\"png\"},\"workDir\":\"" + workJson +
                    "\",\"drawCommands\":[{\"type\":\"rectFill\",\"left\":0,\"top\":0," +
                    "\"right\":500,\"bottom\":10000,\"color\":\"#FF008800\"}]}";
            Process render = new ProcessBuilder(args[0], "--desktop-parent-pipe", "--desktop-request-stdin",
                    "--desktop-output-tracking", "--desktop-control", "render", "-")
                    .redirectErrorStream(true).start();
            try {
                byte[] request = json.getBytes(StandardCharsets.UTF_8);
                DataOutputStream input = new DataOutputStream(render.getOutputStream());
                input.writeInt(request.length);
                input.write(request);
                input.flush();
                BufferedReader lines = new BufferedReader(new InputStreamReader(render.getInputStream(), StandardCharsets.UTF_8));
                CompletableFuture<Boolean> progress = CompletableFuture.supplyAsync(() -> {
                    try {
                        for (String line; (line = lines.readLine()) != null;) {
                            if (line.startsWith("PROGRESS ")) return true;
                        }
                        return false;
                    } catch (Exception ex) { throw new RuntimeException(ex); }
                });
                if (!progress.get(30, TimeUnit.SECONDS)) throw new AssertionError("render did not start");
                render.destroyForcibly();
                if (!render.waitFor(30, TimeUnit.SECONDS)) throw new AssertionError("render did not stop");
            } finally {
                if (render.isAlive()) render.destroyForcibly();
            }
            try (var files = Files.list(work)) {
                if (files.count() != 1) throw new AssertionError("missing recovery record");
            }
            recoverThroughController(work, Path.of(args[0]));
            try (var files = Files.list(work)) {
                if (files.findAny().isPresent()) throw new AssertionError("record remains after recovery");
            }
            try (var files = Files.list(destination)) {
                if (files.count() != 2) throw new AssertionError("temporary output remains");
            }
            if (Files.exists(output) || !Files.readString(existing).equals("complete") ||
                    !Files.readString(unrelated).equals("keep")) throw new AssertionError("destination changed unexpectedly");
        }
        Files.delete(destination.resolve("existing.png"));
        Files.delete(destination.resolve("unrelated"));
        Files.delete(destination);
        Files.delete(work);
        Files.delete(root);
        System.out.println("WINDOWS_JVM_RECOVERY_OK");
    }

    private static void recoverThroughController(Path work, Path cli) throws Exception {
        Class<?> controllerClass = Class.forName("dev.ponkotuapps.picTsumu.appJvm.DesktopController");
        var constructor = java.util.Arrays.stream(controllerClass.getDeclaredConstructors())
                .filter(candidate -> candidate.getParameterCount() == 9).findFirst().orElseThrow();
        Object controller = constructor.newInstance(work, cli, null, null, null, null, null, 124, null);
        try {
            var recovery = controllerClass.getDeclaredMethod("recoverTemporaryWork");
            recovery.setAccessible(true);
            recovery.invoke(controller);
        } finally {
            CountDownLatch closed = new CountDownLatch(1);
            Function0<Unit> after = () -> { closed.countDown(); return Unit.INSTANCE; };
            controllerClass.getMethod("close", Function0.class).invoke(controller, after);
            if (!closed.await(30, TimeUnit.SECONDS)) throw new AssertionError("controller did not close");
        }
    }
}
