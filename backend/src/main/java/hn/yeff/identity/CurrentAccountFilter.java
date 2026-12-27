package hn.yeff.identity;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

// Evita conservar el acceso desde otro navegador tras el cambio de contraseña.
final class CurrentAccountFilter extends OncePerRequestFilter {
    private static final PathPatternRequestMatcher API = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
    private final UserService users;
    private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

    CurrentAccountFilter(UserService users) {
        this.users = users;
    }

    // La cookie del navegador se restringe a /api. Pedir una imagen o el HTML no debe cerrar la sesión.
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !API.matches(request);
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
