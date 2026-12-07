package com.crowdfund.security;

import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDetailsServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserDetailsServiceImpl userDetailsService;

    private User aditya;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(userDetailsService, "adminEmail", "admin@crowdfund.com");
        aditya = new User("Aditya", "aditya@crowdfund.com", "bcryptHash", Role.CREATOR);
        aditya.setId(10L);
    }

    @Test
    @DisplayName("should authenticate using case-insensitive email")
    void shouldLoadByCaseInsensitiveEmail() {
        when(userRepository.findByEmailIgnoreCase("Aditya@crowdfund.com")).thenReturn(Optional.of(aditya));

        UserDetails details = userDetailsService.loadUserByUsername("Aditya@crowdfund.com");

        assertEquals("aditya@crowdfund.com", details.getUsername());
        assertTrue(details.isEnabled());
    }

    @Test
    @DisplayName("should authenticate using unique display name")
    void shouldLoadByUniqueName() {
        when(userRepository.findByEmailIgnoreCase("aditya")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("aditya")).thenReturn(Optional.empty());
        when(userRepository.findByNameIgnoreCase("aditya")).thenReturn(List.of(aditya));

        UserDetails details = userDetailsService.loadUserByUsername("aditya");

        assertEquals("aditya@crowdfund.com", details.getUsername());
    }

    @Test
    @DisplayName("should reject ambiguous display name matching multiple users")
    void shouldRejectAmbiguousName() {
        User other = new User("Aditya", "aditya2@crowdfund.com", "hash2", Role.CONTRIBUTOR);
        when(userRepository.findByEmailIgnoreCase("Aditya")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("Aditya")).thenReturn(Optional.empty());
        when(userRepository.findByNameIgnoreCase("Aditya")).thenReturn(List.of(aditya, other));

        assertThrows(UsernameNotFoundException.class, () ->
                userDetailsService.loadUserByUsername("Aditya"));
    }
}
