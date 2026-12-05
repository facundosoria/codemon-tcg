package ar.edu.utn.frc.tup.piii.shared.exception;

import ar.edu.utn.frc.tup.piii.dtos.common.ErrorApi;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void noResourceFoundReturns404WithErrorFormat() {
        assertNotFound(handler.handleRouteNotFound(
                new NoResourceFoundException(HttpMethod.GET, "api/rankings/leaderboard")));
    }

    @Test
    void noHandlerFoundReturns404WithErrorFormat() {
        assertNotFound(handler.handleRouteNotFound(
                new NoHandlerFoundException("GET", "/api/nada", new HttpHeaders())));
    }

    @Test
    void springResolvesNoResourceFoundToTheNotFoundHandler() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(handler)
                .build();

        mvc.perform(get("/boom"))
                .andExpect(status().isNotFound());
    }

    private void assertNotFound(ResponseEntity<ErrorApi> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getError()).isEqualTo("Not Found");
        assertThat(response.getBody().getMessage()).isEqualTo("Resource not found");
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/boom")
        public String boom() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "boom");
        }
    }
}
