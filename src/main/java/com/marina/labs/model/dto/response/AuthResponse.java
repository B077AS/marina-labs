package com.marina.labs.model.dto.response;

import com.marina.labs.model.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {

    private String email;
    private String username;
    private User.Role role;
    private Integer validationsUsed;
    private Integer validationsLimit;
}