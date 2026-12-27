package hn.yeff.identity;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    record Login(@NotBlank @Size(max = 40) String username,
                 @NotBlank @Size(max = 128) String password, @Size(max = 48) String deviceName) {}

    record PasswordChange(@NotBlank @Size(max = 128) String currentPassword,
                          @NotBlank @Size(min = 12, max = 128) String newPassword) {}

    record Profile(String username, String displayName, String role) {
        static Profile of(UserService.Account account) {
            return new Profile(account.getUsername(), account.displayName, account.role);
        }
    }

    private final AuthenticationManager manager;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository tokens;
    private final UserService users;
    private final LoginAttempts attempts;
    private final BrowserAuthorization browsers;
    private final AccessLog events;
    private final boolean secureCookies;
    private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

    AuthController(AuthenticationManager manager, HttpSessionSecurityContextRepository contexts,
                   HttpSessionCsrfTokenRepository tokens, UserService users, LoginAttempts attempts,
                   BrowserAuthorization browsers, AccessLog events,
                   @Value("${server.servlet.session.cookie.secure:false}") boolean secureCookies) {
        this.browsers = browsers;
        this.events = events;
        this.secureCookies = secureCookies;
        this.manager = manager;
        this.contexts = contexts;
        this.tokens = tokens;
        this.users = users;
        this.attempts = attempts;
    }

    @GetMapping("/csrf")
    Map<String, String> csrf(CsrfToken csrf) {
        return Map.of("token", csrf.getToken(), "headerName", csrf.getHeaderName());
    }

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody @Valid Login login, HttpServletRequest request, HttpServletResponse response) {
        String username = UserService.normalized(login.username);
        String ip = request.getRemoteAddr();
        attempts.reserve(ip, username);
        Authentication authentication;
        try {
            authentication = manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(username, login.password));
        } catch (AuthenticationException ex) {
            events.failedLogin(username);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario o contraseña incorrectos.");
        }

        attempts.clear(ip, username);
        var account = (UserService.Account) authentication.getPrincipal();
        var pending = browsers.verify(account, BrowserKey.from(request, account.id), login.deviceName);
        if (pending != null) {
            if (pending.key() != null) {
                response.addHeader(HttpHeaders.SET_COOKIE,
                    BrowserKey.issue(account.id, pending.key(), secureCookies || request.isSecure()).toString());
            }
            return ResponseEntity.accepted().body(Map.of("confirmation", pending.code()));
        }
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication, request, response);
        tokens.saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return ResponseEntity.ok(Profile.of(account));
    }

    @GetMapping("/me")
    Profile me(Authentication auth) {
        return Profile.of(users.loadUserByUsername(auth.getName()));
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@RequestBody @Valid PasswordChange change, Authentication auth,
                HttpServletRequest request, HttpServletResponse response) {
        attempts.reserve(request.getRemoteAddr(), auth.getName());
        users.changePassword(auth.getName(), change.currentPassword, change.newPassword);
        attempts.clear(request.getRemoteAddr(), auth.getName());
        logout.logout(request, response, auth);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        long id = users.idOf(auth.getName());
        logout.logout(request, response, auth);
        events.record(id, id, "LOGOUT");
    }
}
