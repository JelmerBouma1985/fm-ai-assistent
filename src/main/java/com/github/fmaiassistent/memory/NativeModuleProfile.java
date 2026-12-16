package com.github.fmaiassistent.memory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Exact identity of the supported FM27 executable image. */
public final class NativeModuleProfile {
    public static final String FM27_SHA256 = "bc940e472418fc5c214208d7cf30fecf600f689b6f9d71c11ba19a2df0fe057f";
    public static final String FM27_2701_SHA256 = "f79b0a3413dd0e3f461b0afbc3ff397003f4a26d7525a30717428de6a8b91196";
    /** Steam build 26577676; RTTI roots retain the 27.0.1 addresses. */
    public static final String STEAM_26577676_SHA256 = "8c6971ce0b1c8afe6529ea3f46205a5175aea988a97d7421a980da42e23fe340";
    public static final String STEAM_26620374_SHA256 = "d12202dd01c3911d4c4e55e778f37b2251ffb10f9cf8cecc3b9ec08ece622c6b";
    /** Steam build 26797085; core roots verified against the installed image and loaded save. */
    public static final String STEAM_26797085_SHA256 = "4781439443abfb4b8197de03f1bed5b76063c862d014cfe01c5f54d83c9875ee";
    /** Steam build 27154886; roots verified against the installed image and loaded save. */
    public static final String STEAM_27154886_SHA256 = "c986c4696bd672d0e78491d51fd5fb141268cfabc5fc13256879e54a1b2d95d4";
    /** Steam build 27314995; RTTI, native code and loaded-save roots verified. */
    public static final String STEAM_27314995_SHA256 = "56f41570fc37ef339e31fa95646b5247c1c3d7fe2aea69f701a43d17783eb0e5";
    public static final String UPDATED_SHA256 = "252ff8fb5b7a4a5a5464db6ba632e309eef9b6e65ffa992ae20575a189e66c6a";
    /** Xbox / PC Game Pass image (Microsoft Store package of Football Manager 27). */
    public static final String GAME_PASS_SHA256 = "c0a4466f8183a999917de285d47ec19f12b746e29417e402ef55ff927b927df5";
    /** Game Pass 27.1.0 (package 0.9.2524.0). */
    public static final String GAME_PASS_2524_SHA256 = "e499d2bddbe90568eae0b86fa39f64ec0b13f96ae5ddd0c94ffb7fc0ba861920";
    private static final Map<String, Long> MODULE_BYTES = Map.of(
            FM27_SHA256, 433_986_560L, UPDATED_SHA256, 404_308_480L, GAME_PASS_SHA256, 391_445_504L,
            FM27_2701_SHA256, 398_661_632L, STEAM_26577676_SHA256, 408_383_448L,
            STEAM_26620374_SHA256, 410_993_112L, GAME_PASS_2524_SHA256, 395_449_344L,
            STEAM_26797085_SHA256, 406_938_072L, STEAM_27154886_SHA256, 401_909_208L, STEAM_27314995_SHA256, 411_553_240L);

