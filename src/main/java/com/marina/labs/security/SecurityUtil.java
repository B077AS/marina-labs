package com.marina.labs.security;

import com.marina.labs.model.entity.User;
import com.marina.labs.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SecurityUtil {

    private final UserRepository userRepository;

    public User getCurrentUser(CustomUserDetails principal) {
        if (principal == null) {
            return null;
        }
        return userRepository.findById(principal.getUser().getId())
                .orElse(principal.getUser());
    }
}
