package com.github.fmaiassistent.repository;

import java.time.LocalDate;
import java.util.Map;

public record PlayerFilterCriteria(
        String name,
        String gender,
        String playingNation,
        String playingCompetition,
        String club,
        Integer ageMin,
        Integer ageMax,
        Integer heightMin,
        Integer heightMax,
        String nationality,
        Integer currentReputationMin,
        Integer currentReputationMax,
        Integer homeReputationMin,
        Integer homeReputationMax,
        Integer worldReputationMin,
        Integer worldReputationMax,
        Integer caMin,
        Integer caMax,
        Integer paMin,
        Integer paMax,
        LocalDate contractEndDateFrom,
        LocalDate contractEndDateTo,
        Long askingPriceMin,
        Long askingPriceMax,
        Long salaryMax,
        boolean transferListedOnly,
        boolean loanListedOnly,
        boolean withoutClubOnly,
        Map<String, Integer> positionMinimums,
        Map<String, Integer> attributeMinimums) {
    public static PlayerFilterCriteria empty() {
        return new PlayerFilterCriteria(
                "", "", "", "", "", null, null, null, null, "", null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                false, false, false,
                Map.of(), Map.of());
    }

    public boolean isEmpty() {
        return isBlank(name)
                && isBlank(gender)
                && isBlank(playingNation)
                && isBlank(playingCompetition)
                && isBlank(club)
                && ageMin == null
                && ageMax == null
                && heightMin == null
                && heightMax == null
                && isBlank(nationality)
                && currentReputationMin == null
                && currentReputationMax == null
                && homeReputationMin == null
                && homeReputationMax == null
                && worldReputationMin == null
                && worldReputationMax == null
                && caMin == null
                && caMax == null
                && paMin == null
                && paMax == null
                && contractEndDateFrom == null
                && contractEndDateTo == null
                && askingPriceMin == null
                && askingPriceMax == null
                && salaryMax == null
                && !transferListedOnly
                && !loanListedOnly
                && !withoutClubOnly
                && positionMinimums.isEmpty()
                && attributeMinimums.isEmpty();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
