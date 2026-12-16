package com.kova.shared.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class PublicRefTest {

    @RepeatedTest(200)
    void generatesReadableRefs() {
        String ref = PublicRef.generate().value();
        assertThat(ref).matches("KV-[23456789ABCDEFGHJKMNPQRSTVWXYZ]{6}");
        assertThat(ref.substring(3)).doesNotContain("0", "O", "1", "I", "L", "U");
    }

    @Test
    void parsesWhatPeopleType() {
        assertThat(PublicRef.parse(" kv-7f3k9q ").value()).isEqualTo("KV-7F3K9Q");
        assertThat(PublicRef.parse("7f3k9q").value()).isEqualTo("KV-7F3K9Q");
    }

    @Test
    void rejectsBadRefs() {
        assertThatThrownBy(() -> new PublicRef("KV-12345")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PublicRef("KV-OOOOOO")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PublicRef(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
