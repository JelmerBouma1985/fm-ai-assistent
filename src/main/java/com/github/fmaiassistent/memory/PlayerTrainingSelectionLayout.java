package com.github.fmaiassistent.memory;

/** FM27 27.0.0+2486695 training-role selection, native15F3FD0/15EAF40/46F1700. */
public record PlayerTrainingSelectionLayout(long positionRolesRva, long attributesBeginRva, long attributesEndRva,
        int positions, int attributeBase, int firstAttribute, int currentAbility, int cachedAbility,
        java.util.List<CodeAnchor> codeAnchors) {
    public PlayerTrainingSelectionLayout { codeAnchors = java.util.List.copyOf(codeAnchors); }
    public record CodeAnchor(int rva, int bytes, String sha256) { }
    public static int positionAttributeIndex(int position) {
        return switch (position) {
            case 0 -> 0; case 1 -> 1; case 2 -> 4; case 3 -> 2; case 4 -> 3;
            case 5 -> 14; case 6 -> 13; case 7 -> 5; case 8 -> 8; case 9 -> 6;
            case 10 -> 7; case 11 -> 11; case 12 -> 9; case 13 -> 10; case 14 -> 12;
            default -> throw new IllegalArgumentException("Invalid native position");
        };
    }
    public static PlayerTrainingSelectionLayout current() {
        return new PlayerTrainingSelectionLayout(0x5708BB8L, 0x5708A48L, 0x5708A50L,
                0x150, 0x148, 0x17, 0x264, 0x273, java.util.List.of(
                new CodeAnchor(0x46F1A80,944,"5df4f0524e094e3c598b1de4f4fff16dc46149e3f58edb6b4f985990a8803c46"),
                new CodeAnchor(0x3C53E10,3168,"6f04b6cb2a2c180abed35fcef52ded6bdb5a1d4f97f52c2f4afd540d9e06b917"),
                new CodeAnchor(0x15EAF40,704,"1ebcdf9cf2fa5635e4205f9cf2d8f6261385c37e4ca8ba042aefa0b9375cb05d"),
                new CodeAnchor(0x46F1700,896,"937eac7991b00e6b38b6c96090a14c9b74628261a969b8a9d5ef858fc54bbf69"),
                new CodeAnchor(0x15F3FD0,1104,"e6861add8e86df8d281ee9c7f84456bf84b387eeac04cad8f1d176d4b7b63877"),
                new CodeAnchor(0x4FBC68C,99,"dcd419fd828e310ce7893f6847651a9303d2d99a4d81a0c9d00a92f9f02c0319")));
    }

    public static PlayerTrainingSelectionLayout forModule(String profile) {
        if (NativeModuleProfile.FM27_SHA256.equals(profile)) return current();
        if (NativeModuleProfile.STEAM_27314995_SHA256.equals(profile)) {
            return new PlayerTrainingSelectionLayout(NativeModuleProfile.fitnessRva(profile, 0x5708BB8),
                    NativeModuleProfile.fitnessRva(profile, 0x5708A48), NativeModuleProfile.fitnessRva(profile, 0x5708A50),
                    0x150, 0x148, 0x17, 0x264, 0x273, java.util.List.of(
                    new CodeAnchor(0x16AE080, 694, "62e7da7a88e9a6687e45dd8c6332ac696b125539446775ba715fa824123ccb0b"),
                    new CodeAnchor(0x16B7130, 1097, "4fc938d8ac384609e86136c6065dab9b913e880d32eb29e13ff65346e6f1358c"),
                    new CodeAnchor(0xD0890, 1323, "b171e4425f609d8c5ba69917dc553e7155ee64b1013db7f6f6be405c70ac4a5a"),
                    new CodeAnchor(0x49BE540, 1132, "87ca4bbf622061769946ac83f6907cec6564132982d0eaa077f8b5c29604d2da")));
        }
        if (NativeModuleProfile.STEAM_27154886_SHA256.equals(profile)) {
            return new PlayerTrainingSelectionLayout(NativeModuleProfile.fitnessRva(profile, 0x5708BB8),
                    NativeModuleProfile.fitnessRva(profile, 0x5708A48), NativeModuleProfile.fitnessRva(profile, 0x5708A50),
                    0x150, 0x148, 0x17, 0x264, 0x273, java.util.List.of(
                    new CodeAnchor(0x16ADC40, 694, "64bf0f7acc4807dc2cd5d382e1ae727f4f16d97a31f63e3f70809d325a7cf024"),
                    new CodeAnchor(0x16B6CF0, 1097, "14a3115f3ac53b033b1b2d2dae543e93b06e95fdddca929b6b4584fa51ee2204"),
                    new CodeAnchor(0xD08C0, 1323, "c56a58713a96d626f3c2ce4511abbfeb6fd6e44fb2ccfac4cb24110a6492b278"),
                    new CodeAnchor(0x49BE150, 1132, "7e4210c02625dbec07d5268eb5b058817ebd623bec1ff6ce523acb2ca42a0cc6")));
        }
        if (NativeModuleProfile.STEAM_26797085_SHA256.equals(profile)) {
            return new PlayerTrainingSelectionLayout(NativeModuleProfile.fitnessRva(profile, 0x5708BB8),
                    NativeModuleProfile.fitnessRva(profile, 0x5708A48), NativeModuleProfile.fitnessRva(profile, 0x5708A50),
                    0x150, 0x148, 0x17, 0x264, 0x273, java.util.List.of(
                    new CodeAnchor(0x166A4C0, 694, "242c28b00f6031b96c7c24530fae154e7542e85f6a1a72c512867f6570be79fb"),
                    new CodeAnchor(0x1673530, 1097, "1a336e6e4a135bc5cddf92e272022cdf49dfcdf63229fd7c6f08aa9111917346"),
                    new CodeAnchor(0x75640, 1323, "0450866bab1f252c62048e11745cc6fdacac3e45ee6ee73705f5278145329014"),
                    new CodeAnchor(0x4847BF0, 1132, "78909b7dab8917303f1f5345680922166029ecd7b0e6e02122fd9183323aa944")));
        }
        if (!NativeModuleProfile.STEAM_26620374_SHA256.equals(profile))
            throw new IllegalArgumentException("Training role selection is not verified for this FM27 image");
        return new PlayerTrainingSelectionLayout(NativeModuleProfile.fitnessRva(profile, 0x5708BB8),
                NativeModuleProfile.fitnessRva(profile, 0x5708A48), NativeModuleProfile.fitnessRva(profile, 0x5708A50),
                0x150, 0x148, 0x17, 0x264, 0x273, java.util.List.of(
                new CodeAnchor(0x4978F60, 726, "37d1dec1c0d08a4348ddabbbe3861c4c37d33222c61386a06e534cb259487fdc"),
                new CodeAnchor(0x4978A70, 1258, "59a75a68d255347f2338009683bd3a1be58ca09cfe9f2c9dec60462e52c51067"),
                new CodeAnchor(0x3E6E400, 2465, "354b95c07043423964b8c0f3581e60b1f62ce608e535103d83727e9e0c207ee8"),
                new CodeAnchor(0x166A060, 694, "bac20aa5d4e3568a899bdd6b2df4e823a96e7b4fee90a005e4c6b1a98c94af46"),
                new CodeAnchor(0x16730D0, 1097, "7acfa659f2e63956f152d953e54cbd8beaa4bf7375d80b4c23c1a5e63775c855")));
    }
}