    /** Exact roots anchored by RTTI, captured native instruction matches and live registry checks. */
    private static final Map<Integer, Integer> STEAM_27314995_RVAS = Map.ofEntries(
            Map.entry(0x3019a0, 0x3265e0),
            Map.entry(0x301bd0, 0x326810),
            Map.entry(0xf47d90, 0xfcad20),
            Map.entry(0xf4a0f0, 0xfcd0b0),
            Map.entry(0x4afb6d8, 0x4cb1878),
            Map.entry(0x4afc130, 0x4cb2310),
            Map.entry(0x4afc134, 0x4cb2314),
            Map.entry(0x4afec20, 0x4cb4e30),
            Map.entry(0x4afff50, 0x4cb6260),
            Map.entry(0x4b00ae8, 0x4cb6e48),
            Map.entry(0x4b01058, 0x4cb73b8),
            Map.entry(0x4b01814, 0x4cb7b74),
            Map.entry(0x4c8c3a4, 0x4e43270),
            Map.entry(0x4c8c898, 0x4e5aad8),
            Map.entry(0x4cb2718, 0x4e516e8),
            Map.entry(0x4cc08d8, 0x4e7cfe8),
            Map.entry(0x4cda1f8, 0x4e97948),
            Map.entry(0x4cdfad8, 0x4e9d308),
            Map.entry(0x4ce1108, 0x4e9e6b8),
            Map.entry(0x4cec0b8, 0x4ea97b8),
            Map.entry(0x4cf07f8, 0x4eaf628),
            Map.entry(0x4cf0cc8, 0x4eafaf8),
            Map.entry(0x4cf6078, 0x4eb5158),
            Map.entry(0x4d2a24c, 0x4eee1ac),
            Map.entry(0x4d2e314, 0x4ef2618),
            Map.entry(0x4d34208, 0x4eeb938),
            Map.entry(0x4d36acc, 0x4ef29d8),
            Map.entry(0x4d8be78, 0x4f49ea8),
            Map.entry(0x4dc2288, 0x4f7ec88),
            Map.entry(0x4dc91f8, 0x4f85d08),
            Map.entry(0x4e195b8, 0x4fdea78),
            Map.entry(0x4ebd048, 0x508e9f8),
            Map.entry(0x4ebd1bc, 0x508eb6c),
            Map.entry(0x4ebd42c, 0x508eddc),
            Map.entry(0x4ebd504, 0x508eeb4),
            Map.entry(0x4ed8a58, 0x50a92e8),
            Map.entry(0x4f392e8, 0x510f0e8),
            Map.entry(0x4f53f28, 0x5129d58),
            Map.entry(0x4f65538, 0x50e0bf8),
            Map.entry(0x4f75f38, 0x5142d78),
            Map.entry(0x4fbb698, 0x5182c28),
            Map.entry(0x4fbb700, 0x5182c90),
            Map.entry(0x5131588, 0x52fb788),
            Map.entry(0x56ad378, 0x5884560),
            Map.entry(0x56c212a, 0x589982a),
            Map.entry(0x56f23b0, 0x58ca090),
            Map.entry(0x56f2ef0, 0x58cab00),
            Map.entry(0x56f32c8, 0x58cae40),
            Map.entry(0x56f5d08, 0x58cd818),
            Map.entry(0x56f5de0, 0x58cd8d0),
            Map.entry(0x56ff311, 0x58d6f81),
            Map.entry(0x56ff347, 0x58d6fb7),
            Map.entry(0x57035e8, 0x58d94e0),
            Map.entry(0x57036d0, 0x58d95c8),
            Map.entry(0x57036e0, 0x58d95d8),
            Map.entry(0x57036e8, 0x58d95e0),
            Map.entry(0x5703710, 0x58d9608),
            Map.entry(0x5703730, 0x58d9628),
            Map.entry(0x5703738, 0x58d9630),
            Map.entry(0x5703768, 0x58d9660),
            Map.entry(0x5703de0, 0x58d9cd8),
            Map.entry(0x5708a48, 0x58e05d8),
            Map.entry(0x5708a50, 0x58e05e0),
            Map.entry(0x5708bb8, 0x58e0780),
            Map.entry(0x5709280, 0x58e0de8));

