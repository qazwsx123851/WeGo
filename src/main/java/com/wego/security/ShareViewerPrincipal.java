package com.wego.security;

import com.wego.entity.User;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Whoever is reading a trip through its share link.
 *
 * Not a person the application knows: there is no account and no row in users. The id is
 * the share link's, so everyone reading through one link is the same reader — which is
 * all PermissionChecker needs to answer "may this reader see the trip" (yes, while the link
 * exists) and "may they change it" (never).
 *
 * It is a UserPrincipal so that every controller written for a signed-in person shows its
 * page to this reader too; it lives for one request only (ShareViewerFilter) and is never
 * kept in the session.
 *
 * @contract
 *   - invariant: getId() is the share link's id, tripId the one trip it shows
 *   - invariant: isShareViewer() is true
 */
@Getter
public class ShareViewerPrincipal extends UserPrincipal {

    /** The only authority this reader has; nothing in the application asks for it. */
    public static final String AUTHORITY = "ROLE_SHARE_VIEWER";

    static final String NAME = "訪客";

    private final UUID tripId;

    /**
     * @contract
     *   - pre: linkId != null, tripId != null
     */
    public ShareViewerPrincipal(UUID linkId, UUID tripId) {
        super(User.builder()
                .id(linkId)
                .nickname(NAME)
                .provider("share")
                .providerId(linkId.toString())
                .build());
        this.tripId = tripId;
    }

    @Override
    public boolean isShareViewer() {
        return true;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(AUTHORITY));
    }
}
