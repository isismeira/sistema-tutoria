package br.uff.tutoria.gateway.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Corpo do registro: username 3-32 [a-zA-Z0-9_.-], password >= 6. */
public record RegistroRequest(
        @NotBlank(message = "username é obrigatório")
        @Size(min = 3, max = 32, message = "username deve ter entre 3 e 32 caracteres")
        @Pattern(regexp = "[a-zA-Z0-9_.-]*", message = "username aceita apenas letras, números, '_', '.' e '-'")
        String username,
        @NotBlank(message = "password é obrigatório")
        @Size(min = 6, message = "password deve ter ao menos 6 caracteres")
        @Utf8MaxBytes
        String password) {
}