    /** RTTI identities, native references and live roots; arithmetic checked with isolated native emulation. */
    private static final Map<Integer, Integer> STEAM_27154886_RVAS = Map.ofEntries(
            Map.entry(0x3019A0, 0x3261A0),
            Map.entry(0x301BD0, 0x3263D0),
            Map.entry(0xF47D90, 0xFCA8E0),
            Map.entry(0xF4A0F0, 0xFCCC70),
            Map.entry(0x4AFB6D8, 0x4CB0878),
            Map.entry(0x4AFC130, 0x4CB1310),
            Map.entry(0x4AFC134, 0x4CB1314),
            Map.entry(0x4AFEC20, 0x4CB3E30),
            Map.entry(0x4AFFF50, 0x4CB5260),
            Map.entry(0x4B00AE8, 0x4CB5E48),
            Map.entry(0x4B01058, 0x4CB63B8),
            Map.entry(0x4B01814, 0x4CB6B74),
            Map.entry(0x4C8C3A4, 0x4E42270),
            Map.entry(0x4C8C898, 0x4E59AD8),
            Map.entry(0x4CB2718, 0x4E506E8),
            Map.entry(0x4CC08D8, 0x4E7BFE8),
            Map.entry(0x4CDA1F8, 0x4E96948),
            Map.entry(0x4CDFAD8, 0x4E9C308),
            Map.entry(0x4CE1108, 0x4E9D6B8),
            Map.entry(0x4CEC0B8, 0x4EA87B8),
            Map.entry(0x4CF07F8, 0x4EAE628),
            Map.entry(0x4CF0CC8, 0x4EAEAF8),
            Map.entry(0x4CF6078, 0x4EB4158),
            Map.entry(0x4D2A24C, 0x4EED1AC),
            Map.entry(0x4D2E314, 0x4EF1618),
            Map.entry(0x4D34208, 0x4EEA938),
            Map.entry(0x4D36ACC, 0x4EF19D8),
            Map.entry(0x4D8BE78, 0x4F48EA8),
            Map.entry(0x4DC2288, 0x4F7DC88),
            Map.entry(0x4DC91F8, 0x4F84D08),
            Map.entry(0x4E195B8, 0x4FDDA78),
            Map.entry(0x4EBD048, 0x508D9F8),
            Map.entry(0x4EBD1BC, 0x508DB6C),
            Map.entry(0x4EBD42C, 0x508DDDC),
            Map.entry(0x4EBD504, 0x508DEB4),
            Map.entry(0x4ED8A58, 0x50A82E8),
            Map.entry(0x4F392E8, 0x510E0E8),
            Map.entry(0x4F53F28, 0x5128D58),
            Map.entry(0x4F65538, 0x50DFBF8),
            Map.entry(0x4F75F38, 0x5141D78),
            Map.entry(0x4FBB698, 0x5181C28),
            Map.entry(0x4FBB700, 0x5181C90),
            Map.entry(0x5131588, 0x52FA788),
            Map.entry(0x56AD378, 0x5883560),
            Map.entry(0x56C212A, 0x589882A),
            Map.entry(0x56F23B0, 0x58C9090),
            Map.entry(0x56F2EF0, 0x58C9B00),
            Map.entry(0x56F32C8, 0x58C9E40),
            Map.entry(0x56F5D08, 0x58CC818),
            Map.entry(0x56F5DE0, 0x58CC8D0),
            Map.entry(0x56FF311, 0x58D5F81),
            Map.entry(0x56FF347, 0x58D5FB7),
            Map.entry(0x57035E8, 0x58D84E0),
            Map.entry(0x57036D0, 0x58D85C8),
            Map.entry(0x57036E0, 0x58D85D8),
            Map.entry(0x57036E8, 0x58D85E0),
            Map.entry(0x5703710, 0x58D8608),
            Map.entry(0x5703730, 0x58D8628),
            Map.entry(0x5703738, 0x58D8630),
            Map.entry(0x5703768, 0x58D8660),
            Map.entry(0x5703DE0, 0x58D8CD8),
            Map.entry(0x5708A48, 0x58DF5D8),
            Map.entry(0x5708A50, 0x58DF5E0),
            Map.entry(0x5708BB8, 0x58DF780),
            Map.entry(0x5709280, 0x58DFDE8));

