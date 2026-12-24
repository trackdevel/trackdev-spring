package org.trackdev.api.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.trackdev.api.controller.exceptions.EntityException;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class HtmlSanitizerTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "<style>body{display:none}</style>",
            "<form action=//x><input type=password></form>",
            "<meta http-equiv=\"refresh\" content=\"0;url=//x\">",
            "<base href=//x>",
            "<link rel=stylesheet href=//x>",
            "<FORM>",
            "text\n<Style\n>",
            "<form/x>",
            "<form",
            "<b onmouseover=\"x()\">",
            "<b\nonfocus = x>",
            "<b/onfocus=x>",
            "<b title=\"a\"onfocus=x>",
            "<script>", "<img src=x>", "<iframe>", "<svg>", "[x](javascript:x)"
    })
    @DisplayName("dangerous HTML is rejected")
    void dangerousHtml_isRejected(String input) {
        EntityException ex = assertThrows(EntityException.class, () -> HtmlSanitizer.validate(input));
        assertEquals(ErrorConstants.INPUT_CONTAINS_HTML, ex.getMessage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "## Heading\n\n[x](https://example.org)",
            "- [ ] item\n\n| a | b |\n|---|---|\n| 1 | 2 |",
            "Return List<LinkedTask> and Set<FormField>",
            "class Task extends Base<BaseEntity> with Map<Metadata, StyleSheet>",
            "Use <base-layout> and <form-field>",
            "set config = true, connection=5 and version = 2",
            "if a < b and controller = c",
            "<b>bold</b> <br>"
    })
    @DisplayName("markdown and code are accepted")
    void ordinaryText_isAccepted(String input) {
        assertDoesNotThrow(() -> HtmlSanitizer.validate(input));
    }

    @Test
    @DisplayName("long hostile input is checked quickly")
    void longInput_isFast() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            HtmlSanitizer.containsHtml("<a".repeat(50_000));
            HtmlSanitizer.containsHtml("<a" + " on".repeat(50_000));
            HtmlSanitizer.containsHtml("<a on" + "a".repeat(100_000));
            HtmlSanitizer.containsHtml("<a ona" + " ".repeat(100_000));
        });
    }
}
