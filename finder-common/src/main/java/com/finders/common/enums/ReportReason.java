package com.finders.common.enums;

public enum ReportReason {
    SPAM_ADVERTISEMENT("스팸 또는 광고성 게시글"),
    INAPPROPRIATE_CONTENT("부적절한 내용"),
    FALSE_INFORMATION("허위 정보"),
    UNRELATED_CONTENT("분실물/습득물과 관련 없는 게시글"),
    OTHER("기타");

    private final String label;
    ReportReason(String label) { this.label = label; }
    public String getLabel() { return label; }
}