    /** RTTI class/this-offset matches and live registry, date, manager and rule-version roots.
     * Medical/training roots are independently relocated; arithmetic is checked against native emulation. */
    private static final Map<Integer, Integer> STEAM_26797085_RVAS = Map.ofEntries(
            Map.entry(0x3019A0, 0x31E810),
            Map.entry(0x301BD0, 0x31EA40),
            Map.entry(0xF47D90, 0xFA5560),
            Map.entry(0xF4A0F0, 0xFA78C0),
            Map.entry(0x4AFB6D8, 0x4C58A78),
            Map.entry(0x4AFC130, 0x4C594D0),
            Map.entry(0x4AFC134, 0x4C594D4),
            Map.entry(0x4AFEC20, 0x4C5BFE0),
            Map.entry(0x4AFFF50, 0x4C5D400),
            Map.entry(0x4B01814, 0x4C5ECE4),
            Map.entry(0x4C8C3A4, 0x4DE7E80),
            Map.entry(0x4D2A24C, 0x4E8C3DC),
            Map.entry(0x4D2E314, 0x4E90488),
            Map.entry(0x4D34208, 0x4E964A0),
            Map.entry(0x4D36ACC, 0x4E90B7C),
            Map.entry(0x4EBD048, 0x50321B8),
            Map.entry(0x4EBD1BC, 0x503232C),
            Map.entry(0x4EBD42C, 0x503259C),
            Map.entry(0x4EBD504, 0x5032674),
            Map.entry(0x4ED8A58, 0x504D788),
            Map.entry(0x4FBB698, 0x512ADA8),
            Map.entry(0x4FBB700, 0x512AE10),
            Map.entry(0x5131588, 0x52A3528),
            Map.entry(0x56F23B0, 0x586BEE8),
            Map.entry(0x56F5D08, 0x586F868),
            Map.entry(0x56F5DE0, 0x586F940),
            Map.entry(0x56FF311, 0x5879199),
            Map.entry(0x56FF347, 0x58791CF),
            Map.entry(0x5703710, 0x587B7F8),
            Map.entry(0x5703DE0, 0x587BEC8),
            Map.entry(0x5708A48, 0x58828E8),
            Map.entry(0x5708A50, 0x58828F0),
            Map.entry(0x5708BB8, 0x5882A58),
            Map.entry(0x5709280, 0x5883120),
            Map.entry(0x4B00AE8, 0x4C5DFB8),
            Map.entry(0x4B01058, 0x4C5E528),
            Map.entry(0x4C8C898, 0x4DFF338),
            Map.entry(0x4CB2718, 0x4DF6298),
            Map.entry(0x4CC08D8, 0x4E21778),
            Map.entry(0x4CDA1F8, 0x4E3C1C8),
            Map.entry(0x4CDFAD8, 0x4E41B88),
            Map.entry(0x4CE1108, 0x4E42F38),
            Map.entry(0x4CEC0B8, 0x4E4E018),
            Map.entry(0x4CF07F8, 0x4E52768),
            Map.entry(0x4CF0CC8, 0x4E52C38),
            Map.entry(0x4CF6078, 0x4E57FE8),
            Map.entry(0x4D8BE78, 0x4EECF78),
            Map.entry(0x4DC2288, 0x4F23188),
            Map.entry(0x4DC91F8, 0x4F2A0F8),
            Map.entry(0x4E195B8, 0x4F82608),
            Map.entry(0x4F392E8, 0x50B7438),
            Map.entry(0x4F53F28, 0x50D20A8),
            Map.entry(0x4F65538, 0x5085808),
            Map.entry(0x4F75F38, 0x50EB028),
            Map.entry(0x56AD378, 0x58268E0),
            Map.entry(0x56C212A, 0x583BAAA),
            Map.entry(0x56F2EF0, 0x586CA40),
            Map.entry(0x56F32C8, 0x586CE18),
            Map.entry(0x57035E8, 0x587B6D0),
            Map.entry(0x57036D0, 0x587B7B8),
            Map.entry(0x57036E0, 0x587B7C8),
            Map.entry(0x57036E8, 0x587B7D0),
            Map.entry(0x5703730, 0x587B818),
            Map.entry(0x5703738, 0x587B820),
            Map.entry(0x5703768, 0x587B850));

