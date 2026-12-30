package uk.gov.defra.trade.imports.plants.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.utility.DockerImageName;

class ContainerImagesTest {

    private static final String DOCKERFILE_SUFFIX = ".Dockerfile";

    static List<String> imageNames() throws IOException, URISyntaxException {
        Path containers = Path.of(ContainerImagesTest.class.getResource("/containers").toURI());
        try (Stream<Path> dockerfiles = Files.list(containers)) {
            return dockerfiles
                .map(path -> path.getFileName().toString())
                .filter(fileName -> fileName.endsWith(DOCKERFILE_SUFFIX))
                .map(fileName -> fileName.substring(0, fileName.length() - DOCKERFILE_SUFFIX.length()))
                .toList();
        }
    }

    @ParameterizedTest
    @MethodSource("imageNames")
    void named_returnsTheImageItsDockerfileNamesWithATagThatNamesOneRelease(String imageName) {
        DockerImageName image = ContainerImages.named(imageName);

        assertThat(image.getVersionPart())
            .isNotBlank()
            .isNotEqualTo("latest")
            .doesNotMatch("\\d+(\\.\\d+)?");
    }

    @Test
    void named_imageWithNoDockerfile_failsNamingTheDockerfileItLookedFor() {
        assertThatThrownBy(() -> ContainerImages.named("no-such-image"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("No container image file: /containers/no-such-image.Dockerfile");
    }
}
