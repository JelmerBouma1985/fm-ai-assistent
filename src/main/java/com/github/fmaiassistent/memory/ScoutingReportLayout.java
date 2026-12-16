package com.github.fmaiassistent.memory;

import java.io.IOException;

/** Exact-build native scouting ABI, anchored by UID-checked live reports and native callers. */
public record ScoutingReportLayout(
        long managerRva, long clockRva, long peopleRva, int peopleHeaderRel,
        int uidRel, int indexRel, int employmentRel, int contractTeamRel, int teamClubRel,
        int staffDisplacement, int playerDisplacement, int playerStaffDisplacement, int humanDisplacement,
        int judgementRel, int jobRel, int reportsRel, int extraRel, int percentRel,
        int categoryRel, int extraJcaRel, long factoryRva, long registerRva,
        long lookupRva, long extraDestructorRva, long extraFreeRva, long tagFreeRva,
        int rttiDisplacementRel, int playerVbtableRel, int playerVbtablePersonRel,
        int tagPersonRel, int tagStaffRel, int tagTeamRel,
        long recruitmentEntryAllocateRva, int humanDataRel, int recruitmentContextRel,
        int recruitmentEntriesRel, int recruitmentEntryTagRel, long recruitmentEntryVtableRva,
        long recruitmentEntryPoolRva, long recruitmentEntryInitRva, long recruitmentEntryDeleteRva,
        long recruitmentEntryAddRva, int recruitmentEntryBytes, int recruitmentEntryDateRel,
        int recruitmentEntryIdRel, int recruitmentEntryDefaultsRel, int recruitmentEntryDeliveryRel,
        long recruitmentEntryPoolGuardRva, int recruitmentPoolsBeginRel, int recruitmentPoolsEndRel,
        int recruitmentPoolPointerBytes) {
    /** Steam build 27154886, verified with native callers, RTTI and live ownership anchors. */
    public static ScoutingReportLayout current() {
        return new ScoutingReportLayout(0x58C9E40, 0x5883560, 0x58D8630, 0x80,
                0x0C, 0x08, 0xA8, 0x10, 0x30, 0x100, 0x288, 0x380, 0x440,
                0x2C, 0x26, 0x110, 0x30, 0x3F, 0x40, 0x84,
                0x27E3F20, 0xFB1250, 0xF9FFE0, 0x1AFED20, 0xFD74C0, 0x594300,
                4, 8, 4, 0, 8, 16,
                0x154760, 0x388, 0xBD8, 0x138, 0x18, 0x4E79D88,
                0x58E0978, 0x2EFDDC0, 0xF50470, 0x283B8B0, 0x58, 8, 12, 0x4C, 0x54, 0x58E09B8,
                0x18, 0x20, 8);
    }

    /** Steam build 27314995, verified with native callers, RTTI and live ownership anchors. */
    public static ScoutingReportLayout steam27314995() {
        return new ScoutingReportLayout(0x58CAE40, 0x5884560, 0x58D9630, 0x80,
                0x0C, 0x08, 0xA8, 0x10, 0x30, 0x100, 0x288, 0x380, 0x440,
                0x2C, 0x26, 0x110, 0x30, 0x3F, 0x40, 0x84,
                0x27E4360, 0xFB1690, 0xFA0420, 0x1AFF160, 0xFD7900, 0x594740,
                4, 8, 4, 0, 8, 16,
                0x154730, 0x388, 0xBD8, 0x138, 0x18, 0x4E7AD88,
                0x58E1978, 0x2EFE130, 0xF508B0, 0x283BCF0, 0x58, 8, 12, 0x4C, 0x54, 0x58E19B8,
                0x18, 0x20, 8);
    }

    public static ScoutingReportLayout forModule(String profile) throws IOException {
        if (NativeModuleProfile.STEAM_27314995_SHA256.equals(profile)) return steam27314995();
        if (NativeModuleProfile.STEAM_27154886_SHA256.equals(profile)) return current();
        if (NativeModuleProfile.FM27_SHA256.equals(profile)) return original();
        throw new IOException("This FM build is not supported for creating scout reports");
    }

    public static ScoutingReportLayout original() {
        return new ScoutingReportLayout(0x56F32C8, 0x56AD378, 0x5703738, 0x80,
                0x0C, 0x08, 0xA8, 0x10, 0x30, 0x100, 0x288, 0x380, 0x440,
                0x2C, 0x26, 0x110, 0x30, 0x3F, 0x40, 0x84,
                0x2675F00, 0xF2EF90, 0xF1E130, 0x1A22D10, 0xF54940, 0x55B790,
                4, 8, 4, 0, 8, 16,
                0x1570C0, 0x388, 0xBD8, 0x138, 0x18, 0x4CBE7D8,
                0x5709D90, 0x2D13FE0, 0xECEAB0, 0x26CB630, 0x58, 8, 12, 0x4C, 0x54, 0x5709DD0,
                0x18, 0x20, 8);
    }
}