    /** Steam 26620374: live RTTI class/this-offset matches and validated registry/global roots. */
    private static final Map<Integer, Integer> STEAM_26620374_RVAS = Map.ofEntries(
            Map.entry(0x3019A0, 0x31E3D0),
            Map.entry(0x301BD0, 0x31E600),
            Map.entry(0xF47D90, 0xFA51A0),
            Map.entry(0xF4A0F0, 0xFA7500),
            Map.entry(0x4AFB6D8, 0x4C58A68),
            Map.entry(0x4AFC130, 0x4C594C0),
            Map.entry(0x4AFC134, 0x4C594C4),
            Map.entry(0x4AFEC20, 0x4C5BFD0),
            Map.entry(0x4AFFF50, 0x4C5D3F0),
            Map.entry(0x4B01814, 0x4C5ECD4),
            Map.entry(0x4C8C3A4, 0x4DE7E80),
            Map.entry(0x4D2A24C, 0x4E8C3DC),
            Map.entry(0x4D2E314, 0x4E90488),
            Map.entry(0x4D34208, 0x4E964A0),
            Map.entry(0x4D36ACC, 0x4E90B7C),
            Map.entry(0x4EBD048, 0x50322F8),
            Map.entry(0x4EBD42C, 0x50326DC),
            Map.entry(0x4EBD1BC, 0x503246C),
            Map.entry(0x4EBD504, 0x50327B4),
            Map.entry(0x4FBB698, 0x512AED8),
            Map.entry(0x4FBB700, 0x512AF40),
            Map.entry(0x4ED8A58, 0x504D8C8),
            Map.entry(0x5131588, 0x52A3668),
            Map.entry(0x56F23B0, 0x586BED0),
            Map.entry(0x56F5D08, 0x586F848),
            Map.entry(0x56F5DE0, 0x586F920),
            Map.entry(0x56FF311, 0x5879199),
            Map.entry(0x56FF347, 0x58791CF),
            Map.entry(0x5703710, 0x587B7F8),
            Map.entry(0x5703DE0, 0x587BEC8),
            Map.entry(0x5708BB8, 0x5882A58),
            Map.entry(0x5708A48, 0x58828E8),
            Map.entry(0x5708A50, 0x58828F0),
            Map.entry(0x5709280, 0x5883120),
            Map.entry(0x4B00AE8, 0x4C5DFA8),
            Map.entry(0x4B01058, 0x4C5E518),
            Map.entry(0x4C8C898, 0x4DFF338),
            Map.entry(0x4CB2718, 0x4DF6298),
            Map.entry(0x4CC08D8, 0x4E21778),
            Map.entry(0x4CDA1F8, 0x4E3C1C8),
            Map.entry(0x4CDFAD8, 0x4E41B88),
            Map.entry(0x4CE1108, 0x4E42F38),
            Map.entry(0x4CEC0B8, 0x4E4E018),
            Map.entry(0x4CF07F8, 0x4E52768),
            Map.entry(0x4CF0CC8, 0x4E52C38),
            Map.entry(0x4CF6078, 0x4E57FE8),
            Map.entry(0x4D8BE78, 0x4EECF78),
            Map.entry(0x4DC2288, 0x4F23188),
            Map.entry(0x4DC91F8, 0x4F2A0F8),
            Map.entry(0x4E195B8, 0x4F826B8),
            Map.entry(0x4F392E8, 0x50B7568),
            Map.entry(0x4F53F28, 0x50D21D8),
            Map.entry(0x4F65538, 0x5085938),
            Map.entry(0x4F75F38, 0x50EB158),
            Map.entry(0x56AD378, 0x58268E0),
            Map.entry(0x56C212A, 0x583BAAA),
            Map.entry(0x56F2EF0, 0x586CA20),
            Map.entry(0x56F32C8, 0x586CDF8),
            Map.entry(0x57035E8, 0x587B6D0),
            Map.entry(0x57036D0, 0x587B7B8),
            Map.entry(0x57036E0, 0x587B7C8),
            Map.entry(0x57036E8, 0x587B7D0),
            Map.entry(0x5703730, 0x587B818),
            Map.entry(0x5703738, 0x587B820),
            Map.entry(0x5703768, 0x587B850));

    /** Exact roots from the captured FM27 27.0.1+2494687 Steam image (build 26385295). */
    private static final Map<Integer, Integer> FM27_2701_RVAS = Map.ofEntries(
            Map.entry(0x57036D0, 0x5820710),
            Map.entry(0x4CF6078, 0x4DFA1E8),
            Map.entry(0x4CF07F8, 0x4DF4968),
            Map.entry(0x4CF0CC8, 0x4DF4E38),
            Map.entry(0x57036E8, 0x5820728),
            Map.entry(0x4CDFAD8, 0x4DE3B78),
            Map.entry(0x56AD378, 0x57CA3B8),
            Map.entry(0x57036E0, 0x5820720),
            Map.entry(0x4CDA1F8, 0x4DDE298),
            Map.entry(0x4F65538, 0x507E7D8),
            Map.entry(0x4CE1108, 0x4DE51A8),
            Map.entry(0x4DC2288, 0x4EC6D88),
            Map.entry(0x56C212A, 0x57DF16A),
            Map.entry(0x5703768, 0x58207A8),
            Map.entry(0x4B00AE8, 0x4C04B08),
            Map.entry(0x4DC91F8, 0x4ECDCF8),
            Map.entry(0x4F53F28, 0x506C938),
            Map.entry(0x4B01058, 0x4C05078),
            Map.entry(0x5703730, 0x5820770),
            Map.entry(0x4CEC0B8, 0x4DF0228),
            Map.entry(0x5703738, 0x5820778),
            Map.entry(0x56F2EF0, 0x580FF30),
            Map.entry(0x4C8C898, 0x4D908D8),
            Map.entry(0x4F392E8, 0x5051CD8),
            Map.entry(0x4E195B8, 0x4F26178),
            Map.entry(0x4CB2718, 0x4DB6758),
            Map.entry(0x4D8BE78, 0x4E908B8),
            Map.entry(0x4F75F38, 0x50901E8),
            Map.entry(0x4CC08D8, 0x4DC4938),
            Map.entry(0x57035E8, 0x5820628),
            Map.entry(0x56F32C8, 0x5810308));

