package com.crowdfund.security;

import com.crowdfund.entity.User;
import com.crowdfund.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Loads user details from the database for Spring Security authentication.
 * Supports case-insensitive email login as well as unique display name or username prefix lookup.
 */
@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    @Value("${crowdfund.security.admin.email:admin@crowdfund.com}")
    private String adminEmail;

    public UserDetailsServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String identifier) throws UsernameNotFoundException {
        if (identifier == null || identifier.isBlank()) {
            throw new UsernameNotFoundException("Identifier cannot be blank");
        }
        String trimmed = identifier.trim();

        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(trimmed);
        if (userOpt.isEmpty()) {
            userOpt = userRepository.findByEmail(trimmed);
        }
        if (userOpt.isEmpty() && trimmed.equalsIgnoreCase("admin")) {
            userOpt = userRepository.findByEmailIgnoreCase(adminEmail);
        }
        if (userOpt.isEmpty() && !trimmed.contains("@")) {
            List<User> byName = userRepository.findByNameIgnoreCase(trimmed);
            if (byName != null && byName.size() == 1) {
                userOpt = Optional.of(byName.get(0));
            } else {
                List<User> byPrefix = userRepository.findByEmailStartingWithIgnoreCase(trimmed + "@");
                if (byPrefix != null && byPrefix.size() == 1) {
                    userOpt = Optional.of(byPrefix.get(0));
                }
            }
        }

        User user = userOpt.orElseThrow(() -> new UsernameNotFoundException(
                "No user found with username or email: " + trimmed));

        return new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPasswordHash(),
                user.isActive(),
                true,
                true,
                true,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }
}
