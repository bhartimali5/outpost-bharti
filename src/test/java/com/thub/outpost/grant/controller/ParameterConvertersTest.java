package com.thub.outpost.grant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.grant.dto.AmountBand;
import com.thub.outpost.grant.entity.GrantStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Unit tests of the two query-parameter converters and the amount band definitions. */
class ParameterConvertersTest {

    @ParameterizedTest
    @CsvSource({"published,PUBLISHED", "PUBLISHED,PUBLISHED", "Draft,DRAFT", "' expired ',EXPIRED"})
    void statusConverter_ignoresCaseAndSurroundingSpaces(String input, GrantStatus expected) {
        assertThat(new GrantStatusConverter().convert(input)).isEqualTo(expected);
    }

    @Test
    void statusConverter_rejectsUnknownValues() {
        assertThatThrownBy(() -> new GrantStatusConverter().convert("archived"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"UNDER_10L,UNDER_10L", "10L_50L,FROM_10L_TO_50L", "50l_1cr,FROM_50L_TO_1CR", "' OVER_1CR ',OVER_1CR"})
    void amountBandConverter_acceptsTheApiValues(String input, AmountBand expected) {
        assertThat(new AmountBandConverter().convert(input)).isEqualTo(expected);
    }

    @Test
    void amountBandConverter_rejectsTheJavaConstantNames() {
        // The API value is "10L_50L"; the Java name FROM_10L_TO_50L is not part of the API.
        assertThatThrownBy(() -> new AmountBandConverter().convert("FROM_10L_TO_50L"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void bandsCoverEveryAmountExactlyOnce_withNoGapsOrOverlaps() {
        AmountBand[] bands = AmountBand.values();
        assertThat(bands[0].minInclusive()).isNull();
        assertThat(bands[bands.length - 1].maxExclusive()).isNull();
        for (int i = 0; i < bands.length - 1; i++) {
            // each band ends exactly where the next one starts
            assertThat(bands[i].maxExclusive()).isEqualByComparingTo(bands[i + 1].minInclusive());
        }
        assertThat(AmountBand.FROM_10L_TO_50L.minInclusive()).isEqualByComparingTo(new BigDecimal("1000000"));
        assertThat(AmountBand.OVER_1CR.minInclusive()).isEqualByComparingTo(new BigDecimal("10000000"));
    }
}