    /**
     * The Game Pass image is packed differently, so its roots are not a constant shift of the
     * Steam image. Each legacy root was resolved on the live Game Pass process: vtables by
     * RTTI class name and this-offset, globals by a unique live value, registry slots relative
     * to the registry table. Roots without a unique match are absent, and the features that
     * need them stay unavailable instead of reading a guessed address.
     */
    private static final Map<Integer, Integer> GAME_PASS_RVAS = Map.ofEntries(
            Map.entry(0x4B00AE8, 0x4AC05F8),  // db::FULL_CONTRACT
            Map.entry(0x4B01058, 0x4AC0B68),  // db::BASIC_CONTRACT
            Map.entry(0x4C8C898, 0x4C3CB08),  // TRANSFER_MANAGER (+0x18 view)
            Map.entry(0x4CB2718, 0x4C62AE8),  // db::NON_PLAYING_DATA member
            Map.entry(0x4CC08D8, 0x4C70268),  // db::HUMAN_NON_PLAYER (+0x440 PERSON view)
            Map.entry(0x4CDA1F8, 0x4C89B68),  // db::CLUB
            Map.entry(0x4CDFAD8, 0x4C8F438),  // db::COMP
            Map.entry(0x4CE1108, 0x4C90A78),  // db::TEAM
            Map.entry(0x4CEC0B8, 0x4C9B0E8),  // db::NATIONAL_TEAM_CONTAINER
            Map.entry(0x4CF07F8, 0x4C9F8A8),  // db::CLUB_FINANCE_BASE
            Map.entry(0x4CF0CC8, 0x4C9FD78),  // db::CLUB_FINANCE
            Map.entry(0x4CF6078, 0x4CA5198),  // db::AWARD
            Map.entry(0x4D8BE78, 0x4D3B3C8),  // db::ACTUAL_NON_PLAYER (+0x100 PERSON view)
            Map.entry(0x4DC2288, 0x4D71998),  // db::NATIONAL_TEAM
            Map.entry(0x4DC91F8, 0x4D78AF8),  // db::LOAN_CONTRACT
            Map.entry(0x4E195B8, 0x4DC39C8),  // LOAN_OFFER
            Map.entry(0x4F392E8, 0x4EE4098),  // FULL_TRANSFER_OFFER
            Map.entry(0x4F53F28, 0x4EFE928),  // db::B_CLUB_CONTRACT
            Map.entry(0x4F65538, 0x4F103F8),  // db::LEAGUE_BODY_CLUB
            Map.entry(0x4F75F38, 0x4F21258),  // db::ACTUAL_PLAYER_AND_NON_PLAYER (+0x380 PERSON view)
            Map.entry(0x56AD378, 0x56257C8),  // current game date
            Map.entry(0x56F2EF0, 0x5672240),  // transfer-manager root
            Map.entry(0x56F32C8, 0x5672618),  // current human manager
            Map.entry(0x57035E8, 0x5683BD8),  // database registry table
            Map.entry(0x57036D0, 0x5683CC0),  // registry slot +0xE8
            Map.entry(0x57036E0, 0x5683CD0),  // registry slot +0xF8 (clubs)
            Map.entry(0x57036E8, 0x5683CD8),  // registry slot +0x100 (competitions)
            Map.entry(0x5703730, 0x5683D20),  // registry slot +0x148
            Map.entry(0x5703738, 0x5683D28),  // registry slot +0x150 (people)
            Map.entry(0x5703768, 0x5683D58)); // registry slot +0x180 (teams)

