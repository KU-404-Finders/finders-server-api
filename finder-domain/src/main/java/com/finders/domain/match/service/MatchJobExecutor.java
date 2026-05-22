package com.finders.domain.match.service;

public interface MatchJobExecutor {

    void submitFoundItemMatch(Long foundItemId);

    void submitLostItemMatch(Long lostItemId);
}
