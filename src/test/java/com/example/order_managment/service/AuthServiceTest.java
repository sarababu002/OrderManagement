package com.example.order_managment.service;

import com.example.order_managment.Role;
import com.example.order_managment.dto.AuthResponse;
import com.example.order_managment.dto.LoginRequest;
import com.example.order_managment.dto.RegisterRequest;
import com.example.order_managment.entity.Customer;
import com.example.order_managment.entity.User;
import com.example.order_managment.exception.UserAlreadyExistsException;
import com.example.order_managment.jwt.JwtService;
import com.example.order_managment.repository.CustomerRepository;
import com.example.order_managment.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock UserRepository userRepository;
    @Mock CustomerRepository customerRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @InjectMocks AuthService authService;

    @Test void registersUserAndEncodesPassword() {
        RegisterRequest request = new RegisterRequest("Test", "test@example.com", "password123");
        when(customerRepository.existsByEmail(request.email())).thenReturn(false);
        when(passwordEncoder.encode(request.password())).thenReturn("encoded-password");
        String result = authService.registerUser(request);
        assertEquals("User created with username test@example.com", result);
        verify(customerRepository).save(any(Customer.class));
        verify(userRepository).save(argThat(user -> user.getUsername().equals(request.email()) && user.getPassword().equals("encoded-password")));
    }

    @Test void registrationFailsWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest("Test", "test@example.com", "password123");
        when(customerRepository.existsByEmail(request.email())).thenReturn(true);
        assertThrows(UserAlreadyExistsException.class, () -> authService.registerUser(request));
        verify(customerRepository, never()).save(any()); verify(userRepository, never()).save(any());
    }

    @Test void loginReturnsTokenForValidCredentials() {
        User user = new User(); user.setUsername("test@example.com"); user.setPassword("encoded-password"); user.setRole(Role.USER);
        LoginRequest request = new LoginRequest("test@example.com", "password123");
        when(userRepository.findByUsername(request.username())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(request.password(), user.getPassword())).thenReturn(true);
        when(jwtService.generateToken(user.getUsername(), user.getRole())).thenReturn("jwt-token");
        AuthResponse response = authService.login(request);
        assertEquals("jwt-token", response.token());
    }

    @Test void loginFailsForUnknownUsername() {
        LoginRequest request = new LoginRequest("unknown@example.com", "password123");
        when(userRepository.findByUsername(request.username())).thenReturn(Optional.empty());
        assertThrows(BadCredentialsException.class, () -> authService.login(request));
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test void loginFailsForIncorrectPassword() {
        User user = new User(); user.setUsername("test@example.com"); user.setPassword("encoded-password");
        LoginRequest request = new LoginRequest("test@example.com", "wrong-password");
        when(userRepository.findByUsername(request.username())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(request.password(), user.getPassword())).thenReturn(false);
        assertThrows(BadCredentialsException.class, () -> authService.login(request));
        verify(jwtService, never()).generateToken(any(), any());
    }
}

