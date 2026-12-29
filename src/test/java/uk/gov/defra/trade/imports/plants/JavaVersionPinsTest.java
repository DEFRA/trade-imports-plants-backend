package uk.gov.defra.trade.imports.plants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class JavaVersionPinsTest {

    @Test
    void javaVersionFile_namesTheMajorThePomCompilesFor() throws IOException {
        String javaVersionFile = Files.readString(Path.of(".java-version")).strip();

        assertThat(javaVersionFile.split("\\.")[0]).isEqualTo(pomJavaVersion());
    }

    @Test
    void dockerfileBaseImage_runsTheMajorThePomCompilesFor() throws IOException {
        String baseImageTag = firstGroup(
            Files.readString(Path.of("Dockerfile")), "(?m)^FROM amazoncorretto:(\\S+) AS corretto$");

        assertThat(baseImageTag).startsWith(pomJavaVersion() + ".");
    }

    private static String pomJavaVersion() throws IOException {
        return firstGroup(Files.readString(Path.of("pom.xml")), "<java\\.version>(\\d+)</java\\.version>");
    }

    private static String firstGroup(String text, String regex) {
        Matcher match = Pattern.compile(regex).matcher(text);
        assertThat(match.find()).as("finds %s", regex).isTrue();
        return match.group(1);
    }
}
