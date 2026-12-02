package com.ajay.blindchess.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SanUtilsTest {

    @Test
    void shouldRecognizeCastlingWithCheckOrMateInChannelMessages() {
        assertTrue(SanUtils.isPotentialMoveInput("O-O+"));
        assertTrue(SanUtils.isPotentialMoveInput("0-0-0#"));
        assertTrue(SanUtils.hasValidSanShape("O-O+"));
        assertTrue(SanUtils.hasValidSanShape("0-0-0#"));
        assertEquals(List.of("O-O-O#"), SanUtils.normalizedCandidates("0-0-0#"));
    }

    @Test
    void shouldNormalizeKnightMove() {

        assertEquals(
                List.of("Nf3"),
                SanUtils.normalizedCandidates(
                        "nf3"
                )
        );
    }

    @Test
    void shouldNormalizePromotion() {

        assertEquals(
                List.of("e8=Q"),
                SanUtils.normalizedCandidates(
                        "e8=q"
                )
        );
    }

    @Test
    void shouldNormalizeCastling() {

        assertEquals(
                List.of("O-O"),
                SanUtils.normalizedCandidates(
                        "0-0"
                )
        );

        assertEquals(
                List.of("O-O-O"),
                SanUtils.normalizedCandidates(
                        "0-0-0"
                )
        );
    }

    @Test
    void uppercaseBMustAlwaysMeanBishop() {

        assertEquals(
                List.of("Bxc5"),
                SanUtils.normalizedCandidates(
                        "Bxc5"
                )
        );
    }

    @Test
    void lowercaseBCanRepresentPawnOrBishop() {

        assertEquals(
                List.of(
                        "bxc5",
                        "Bxc5"
                ),
                SanUtils.normalizedCandidates(
                        "bxc5"
                )
        );
    }

    @Test
    void shouldRecognizeSanShapes() {

        assertTrue(
                SanUtils.hasValidSanShape(
                        "Nbd2"
                )
        );

        assertTrue(
                SanUtils.hasValidSanShape(
                        "R1e2"
                )
        );

        assertTrue(
                SanUtils.hasValidSanShape(
                        "exd8=Q+"
                )
        );

        assertTrue(
                SanUtils.hasValidSanShape(
                        "O-O"
                )
        );

        assertFalse(
                SanUtils.hasValidSanShape(
                        "e9"
                )
        );
    }

    @Test
    void normalDiscordMessagesShouldBeIgnored() {

        assertFalse(
                SanUtils.isPotentialMoveInput(
                        "hello"
                )
        );

        assertFalse(
                SanUtils.isPotentialMoveInput(
                        "nice"
                )
        );

        assertTrue(
                SanUtils.isPotentialMoveInput(
                        "e4"
                )
        );

        assertTrue(
                SanUtils.isPotentialMoveInput(
                        "Nf3"
                )
        );
    }
}
