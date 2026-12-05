package com.github.fmaiassistent.web.ui;

import com.github.fmaiassistent.player.PositionTextFormatter;
import com.github.fmaiassistent.domain.entity.PlayerEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ResourceLock("java.util.Locale.default")
class PositionTextFormatterTest {

    @Test
    void formatsPositionsUnderTurkishJvmLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("D(R)", PositionTextFormatter.format(playerWithPosition("DefenderRight")));
            assertEquals("AM(R)", PositionTextFormatter.format(playerWithPosition("AttackingMidfielderRight")));
            assertEquals("AM(L)", PositionTextFormatter.format(playerWithPosition("AttackingMidfielderLeft")));
            assertEquals("M(C)", PositionTextFormatter.format(playerWithPosition("MidfielderCentral")));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void formatsAttackingMidfielderLeftAsAml() {
        assertEquals("AM(L)", PositionTextFormatter.format(playerWithPosition("AttackingMidfielderLeft")));
    }

    @Test
    void formatsAttackingMidfielderRightAsAmr() {
        assertEquals("AM(R)", PositionTextFormatter.format(playerWithPosition("AttackingMidfielderRight")));
    }

    private static PlayerEntity playerWithPosition(String position) {
        Map<String, Object> row = new HashMap<>();
        row.put(position, 20);
        return PlayerEntity.fromExportRow(row);
    }
}
