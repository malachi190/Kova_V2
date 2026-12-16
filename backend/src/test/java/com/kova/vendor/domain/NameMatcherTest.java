package com.kova.vendor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NameMatcherTest {

    @Test
    void matchesInAnyOrderAndCase() {
        assertThat(NameMatcher.matches("OBI ADA CHIOMA", "Ada", "Obi", "Chioma")).isTrue();
        assertThat(NameMatcher.matches("ada c. obi", "Ada", "Obi", "Chioma")).isTrue();
        assertThat(NameMatcher.matches("OBI, ADA", "Ada", "Obi", null)).isTrue();
    }

    @Test
    void ignoresAccentsAndHyphens() {
        assertThat(NameMatcher.matches("ADEBAYO-OKONKWO FUNMILAYO", "Fúnmiláyọ̀", "Adebayo-Okonkwo", null)).isTrue();
    }

    @Test
    void needsBothFirstAndLastName() {
        assertThat(NameMatcher.matches("OBI CHIOMA", "Ada", "Obi", "Chioma")).isFalse();
        assertThat(NameMatcher.matches("ADA NWOSU", "Ada", "Obi", null)).isFalse();
        assertThat(NameMatcher.matches("ADAEZE OBI", "Ada", "Obi", null)).isFalse(); // whole words only
    }
}
