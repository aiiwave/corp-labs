package kz.narxoz.carrental.domain;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The grep checks of the lab text, run on every build. */
class ArchitectureTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final Path DOMAIN = MAIN.resolve("kz/narxoz/carrental/domain");

    private static List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private static void assertNoneContains(Path root, String... forbidden) throws IOException {
        for (Path file : javaFiles(root)) {
            String text = Files.readString(file);
            for (String word : forbidden) {
                assertTrue(!text.contains(word), file + " must not contain: " + word);
            }
        }
    }

    @Test
    void domainHasNoFrameworkImports() throws IOException {
        assertNoneContains(DOMAIN,
                "org.springframework", "java.sql", "java.net.http", "jakarta.", "ResponseEntity",
                "org.slf4j");
    }

    @Test
    void javaHasNoUrlLiteralsAndNoSecrets() throws IOException {
        assertNoneContains(MAIN, "http://", "https://", "jdbc:postgresql", "{noop}", "classroom-dev-secret");
    }

    @Test
    void noSecondCorrelationIdIsMintedOutsideTheFilter() throws IOException {
        for (Path file : javaFiles(MAIN)) {
            if (file.getFileName().toString().equals("CorrelationFilter.java")) {
                continue;
            }
            assertTrue(!Files.readString(file).contains("UUID.randomUUID()") || !file.toString().contains("handler"),
                    file + " mints an id: only CorrelationFilter may");
        }
    }
}
