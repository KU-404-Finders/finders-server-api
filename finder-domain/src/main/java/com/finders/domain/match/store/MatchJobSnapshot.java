package com.finders.domain.match.store;

import com.finders.common.enums.MatchJobPhase;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MatchJobSnapshot {

    private MatchJobPhase phase;
    private String matchesJson;
    private String errorMessage;

    public static MatchJobSnapshot pending() {
        return new MatchJobSnapshot(MatchJobPhase.PENDING, null, null);
    }

    public static MatchJobSnapshot running() {
        return new MatchJobSnapshot(MatchJobPhase.RUNNING, null, null);
    }

    public static MatchJobSnapshot completed(String matchesJson) {
        return new MatchJobSnapshot(MatchJobPhase.COMPLETED, matchesJson, null);
    }

    public static MatchJobSnapshot failed(String errorMessage) {
        return new MatchJobSnapshot(MatchJobPhase.FAILED, null, errorMessage);
    }
}
