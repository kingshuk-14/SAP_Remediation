package com.s4cc.security;

import jakarta.persistence.*;

/** Application user. Passwords are stored as BCrypt hashes only. */
@Entity
@Table(name = "app_user")
public class UserAccount {

    @Id
    @Column(length = 60)
    private String username;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 80)
    private String displayName;

    /** ADMIN, ARCHITECT, DEVELOPER, VIEWER */
    @Column(nullable = false, length = 20)
    private String role;

    private boolean enabled = true;

    public UserAccount() {
    }

    public UserAccount(String username, String passwordHash, String displayName, String role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.role = role;
    }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}
