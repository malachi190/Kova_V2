package com.kova.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BannedWordsTest {

    @Test
    void normalizeIgnoresCaseAccentsAndPunctuation() {
        assertThat(BannedWords.normalize("  Fàke—NAIRA!! ")).isEqualTo("fake naira");
        assertThat(BannedWords.normalize("fake\n\n naira")).isEqualTo("fake naira");
        assertThat(BannedWords.normalize("***")).isEmpty();
    }
}
