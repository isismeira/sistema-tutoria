package br.uff.tutoria.gateway.auth;

public record TokenResponse(String token, String tokenType, long expiresIn, String username) {
}
