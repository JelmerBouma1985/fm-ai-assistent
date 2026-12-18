package com.github.fmaiassistent.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Typed raw snapshot. Addresses embedded in diagnostic bytes are never durable relationship IDs. */
public record ContractSnapshot(String kind, int slot, long ownerUid, Long teamUid,
                               Integer agreedCode, Integer baseFee, Long totalFee, String feeKind,
                               Integer threshold, Integer played, Integer competitionIndex, Long competitionUid,
                               Integer conditionKind, Integer internalCompetition, Integer context1, Integer context2,
                               Long flagsA0, Long flagsA8, @JsonProperty("coreHex") Payload core,
                               @JsonProperty("auxiliaryHex") Payload auxiliary, List<Term> terms,
                               String teamOwnerKind, Long teamOwnerUid) {
    public ContractSnapshot { terms = List.copyOf(terms); }
    public ContractSnapshot(String kind, int slot, long ownerUid, Long teamUid, Integer agreedCode, Integer baseFee,
            Long totalFee, String feeKind, Integer threshold, Integer played, Integer competitionIndex, Long competitionUid,
            Integer conditionKind, Integer internalCompetition, Integer context1, Integer context2, Long flagsA0,
            Long flagsA8, String coreHex, String auxiliaryHex, List<Term> terms, String teamOwnerKind, Long teamOwnerUid) {
        this(kind, slot, ownerUid, teamUid, agreedCode, baseFee, totalFee, feeKind, threshold, played, competitionIndex,
                competitionUid, conditionKind, internalCompetition, context1, context2, flagsA0, flagsA8,
                Payload.fromHex(coreHex), Payload.fromHex(auxiliaryHex), terms, teamOwnerKind, teamOwnerUid);
    }

    public String coreHex() { return core == null ? null : core.hex(); }
    public String auxiliaryHex() { return auxiliary == null ? null : auxiliary.hex(); }

    /** Immutable captured bytes. Preserve legacy text verbatim for restored snapshots. */
    public static final class Payload {
        private final byte[] bytes;
        private final String legacy;

        private Payload(byte[] bytes, String legacy) {
            this.bytes = bytes;
            this.legacy = legacy;
        }

        public static Payload copyOf(byte[] bytes, int offset, int length) {
            java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
            return new Payload(Arrays.copyOfRange(bytes, offset, offset + length), null);
        }

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static Payload fromHex(String text) {
            return text == null ? null : new Payload(null, text);
        }

        public int hexLength() { return legacy == null ? bytes.length * 2 : legacy.length(); }
        @JsonValue public String hex() { return legacy == null ? HexFormat.of().formatHex(bytes) : legacy; }
        @Override public boolean equals(Object other) {
            return other instanceof Payload payload && hex().equals(payload.hex());
        }
        @Override public int hashCode() { return hex().hashCode(); }
        @Override public String toString() { return hex(); }
    }

    /** Older snapshots did not normalize the TEAM ownership branch. */
    public ContractSnapshot(String kind, int slot, long ownerUid, Long teamUid, Integer agreedCode, Integer baseFee,
            Long totalFee, String feeKind, Integer threshold, Integer played, Integer competitionIndex, Long competitionUid,
            Integer conditionKind, Integer internalCompetition, Integer context1, Integer context2, Long flagsA0,
            Long flagsA8, String coreHex, String auxiliaryHex, List<Term> terms) {
        this(kind,slot,ownerUid,teamUid,agreedCode,baseFee,totalFee,feeKind,threshold,played,competitionIndex,competitionUid,
                conditionKind,internalCompetition,context1,context2,flagsA0,flagsA8,coreHex,auxiliaryHex,terms,null,null);
    }
    /** Raw bytes include opaque/padding bytes; semantic comparisons must use the decoded components. */
    public record Term(String group, int ordinal, @JsonProperty("rawHex") Payload raw, Long valueRaw, Integer conditionRaw, Integer codeRaw,
                       String referenceKind, Long referenceUid, CompetitionReferences competitionReferences) {
        public Term(String group, int ordinal, String rawHex, Long valueRaw, Integer conditionRaw, Integer codeRaw,
                    String referenceKind, Long referenceUid, CompetitionReferences competitionReferences) {
            this(group, ordinal, Payload.fromHex(rawHex), valueRaw, conditionRaw, codeRaw,
                    referenceKind, referenceUid, competitionReferences);
        }

        public String rawHex() { return raw == null ? null : raw.hex(); }

        /** Older snapshots have only the independent AWARD relationship slot. */
        public Term(String group,int ordinal,String rawHex,Long valueRaw,Integer conditionRaw,Integer codeRaw,
                    String referenceKind,Long referenceUid) {
            this(group,ordinal,rawHex,valueRaw,conditionRaw,codeRaw,referenceKind,referenceUid,null);
        }
        /** Older retained snapshots have no normalized relationship. */
        public Term(String group, int ordinal, String rawHex, Long valueRaw, Integer conditionRaw, Integer codeRaw) {
            this(group, ordinal, rawHex, valueRaw, conditionRaw, codeRaw, null, null);
        }
    }

    /** Two different COMP relationships; stage UID keys remain preserved in the raw term. */
    public record CompetitionReferences(Long subjectUid, Long conditionUid) { }
}
