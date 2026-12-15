package com.llmgateway.provider;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChatMessage (

        @NotBlank
        @Pattern(
                regexp = "system|user|assistant|developer",
                message="must be one of the given role: system,user,dev,assistant"
        )
        String role,

        @NotNull String content,
        @Size(max = 64) String name

){
}
