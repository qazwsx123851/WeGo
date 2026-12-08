package com.wego.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The link that lets anyone who holds it read a trip without signing in.
 *
 * It is not an invitation: opening it makes nobody a member. A trip has at most one; it
 * works until someone who may share the trip stops sharing, which deletes it. Sharing again
 * makes a new one with a new token, so a link that was taken back never works again.
 *
 * The id doubles as the id of "whoever is reading through this link" wherever the
 * application asks who is looking (PermissionChecker, ShareViewerPrincipal). It is not a
 * secret; the token is.
 *
 * @contract
 *   - invariant: tripId, token, createdBy and createdAt are never null
 *   - invariant: token is unique and cryptographically random
 *   - invariant: at most one link per trip (uk_share_link_trip)
 *
 * @see InviteLink
 */
@Entity
@Table(name = "share_links", uniqueConstraints = {
    @UniqueConstraint(name = "uk_share_link_trip", columnNames = "trip_id"),
    @UniqueConstraint(name = "uk_share_link_token", columnNames = "token")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShareLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "trip_id", nullable = false, updatable = false)
    private UUID tripId;

    @Column(name = "token", nullable = false, updatable = false, length = 64)
    @Builder.Default
    private String token = InviteLink.generateSecureToken();

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    /**
     * Equality based on ID for JPA entity identity.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ShareLink that = (ShareLink) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    /** Without the token: this text ends up in logs. */
    @Override
    public String toString() {
        return "ShareLink{id=" + id + ", tripId=" + tripId + '}';
    }
}
