package com.kova.shared.contact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class ContactTest {

    @ParameterizedTest
    @ValueSource(strings = {"08031234567", "8031234567", "2348031234567", "+2348031234567", "+234 803 123 4567",
            "0803-123-4567"})
    void normalizesNigerianNumbers(String input) {
        assertThat(PhoneNumber.normalize(input)).isEqualTo("+2348031234567");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0803123456", "+447911123456", "06031234567", "hello", "ada@kova.ng"})
    void rejectsOtherNumbers(String input) {
        assertThatThrownBy(() -> PhoneNumber.normalize(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void masksPhone() {
        assertThat(PhoneNumber.mask("+2348031234567")).isEqualTo("+234******4567");
    }

    @Test
    void normalizesAndMasksEmail() {
        assertThat(EmailAddress.normalize("  Ada.Obi@Mail.COM ")).isEqualTo("ada.obi@mail.com");
        assertThat(EmailAddress.mask("ada.obi@mail.com")).isEqualTo("a***@mail.com");
        assertThatThrownBy(() -> EmailAddress.normalize("not-an-email")).isInstanceOf(IllegalArgumentException.class);
    }
}