    /** Game Pass 27.1.0: roots resolved by RTTI class name and this-offset, or by a unique live value. */
    private static final Map<Integer, Integer> GAME_PASS_2524_RVAS = Map.ofEntries(
            Map.entry(0x4B00AE8, 0x4897AA8),  // db::FULL_CONTRACT
            Map.entry(0x4B01058, 0x4898018),  // db::BASIC_CONTRACT
            Map.entry(0x4C8C898, 0x4A26E28),  // TRANSFER_MANAGER (+0x18 view)
            Map.entry(0x4CB2718, 0x4A1E5A8),  // db::NON_PLAYING_DATA member
            Map.entry(0x4CC08D8, 0x4A47238),  // db::HUMAN_NON_PLAYER (+0x440 PERSON view)
            Map.entry(0x4CDA1F8, 0x4A5E628),  // db::CLUB
            Map.entry(0x4CDFAD8, 0x4A62638),  // db::COMP
            Map.entry(0x4CE1108, 0x4A63288),  // db::TEAM
            Map.entry(0x4CEC0B8, 0x4A6C0C8),  // db::NATIONAL_TEAM_CONTAINER
            Map.entry(0x4CF07F8, 0x4A702E8),  // db::CLUB_FINANCE_BASE
            Map.entry(0x4CF0CC8, 0x4A707B8),  // db::CLUB_FINANCE
            Map.entry(0x4CF6078, 0x4A75248),  // db::AWARD
            Map.entry(0x4D8BE78, 0x4AF4318),  // db::ACTUAL_NON_PLAYER (+0x100 PERSON view)
            Map.entry(0x4DC2288, 0x4B23B28),  // db::NATIONAL_TEAM
            Map.entry(0x4DC91F8, 0x4B2A708),  // db::LOAN_CONTRACT
            Map.entry(0x4E195B8, 0x4B68EB8),  // LOAN_OFFER
            Map.entry(0x4F392E8, 0x4C6E928),  // FULL_TRANSFER_OFFER
            Map.entry(0x4F53F28, 0x4C88668),  // db::B_CLUB_CONTRACT
            Map.entry(0x4F65538, 0x4C40AE8),  // db::LEAGUE_BODY_CLUB
            Map.entry(0x4F75F38, 0x4C9F1E8),  // db::ACTUAL_PLAYER_AND_NON_PLAYER (+0x380 PERSON view)
            Map.entry(0x56AD378, 0x539DD10),  // current game date
            Map.entry(0x56C212A, 0x53B2EEA),  // UEFA coefficient rule version
            Map.entry(0x56F2EF0, 0x53EAD60),  // transfer-manager root
            Map.entry(0x56F32C8, 0x53EB138),  // current human manager
            Map.entry(0x57035E8, 0x53FACA0),  // database registry table
            Map.entry(0x57036D0, 0x53FAD88),  // registry slot +0xE8
            Map.entry(0x57036E0, 0x53FAD98),  // registry slot +0xF8 (clubs)
            Map.entry(0x57036E8, 0x53FADA0),  // registry slot +0x100 (competitions)
            Map.entry(0x5703730, 0x53FADE8),  // registry slot +0x148
            Map.entry(0x5703738, 0x53FADF0),  // registry slot +0x150 (people)
            Map.entry(0x5703768, 0x53FAE20)); // registry slot +0x180 (teams)

    /** Hashing a 400 MB image takes seconds; a module file is hashed once per size and timestamp.
     * A file replaced with identical size and a preserved timestamp keeps its earlier identity;
     * game updates rewrite the file, and record anchors still guard every read. */
    private static final Map<Path, CachedIdentity> IDENTITIES = new ConcurrentHashMap<>();

    private NativeModuleProfile() { }

    /** Medical/training arithmetic is verified only for these exact executable images. */
    public static boolean supportsFitness(String profile) {
        return FM27_SHA256.equals(profile) || STEAM_26620374_SHA256.equals(profile)
                || STEAM_26797085_SHA256.equals(profile) || STEAM_27154886_SHA256.equals(profile) || STEAM_27314995_SHA256.equals(profile);
    }

    public static int fitnessRva(String profile, int legacyRva) {
        if (!supportsFitness(profile)) throw new IllegalArgumentException("Fitness calculations are not verified for this FM27 module");
        return rva(profile, legacyRva);
    }

    public static boolean supported(String hash) {
        return MODULE_BYTES.containsKey(hash == null ? "" : hash);
    }

    /** Every verified image, for persisted-row queries and layout checks that accept any of them. */
    public static List<String> supportedProfiles() {
        return List.of(FM27_SHA256, UPDATED_SHA256, GAME_PASS_SHA256, FM27_2701_SHA256,
                STEAM_26577676_SHA256, STEAM_26620374_SHA256, GAME_PASS_2524_SHA256, STEAM_26797085_SHA256, STEAM_27154886_SHA256, STEAM_27314995_SHA256);
    }

