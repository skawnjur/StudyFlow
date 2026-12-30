package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.User;

public record UserResponse(int userID, String email, String fullName) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getUserID(), user.getEmail(), user.getFullName());
    }
}
