import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

final class MavenBootstrap {
    private static final List<Integer> RETRY_DELAYS_SECONDS = List.of(15, 30, 60);
    private static final String RATE_LIMIT_MESSAGE = "response code: 429";

    record Attempt(int exitCode, String output) {
    }

    @FunctionalInterface
    interface Sleeper {
        void sleep(int seconds) throws InterruptedException;
    }

    public static void main(String[] args) throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        List<String> command = windows
            ? List.of("cmd.exe", "/d", "/c", "mvnw.cmd", "-B", "-v")
            : List.of("./mvnw", "-B", "-v");

        int exitCode = retry(() -> run(command), seconds -> TimeUnit.SECONDS.sleep(seconds));
        System.exit(exitCode);
    }

    static int retry(Callable<Attempt> runner, Sleeper sleeper) throws Exception {
        for (int attempt = 0; ; attempt++) {
            Attempt result = runner.call();
            System.out.print(result.output());
            if (result.exitCode() == 0
                    || !result.output().contains(RATE_LIMIT_MESSAGE)
                    || attempt == RETRY_DELAYS_SECONDS.size()) {
                return result.exitCode();
            }

            int delay = RETRY_DELAYS_SECONDS.get(attempt);
            System.out.printf("Maven download rate limited. Retrying in %ds.%n", delay);
            sleeper.sleep(delay);
        }
    }

    private static Attempt run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        var output = new FutureTask<>(() -> {
            try (var input = process.getInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        });
        Thread.ofVirtual().start(output);
        try {
            if (!process.waitFor(180, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Maven Wrapper initialization timed out");
            }
            return new Attempt(process.exitValue(), output.get(10, TimeUnit.SECONDS));
        } finally {
            if (process.isAlive()) {
                for (var child : process.descendants().toList().reversed()) {
                    child.destroyForcibly();
                }
                process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
            output.cancel(true);
        }
    }
}
