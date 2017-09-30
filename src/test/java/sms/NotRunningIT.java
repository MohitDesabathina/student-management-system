package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static sms.Jar.assertExit;
import static sms.Jar.awaitPort;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A rebuild while the app runs would delete half of {@code target}; the scripts stop before that. */
class NotRunningIT {
    @TempDir
    Path runtime;

    private static Process guard() throws IOException {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        List<String> command = windows
                ? List.of("cmd", "/c", "scripts\\not-running.bat")
                : List.of("sh", "scripts/not-running.sh");
        return new ProcessBuilder(command).redirectErrorStream(true).start();
    }

    @Test
    void theGuardStopsWhileTheAppRunsAndPassesAfterwards() throws Exception {
        try (Jar jar = new Jar(Map.of("SMS_RUNTIME_DIR", runtime.toString()))) {
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
            Process server = jar.launch("serve", "0");
            awaitPort(server);

            assertExit(guard(), 1, "still running");
            assertTrue(Files.exists(Path.of("target", "sms.jar")), "nothing was changed");

            Jar.kill(server);
            assertExit(guard(), 0, "");
        }
    }

    /** Java and Maven split paths at ';', so a build there fails with a message about a missing class. */
    @Test
    void aFolderWithASemicolonIsExplainedBeforeAnythingIsBuilt() throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        String name = windows ? "folder.bat" : "folder.sh";
        Path odd = Files.createDirectories(runtime.resolve("a;b"));
        // Run from copies by relative name: cmd splits an app path that holds an "&".
        for (Path folder : List.of(odd, runtime)) {
            Files.copy(Path.of("scripts", name), folder.resolve(name));
        }
        List<String> command = windows ? List.of("cmd", "/c", ".\\" + name) : List.of("sh", "./" + name);

        assertExit(new ProcessBuilder(command).directory(odd.toFile()).redirectErrorStream(true).start(), 1,
                "path contains ';'");
        assertExit(new ProcessBuilder(command).directory(runtime.toFile()).redirectErrorStream(true).start(), 0, "");
        for (String script : new String[] {"setup.bat", "setup.sh", "verify.bat", "verify.sh"}) {
            String text = Files.readString(Path.of(script));
            int asked = text.indexOf("scripts\\folder.bat");
            assertTrue(Math.max(asked, text.indexOf("scripts/folder.sh")) > 0, script);
        }
    }

    /** Running setup here would recurse, so the order inside each script is checked instead. */
    @Test
    void everyScriptThatRebuildsTheJarAsksTheGuardFirst() throws IOException {
        for (String[] script : new String[][] {{"setup.bat", "mvnw.cmd\" -B clean"}, {"setup.sh", "clean verify"},
            {"verify.bat", "-o -B verify"}, {"verify.sh", "-o -B verify"}}) {
            String text = Files.readString(Path.of(script[0]));
            int guard = text.indexOf("not-running");
            int build = text.indexOf(script[1]);

            assertTrue(build > 0, script[0]);
            assertTrue(guard > 0 && guard < build, script[0] + " must check before it builds");
        }
        assertEquals(false, Files.readString(Path.of("verify.bat")).indexOf("not-running")
                < Files.readString(Path.of("verify.bat")).indexOf("\n:full"), "fast builds no jar");
    }
}
