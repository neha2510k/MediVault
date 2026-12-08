package com.medivault.config;

import com.medivault.entity.User;
import com.medivault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * UserDetailsServiceImpl — bridges Spring Security's authentication system
 * with our application's User entity stored in MySQL.
 *
 * HOW THIS FITS IN SPRING SECURITY (for viva):
 * ─────────────────────────────────────────────────────────────────
 * Spring Security's DaoAuthenticationProvider (used for login) calls
 * loadUserByUsername() to retrieve user details for password verification.
 *
 * Our custom implementation:
 *   1. Queries MySQL via UserRepository using the provided username
 *   2. Returns a Spring Security UserDetails object
 *
 * The UserDetails object contains:
 *   - username: the login name
 *   - password: BCrypt hash (Spring Security compares this with the provided password)
 *   - authorities: the list of roles/permissions
 *
 * NOTE: This is used only during LOGIN authentication.
 * For subsequent requests, we use the JWT token (no DB lookup).
 * ─────────────────────────────────────────────────────────────────
 */
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    /**
     * Load a user from the database by username.
     *
     * @param username The username provided in the login request
     * @return Spring Security UserDetails object for authentication
     * @throws UsernameNotFoundException if no user with this username exists
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // Query database — throws exception if not found
        User user = userRepository.findByUsername(username)
            .orElseThrow(() -> new UsernameNotFoundException(
                "User not found with username: " + username
            ));

        // Build the Spring Security UserDetails from our User entity.
        // org.springframework.security.core.userdetails.User is a built-in
        // implementation of the UserDetails interface.
        return new org.springframework.security.core.userdetails.User(
            user.getUsername(),
            user.getPasswordHash(),  // BCrypt hash — Spring compares this
            List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }
}
