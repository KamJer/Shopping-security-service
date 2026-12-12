package pl.kamjer.ShoppingSecService.controller;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.kamjer.ShoppingSecService.exception.AuthenticationFailedException;
import pl.kamjer.ShoppingSecService.model.dto.TokenDto;
import pl.kamjer.ShoppingSecService.model.dto.UserAdminDto;
import pl.kamjer.ShoppingSecService.model.dto.UserDto;
import pl.kamjer.ShoppingSecService.model.dto.UserInfoDto;
import pl.kamjer.ShoppingSecService.model.dto.UserRequestDto;
import pl.kamjer.ShoppingSecService.service.JwtService;
import pl.kamjer.ShoppingSecService.service.Role;
import pl.kamjer.ShoppingSecService.service.UserService;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static pl.kamjer.ShoppingSecService.service.JwtService.REFRESH_TOKEN_EXP_DAYS;

@RestController
@AllArgsConstructor
@RequestMapping(path = "/user")
@Slf4j
public class UserController {

    private UserService userService;
    private JwtService jwtService;

    @PutMapping(path = "/savedTime")
    public ResponseEntity<?> putUserSavedTime(@RequestBody UserDto user) {
        userService.updateUserSavedTime(user);
        return ResponseEntity.ok().build();
    }

    @PostMapping
    public ResponseEntity<LocalDateTime> postUser(@Valid @RequestBody UserRequestDto user) {
        return ResponseEntity.ok(userService.insertUser(user));
    }

    @PostMapping(path = "/register")
    public ResponseEntity<LocalDateTime> registerUser(@Valid @RequestBody UserRequestDto user) {
//        always returns success (201 + savedTime) even when the user name already exists,
//        so the endpoint does not leak whether an account exists (username enumeration).
//        No auto-login: the client calls /user/log separately after registering.
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.insertUser(user));
    }

    @PostMapping(path = "/log")
    public ResponseEntity<TokenDto> loginUser(@RequestBody UserRequestDto user) {
        TokenDto tokens = userService.logUser(user);
        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", tokens.getRefreshToken())
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(Duration.ofDays(REFRESH_TOKEN_EXP_DAYS))
                .sameSite("Strict")
                .build();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(tokens);
    }

    @GetMapping(path = "/logout")
    public ResponseEntity<Boolean> logoutUser(HttpServletRequest request) {
        String refreshToken = parseRefreshTokenFromCookie(request);
        if (refreshToken != null && jwtService.isRefreshValid(refreshToken)) {
            try {
                jwtService.revokeAllTokensForUser(jwtService.extractUserNameRefresh(refreshToken));
            } catch (Exception e) {
                log.warn("Could not revoke tokens on logout", e);
            }
        }
        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", "")
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(0)
                .sameSite("Strict")
                .build();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(true);
    }

    @GetMapping(path = "/refresh")
    public ResponseEntity<TokenDto> refresh(HttpServletRequest request) {
        String authorizationHeader = request.getHeader("Authorization");
        String token;
        if (authorizationHeader != null) {
            token = authorizationHeader;
        } else {
            token = request.getCookies() == null ? null : Stream.of(request.getCookies())
                    .filter(cookie -> cookie.getName().equals("refreshToken"))
                    .map(Cookie::getValue)
                    .findFirst()
                    .orElse(null);
        }
        if (token == null) {
            throw new AuthenticationFailedException("Invalid or expired token");
        }
        TokenDto tokens = jwtService.refresh(token);
        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", tokens.getRefreshToken())
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(Duration.ofDays(REFRESH_TOKEN_EXP_DAYS))
                .sameSite("Strict")
                .build();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(tokens);
    }

    @GetMapping
    public ResponseEntity<UserInfoDto> validateUser(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new AuthenticationFailedException("Invalid or expired token");
        }
        return ResponseEntity.ok(userService.validateUser(authHeader.substring(7)));
    }

    @GetMapping(path = "/all")
    public ResponseEntity<List<UserAdminDto>> getAllUsers() {
        return ResponseEntity.ok(userService.getAllUsers());
    }

    @PatchMapping(path = "/{userName}/role/{role}")
    public ResponseEntity<Void> changeUserRole(@PathVariable String userName, @PathVariable Role role) {
        userService.changeUserRole(userName, role);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping(path = "/{userName}")
    public ResponseEntity<Void> deleteUser(@PathVariable String userName) {
        userService.deleteUser(userName);
        return ResponseEntity.ok().build();
    }

    @PatchMapping(path = "/{userName}/password")
    public ResponseEntity<Void> changeUserPassword(@PathVariable String userName, @RequestBody UserRequestDto user) {
        userService.changeUserPassword(userName, user.getPassword());
        return ResponseEntity.ok().build();
    }

    private String parseRefreshTokenFromCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        return Stream.of(request.getCookies())
                .filter(cookie -> cookie.getName().equals("refreshToken"))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
