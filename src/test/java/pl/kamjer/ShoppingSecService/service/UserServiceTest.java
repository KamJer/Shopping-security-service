package pl.kamjer.ShoppingSecService.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.kamjer.ShoppingSecService.exception.AuthenticationFailedException;
import pl.kamjer.ShoppingSecService.model.dto.TokenDto;
import pl.kamjer.ShoppingSecService.model.dto.UserInfoDto;
import pl.kamjer.ShoppingSecService.model.dto.UserRequestDto;
import pl.kamjer.ShoppingSecService.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtService jwtService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder, authenticationManager, jwtService);
    }

    private UserRequestDto userRequest(String userName, String password) {
        return UserRequestDto.builder().userName(userName).password(password).build();
    }

    @Test
    void insertUser_forExistingUserName_doesNotOverwriteAndSucceeds() {
        when(userRepository.existsByUserName("taken")).thenReturn(true);

        LocalDateTime savedTime = userService.insertUser(userRequest("taken", "password123"));

        assertNotNull(savedTime);
        verify(userRepository, never()).save(any());
    }

    @Test
    void insertUser_forNewUserName_savesUser() {
        when(userRepository.existsByUserName("newUser")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");

        LocalDateTime savedTime = userService.insertUser(userRequest("newUser", "password123"));

        assertNotNull(savedTime);
        verify(userRepository).save(any());
    }

    @Test
    void logUser_withBadCredentials_throwsGenericMessage() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        AuthenticationFailedException e = assertThrows(AuthenticationFailedException.class,
                () -> userService.logUser(userRequest("existsOrNot", "wrong")));

        assertEquals("Invalid username or password", e.getMessage());
        verify(userRepository, never()).findByUserName("existsOrNot");
    }

    @Test
    void logUser_forUnknownUser_throwsGenericMessage() {
        when(authenticationManager.authenticate(any())).thenReturn(null);
        when(userRepository.findByUserName("ghost")).thenReturn(Optional.empty());

        AuthenticationFailedException e = assertThrows(AuthenticationFailedException.class,
                () -> userService.logUser(userRequest("ghost", "password123")));

        assertEquals("Invalid username or password", e.getMessage());
    }

    @Test
    void validateUser_withInvalidToken_throwsGenericMessage() {
        when(jwtService.isAccessValid("bad-token")).thenReturn(false);

        AuthenticationFailedException e = assertThrows(AuthenticationFailedException.class,
                () -> userService.validateUser("bad-token"));

        assertEquals("Invalid or expired token", e.getMessage());
        verify(userRepository, never()).findByUserName(any());
    }

    @Test
    void validateUser_withValidTokenButMissingUser_throwsGenericMessage() {
        when(jwtService.isAccessValid("valid-token")).thenReturn(true);
        when(jwtService.extractUsernameAccess("valid-token")).thenReturn("ghost");
        when(userRepository.findByUserName("ghost")).thenReturn(Optional.empty());

        AuthenticationFailedException e = assertThrows(AuthenticationFailedException.class,
                () -> userService.validateUser("valid-token"));

        assertEquals("Invalid or expired token", e.getMessage());
    }

    @Test
    void validateUser_withValidToken_returnsUserInfo() {
        when(jwtService.isAccessValid("valid-token")).thenReturn(true);
        when(jwtService.extractUsernameAccess("valid-token")).thenReturn("alice");
        when(userRepository.findByUserName("alice")).thenReturn(Optional.of(
                pl.kamjer.ShoppingSecService.model.User.builder()
                        .userName("alice")
                        .savedTime(LocalDateTime.of(2026, 10, 10, 12, 0))
                        .role(Role.USER)
                        .build()
        ));

        UserInfoDto info = userService.validateUser("valid-token");

        assertEquals("alice", info.getUserName());
        assertEquals(Role.USER, info.getRole());
    }
}