package com.kronos.benchmark.core.security;

/**
 * Who sent the request, as Google's sign-in vouches for it.
 *
 * @param subject Google's stable ID of the account
 */
public record IapIdentity(String email, String subject) {
}
