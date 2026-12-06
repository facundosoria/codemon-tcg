package ar.edu.utn.frc.tup.piii.shared.ratelimit;

import ar.edu.utn.frc.tup.piii.shared.net.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    // endpoint label → (limit, windowSeconds)
    private static final Map<String, int[]> RULES = Map.of(
        "/api/auth/login",       new int[]{10, 60},
        "/api/auth/register",    new int[]{5,  60},
        "/api/payments/create",  new int[]{3,  60}
    );

    private final RateLimitService rateLimitService;

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) throws Exception {
        String path = request.getRequestURI();
        int[] rule = RULES.get(path);
        if (rule == null) return true;

        String ip = ClientIp.from(request);
        String label = path.substring(path.lastIndexOf('/') + 1); // "login", "register", "create"

        if (!rateLimitService.isAllowed(label, ip, rule[0], rule[1])) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Too many requests. Please try again later.\"}");
            return false;
        }
        return true;
    }
}
