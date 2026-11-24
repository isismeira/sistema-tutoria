package br.uff.tutoria.gateway.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do login. */
public record CredenciaisRequest(
        @NotBlank(message = "username é obrigatório")
        @Size(max = 64, message = "username deve ter no máximo 64 caracteres") String username,
        @NotBlank(message = "password é obrigatório") @Utf8MaxBytes String password) {
}
