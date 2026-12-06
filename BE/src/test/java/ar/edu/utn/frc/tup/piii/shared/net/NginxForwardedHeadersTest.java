package ar.edu.utn.frc.tup.piii.shared.net;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NginxForwardedHeadersTest {

    private static final Pattern LOCATION = Pattern.compile("(?ms)^    location [^\\n]*\\{.*?^    \\}");

    @ParameterizedTest
    @ValueSource(strings = {"nginx.conf", "nginx.server.conf", "nginx.prod.conf"})
    void everyApiLocationReplacesForwardedFor(String file) throws IOException {
        Path path = Path.of("..", "FE", file);
        assumeTrue(Files.exists(path), "El frontend no está disponible en este build");
        String conf = Files.readString(path).replace("\r\n", "\n");

        assertThat(conf).doesNotContain("$proxy_add_x_forwarded_for");

        Matcher locations = LOCATION.matcher(conf);
        int apiLocations = 0;
        while (locations.find()) {
            String block = locations.group();
            if (block.contains("proxy_pass http://api:8080")) {
                apiLocations++;
                assertThat(block).contains("proxy_set_header X-Forwarded-For $remote_addr;");
            }
        }
        assertThat(apiLocations).isPositive();
    }
}
