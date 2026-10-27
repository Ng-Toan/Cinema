package com.ngtoan.cinema.application.auth;

/** Only constructed by the verified OIDC boundary, never deserialized from an HTTP request. */
public record GoogleIdentity(String subject,String email,boolean emailVerified,String fullName) {}
