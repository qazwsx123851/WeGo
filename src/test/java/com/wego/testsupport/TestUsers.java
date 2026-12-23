package com.wego.testsupport;

import com.wego.entity.User;
import com.wego.security.UserPrincipal;

import java.util.UUID;

/**
 * The people of the tests.
 *
 * A test that only needs "someone signed in" takes one from here; a test about a user's
 * own fields (the profile, signing in) builds the user itself, so what it asserts is in
 * front of the reader.
 */
public final class TestUsers {

    public static final String EMAIL = "test@example.com";

    private TestUsers() {
    }

    /**
     * @contract
     *   - post: a Google user with this id and name, EMAIL as the address, no picture
     */
    public static User user(UUID id, String nickname) {
        return User.builder()
                .id(id)
                .email(EMAIL)
                .nickname(nickname)
                .provider("google")
                .providerId("google-" + id)
                .build();
    }

    /** A user with a new id. */
    public static User user(String nickname) {
        return user(UUID.randomUUID(), nickname);
    }

    /** The user as Spring Security knows them once signed in. */
    public static UserPrincipal principal(User user) {
        return new UserPrincipal(user);
    }
}
