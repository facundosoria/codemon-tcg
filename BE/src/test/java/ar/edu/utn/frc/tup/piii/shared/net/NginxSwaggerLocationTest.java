package ar.edu.utn.frc.tup.piii.shared.net;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NginxSwaggerLocationTest {

    @ParameterizedTest
    @ValueSource(strings = {"nginx.conf", "nginx.server.conf", "nginx.prod.conf"})
    void swaggerLocationsWinOverTheStaticAssetsRule(String file) throws IOException {
        Path path = Path.of("..", "FE", file);
        assumeTrue(Files.exists(path), "El frontend no está disponible en este build");
        String conf = Files.readString(path).replace("\r\n", "\n");

        assertThat(conf)
                .contains("location ~* \\.(js|css|woff2|woff|ttf)$ {")
                .contains("location ^~ /swagger-ui {\n        proxy_pass http://api:8080/swagger-ui;")
                .contains("location ^~ /v3/api-docs {\n        proxy_pass http://api:8080/v3/api-docs;")
                .doesNotContain("location /swagger-ui {")
                .doesNotContain("location /v3/api-docs {");
    }
}