    /** Whether a legacy root has a verified location in the given image. */
    public static boolean mapsRva(String profile, int legacyRva) {
        if (!supported(profile)) return false;
        if (STEAM_27314995_SHA256.equals(profile)) return STEAM_27314995_RVAS.containsKey(legacyRva);
        if (STEAM_27154886_SHA256.equals(profile)) return STEAM_27154886_RVAS.containsKey(legacyRva);
        if (STEAM_26797085_SHA256.equals(profile)) return STEAM_26797085_RVAS.containsKey(legacyRva);
        if (STEAM_26620374_SHA256.equals(profile)) return STEAM_26620374_RVAS.containsKey(legacyRva);
        if (GAME_PASS_2524_SHA256.equals(profile)) return GAME_PASS_2524_RVAS.containsKey(legacyRva);
        if (uses2701Roots(profile)) return FM27_2701_RVAS.containsKey(legacyRva);
        return !GAME_PASS_SHA256.equals(profile) || GAME_PASS_RVAS.containsKey(legacyRva);
    }

    /** Verified absolute-image RVAs. The Steam update moved them by two pages in native build 2493426;
     * images that are not a constant shift of a Steam image (both Game Pass images, Steam 27.0.1
     * and the Steam builds from 26620374 onward) use explicit per-image root tables. Record-relative offsets and persisted
     * scalar payloads are shared by all images. */
    public static int rva(String profile, int legacyRva) {
        if (!supported(profile)) throw new IllegalArgumentException("Unsupported FM27 module profile");
        if (STEAM_27314995_SHA256.equals(profile)) {
            Integer mapped = STEAM_27314995_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for Steam build 27314995");
            return mapped;
        }
        if (STEAM_27154886_SHA256.equals(profile)) {
            Integer mapped = STEAM_27154886_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for Steam build 27154886");
            return mapped;
        }
        if (STEAM_26797085_SHA256.equals(profile)) {
            Integer mapped = STEAM_26797085_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for Steam build 26797085");
            return mapped;
        }
        if (STEAM_26620374_SHA256.equals(profile)) {
            Integer mapped = STEAM_26620374_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for Steam build 26620374");
            return mapped;
        }
        if (GAME_PASS_2524_SHA256.equals(profile)) {
            Integer mapped = GAME_PASS_2524_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for the Game Pass 27.1.0 image");
            return mapped;
        }
        if (uses2701Roots(profile)) {
            Integer mapped = FM27_2701_RVAS.get(legacyRva);
            if (mapped == null) throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                    + " is not verified for the 27.0.1 image");
            return mapped;
        }
        if (GAME_PASS_SHA256.equals(profile)) {
            Integer mapped = GAME_PASS_RVAS.get(legacyRva);
            if (mapped == null) {
                throw new IllegalArgumentException("FM27 root 0x" + Integer.toHexString(legacyRva)
                        + " is not verified for the Game Pass image");
            }
            return mapped;
        }
        return UPDATED_SHA256.equals(profile) ? Math.addExact(legacyRva, 0x2000) : legacyRva;
    }

    private static boolean uses2701Roots(String profile) {
        return FM27_2701_SHA256.equals(profile) || STEAM_26577676_SHA256.equals(profile);
    }

    /** Bounded streaming hash; a changed size is rejected before returning a profile. */
    public static Optional<String> identify(Path path) throws IOException {
        long size = Files.size(path);
        if (!MODULE_BYTES.containsValue(size)) return Optional.empty();
        long modified = Files.getLastModifiedTime(path).toMillis();
        CachedIdentity cached = IDENTITIES.get(path);
        if (cached != null && cached.size() == size && cached.modified() == modified) return cached.profile();
        Optional<String> profile = hash(path, size);
        IDENTITIES.put(path, new CachedIdentity(size, modified, profile));
        return profile;
    }

    private static Optional<String> hash(Path path, long size) throws IOException {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (var in = Files.newInputStream(path)) {
                byte[] chunk = new byte[65536];
                for (int n; (n = in.read(chunk)) != -1;) {
                    total += n;
                    if (total > size) return Optional.empty();
                    hash.update(chunk, 0, n);
                }
            }
            if (total != size) return Optional.empty();
            String digest = HexFormat.of().formatHex(hash.digest());
            return java.util.Objects.equals(MODULE_BYTES.get(digest), size)
                    ? Optional.of(digest) : Optional.empty();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private record CachedIdentity(long size, long modified, Optional<String> profile) { }
}
