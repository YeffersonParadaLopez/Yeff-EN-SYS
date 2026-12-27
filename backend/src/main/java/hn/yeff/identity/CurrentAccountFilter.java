package hn.yeff.identity;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

// Evita conservar el acceso desde otro navegador tras el cambio de contraseña.
final class CurrentAccountFilter extends OncePerRequestFilter {
    // La misma lista rige tanto la autorización por rol como la invalidación de las sesiones antiguas.
    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher API = PATHS.matcher("/api/**");
    static final RequestMatcher READINESS = PATHS.matcher(HttpMethod.GET, ReadinessController.PATH);
    static final RequestMatcher DOCUMENTATION = new OrRequestMatcher(
            PATHS.matcher("/v3/api-docs"), PATHS.matcher("/v3/api-docs/**"), PATHS.matcher("/v3/api-docs.yaml"),
            PATHS.matcher("/swagger-ui/**"), PATHS.matcher("/swagger-ui.html"), PATHS.matcher("/webjars/**"));

    private final UserService users;
    private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

    CurrentAccountFilter(UserService users) {
        this.users = users;
    }

    // Fuera de /api solo el profesor puede abrir la documentación.
    // La cookie del alumno se limita a /api. Su ausencia en otras rutas no debe cerrar la sesión.
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (READINESS.matches(request)) return true;
        if (API.matches(request)) return false;
        if (!DOCUMENTATION.matches(request)) return true;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || !(auth.getPrincipal() instanceof UserService.Account account)
                || !account.role.equals("TEACHER");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserService.Account account
                && !users.isCurrent(account, BrowserKey.from(request, account.id))) {
            logout.logout(request, response, auth);
        }
        chain.doFilter(request, response);
    }
}
